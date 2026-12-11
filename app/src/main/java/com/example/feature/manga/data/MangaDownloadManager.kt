package com.example.feature.manga.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import com.example.data.remote.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MangaDownloadManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("pv_manga_downloads_v2", Context.MODE_PRIVATE)
    private val rootDir = File(context.filesDir, "manga_downloads").apply { mkdirs() }
    private val connectionPool = ConnectionPool(4, 2, TimeUnit.MINUTES)
    private val client = OkHttpClient.Builder()
        .connectionPool(connectionPool)
        .dns(NetworkModule.ipv4FirstDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val _downloads = MutableStateFlow<List<MangaChapterDownload>>(loadManifest())
    val downloads: StateFlow<List<MangaChapterDownload>> = _downloads.asStateFlow()

    private val pausedKeys = ConcurrentHashMap.newKeySet<String>()
    private val cancelledKeys = ConcurrentHashMap.newKeySet<String>()
    private val activeKeys = ConcurrentHashMap.newKeySet<String>()

    /**
     * Checks actual internet connectivity across any transport (Wi-Fi, Cellular 3G/4G/5G,
     * Hotspot, Ethernet, VPN). Never restricts by metered status or Wi-Fi-only.
     */
    fun hasInternetConnectivity(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Evicts stale sockets when switching between Wi-Fi and Mobile Data so active/resumed
     * requests immediately bind to the new network interface.
     */
    fun onNetworkTransition() {
        runCatching { connectionPool.evictAll() }
    }

    fun pendingAutoResumeDownloads(): List<MangaChapterDownload> =
        _downloads.value.filter { it.status == MangaDownloadStatus.PAUSED && it.autoResumeOnReconnect && !activeKeys.contains(it.key) }

    fun availableDeviceBytes(): Long = runCatching {
        val st = StatFs(rootDir.absolutePath)
        st.availableBytes
    }.getOrDefault(0L)

    fun totalStorageBytes(): Long = _downloads.value.sumOf { it.bytesSize }

    fun seriesStorageBytes(mangaId: String): Long =
        _downloads.value.filter { it.mangaId == mangaId }.sumOf { it.bytesSize }

    fun getVerifiedLocalPages(providerId: String, chapterId: String, lang: String): List<String>? {
        val key = "${providerId}_${chapterId}_${lang}"
        val item = _downloads.value.firstOrNull { it.key == key } ?: return null
        if (item.status != MangaDownloadStatus.COMPLETED || item.integrityStatus != MangaIntegrityStatus.VERIFIED) {
            return null
        }
        if (item.totalPages <= 0 || item.localPaths.size != item.totalPages) return null
        val valid = item.localPaths.filter { p ->
            val f = File(p)
            f.exists() && f.isFile && f.length() > 0L
        }
        return if (valid.size == item.totalPages) valid else null
    }

    fun pauseDownload(key: String) {
        pausedKeys.add(key)
        updateEntry(key) { it.copy(status = MangaDownloadStatus.PAUSED, autoResumeOnReconnect = false) }
    }

    fun cancelDownload(key: String) {
        cancelledKeys.add(key)
        pausedKeys.remove(key)
        deleteByKey(key)
    }

    fun deleteByKey(key: String) {
        pausedKeys.remove(key)
        activeKeys.remove(key)
        val item = _downloads.value.firstOrNull { it.key == key }
        if (item != null) {
            File(rootDir, "${item.providerId}/${item.mangaId}/${item.chapterId}/${item.lang}").deleteRecursively()
        }
        val next = _downloads.value.filterNot { it.key == key }
        _downloads.value = next
        saveManifest(next)
    }

    suspend fun downloadChapter(
        providerId: String,
        mangaId: String,
        mangaTitle: String,
        chapterId: String,
        chapterNum: String,
        lang: String,
        pageUrls: List<String>,
    ): Result<MangaChapterDownload> = withContext(Dispatchers.IO) {
        val key = "${providerId}_${chapterId}_${lang}"

        // Prevent duplicate download if already verified complete
        val existingVerified = getVerifiedLocalPages(providerId, chapterId, lang)
        if (existingVerified != null) {
            val existing = _downloads.value.first { it.key == key }
            return@withContext Result.success(existing)
        }

        if (!activeKeys.add(key)) {
            return@withContext Result.failure(IllegalStateException("Download already in progress."))
        }

        try {
            if (pageUrls.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No pages available for this chapter."))
            }
            if (availableDeviceBytes() in 1L until 5L * 1024L * 1024L) {
                return@withContext Result.failure(IllegalStateException("Insufficient device storage."))
            }

            pausedKeys.remove(key)
            cancelledKeys.remove(key)

            val dir = File(rootDir, "$providerId/$mangaId/$chapterId/$lang").apply { mkdirs() }
            val localPaths = mutableListOf<String>()
            var totalBytes = 0L

            val initial = MangaChapterDownload(
                providerId = providerId,
                mangaId = mangaId,
                mangaTitle = mangaTitle,
                chapterId = chapterId,
                chapterNum = chapterNum,
                lang = lang,
                downloadedPages = 0,
                totalPages = pageUrls.size,
                bytesSize = 0L,
                status = MangaDownloadStatus.DOWNLOADING,
                integrityStatus = MangaIntegrityStatus.PENDING,
                autoResumeOnReconnect = false,
            )

            if (!hasInternetConnectivity()) {
                upsertEntry(
                    initial.copy(
                        status = MangaDownloadStatus.PAUSED,
                        autoResumeOnReconnect = true,
                        errorMessage = "Waiting for internet connection...",
                    )
                )
                return@withContext Result.failure(IllegalStateException("No internet connection. Download will resume automatically when online."))
            }

            upsertEntry(initial)

            for ((idx, url) in pageUrls.withIndex()) {
                if (cancelledKeys.contains(key)) {
                    return@withContext Result.failure(IllegalStateException("Download cancelled"))
                }
                if (pausedKeys.contains(key)) {
                    upsertEntry(initial.copy(downloadedPages = idx, bytesSize = totalBytes, status = MangaDownloadStatus.PAUSED, autoResumeOnReconnect = false, localPaths = localPaths.toList()))
                    return@withContext Result.failure(IllegalStateException("Download paused"))
                }

                val outFile = File(dir, "page_${idx.toString().padStart(4, '0')}.jpg")
                val tmpFile = File(dir, "page_${idx.toString().padStart(4, '0')}.tmp")

                // Preserve already-downloaded valid pages and skip re-downloading them
                if (!outFile.exists() || outFile.length() == 0L) {
                    val dlErr = downloadPageWithRetry(url, outFile, tmpFile, key)
                    if (dlErr != null) {
                        tmpFile.delete()
                        val offline = !hasInternetConnectivity() || dlErr is IOException && !hasInternetConnectivity()
                        if (offline) {
                            upsertEntry(
                                initial.copy(
                                    downloadedPages = idx,
                                    bytesSize = totalBytes,
                                    status = MangaDownloadStatus.PAUSED,
                                    integrityStatus = MangaIntegrityStatus.PENDING,
                                    autoResumeOnReconnect = true,
                                    errorMessage = "Connection lost. Waiting to resume...",
                                    localPaths = localPaths.toList(),
                                )
                            )
                            return@withContext Result.failure(IllegalStateException("Connection lost on page ${idx + 1}. Download will resume automatically."))
                        }
                        upsertEntry(
                            initial.copy(
                                downloadedPages = idx,
                                bytesSize = totalBytes,
                                status = MangaDownloadStatus.FAILED,
                                integrityStatus = MangaIntegrityStatus.PENDING,
                                autoResumeOnReconnect = false,
                                errorMessage = "Page ${idx + 1} failed: ${dlErr.message}",
                                localPaths = localPaths.toList(),
                            )
                        )
                        return@withContext Result.failure(IllegalStateException("Failed downloading page ${idx + 1}: ${dlErr.message}"))
                    }
                }

                totalBytes += outFile.length()
                localPaths.add(outFile.absolutePath)
                upsertEntry(
                    initial.copy(
                        downloadedPages = idx + 1,
                        bytesSize = totalBytes,
                        status = MangaDownloadStatus.DOWNLOADING,
                        autoResumeOnReconnect = false,
                        localPaths = localPaths.toList(),
                    )
                )
            }

            // Atomic integrity check: exact page count + all files non-empty
            val allValid = localPaths.size == pageUrls.size && localPaths.all { File(it).let { f -> f.exists() && f.length() > 0L } }
            if (!allValid) {
                upsertEntry(
                    initial.copy(
                        downloadedPages = localPaths.size,
                        bytesSize = totalBytes,
                        status = MangaDownloadStatus.FAILED,
                        integrityStatus = MangaIntegrityStatus.CORRUPTED,
                        errorMessage = "Page integrity verification failed.",
                        localPaths = localPaths,
                    )
                )
                return@withContext Result.failure(IllegalStateException("Downloaded chapter failed integrity verification."))
            }

            val done = initial.copy(
                downloadedPages = pageUrls.size,
                bytesSize = totalBytes,
                status = MangaDownloadStatus.COMPLETED,
                integrityStatus = MangaIntegrityStatus.VERIFIED,
                errorMessage = null,
                localPaths = localPaths,
                autoResumeOnReconnect = false,
                updatedAtMs = System.currentTimeMillis(),
            )
            upsertEntry(done)
            Result.success(done)
        } finally {
            activeKeys.remove(key)
        }
    }

    private suspend fun downloadPageWithRetry(
        url: String,
        outFile: File,
        tmpFile: File,
        key: String,
    ): Throwable? {
        val backoffMs = longArrayOf(600L, 1400L)
        var lastError: Throwable? = null
        for (attempt in 0..2) {
            if (cancelledKeys.contains(key) || pausedKeys.contains(key)) {
                return IllegalStateException("Download interrupted")
            }
            val result = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "ProphecyVerse/1.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val code = resp.code
                        if (code == 408 || code == 429 || code in 500..504) {
                            throw RetryableHttpException(code)
                        }
                        error("HTTP $code")
                    }
                    val bytes = resp.body?.bytes() ?: error("Empty image body")
                    if (bytes.isEmpty()) error("Zero-byte image")
                    tmpFile.writeBytes(bytes)
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true)
                        tmpFile.delete()
                    }
                }
            }
            if (result.isSuccess) return null
            lastError = result.exceptionOrNull()
            val retryable = lastError is IOException || lastError is RetryableHttpException
            if (!retryable || attempt == 2) break
            // Evict stale sockets before retry in case user switched Wi-Fi <-> Mobile Data
            onNetworkTransition()
            delay(backoffMs[attempt])
        }
        return lastError
    }

    private class RetryableHttpException(val code: Int) : IOException("HTTP $code")

    private fun upsertEntry(entry: MangaChapterDownload) {
        val next = _downloads.value.toMutableList()
        val idx = next.indexOfFirst { it.key == entry.key }
        if (idx >= 0) next[idx] = entry else next.add(0, entry)
        _downloads.value = next
        saveManifest(next)
    }

    private fun updateEntry(key: String, transform: (MangaChapterDownload) -> MangaChapterDownload) {
        val next = _downloads.value.map { if (it.key == key) transform(it) else it }
        _downloads.value = next
        saveManifest(next)
    }

    private fun saveManifest(list: List<MangaChapterDownload>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(JSONObject().apply {
                put("providerId", d.providerId)
                put("mangaId", d.mangaId)
                put("mangaTitle", d.mangaTitle)
                put("chapterId", d.chapterId)
                put("chapterNum", d.chapterNum)
                put("lang", d.lang)
                put("downloadedPages", d.downloadedPages)
                put("totalPages", d.totalPages)
                put("bytesSize", d.bytesSize)
                put("status", d.status.name)
                put("integrityStatus", d.integrityStatus.name)
                put("errorMessage", d.errorMessage ?: "")
                put("autoResumeOnReconnect", d.autoResumeOnReconnect)
                put("updatedAtMs", d.updatedAtMs)
                put("localPaths", JSONArray(d.localPaths))
            })
        }
        prefs.edit().putString("manifest_json", arr.toString()).apply()
    }

    private fun loadManifest(): List<MangaChapterDownload> {
        val raw = prefs.getString("manifest_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.optJSONObject(i) ?: JSONObject()
                val pArr = o.optJSONArray("localPaths") ?: JSONArray()
                val st = runCatching { MangaDownloadStatus.valueOf(o.optString("status", "FAILED")) }.getOrDefault(MangaDownloadStatus.FAILED)
                val integ = runCatching { MangaIntegrityStatus.valueOf(o.optString("integrityStatus", "PENDING")) }.getOrDefault(MangaIntegrityStatus.PENDING)
                // If app crashed while downloading, mark as PAUSED so it can auto-resume cleanly
                val interrupted = st == MangaDownloadStatus.DOWNLOADING || st == MangaDownloadStatus.QUEUED
                val safeStatus = if (interrupted) MangaDownloadStatus.PAUSED else st
                val autoResume = o.optBoolean("autoResumeOnReconnect", false) || interrupted
                MangaChapterDownload(
                    providerId = o.optString("providerId", "mangadex"),
                    mangaId = o.optString("mangaId", ""),
                    mangaTitle = o.optString("mangaTitle", ""),
                    chapterId = o.optString("chapterId", ""),
                    chapterNum = o.optString("chapterNum", ""),
                    lang = o.optString("lang", "en"),
                    downloadedPages = o.optInt("downloadedPages", 0),
                    totalPages = o.optInt("totalPages", 0),
                    bytesSize = o.optLong("bytesSize", 0L),
                    status = safeStatus,
                    integrityStatus = integ,
                    errorMessage = o.optString("errorMessage").takeIf { it.isNotBlank() },
                    autoResumeOnReconnect = autoResume,
                    updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
                    localPaths = List(pArr.length()) { pIdx -> pArr.optString(pIdx) },
                )
            }.filter { it.chapterId.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
