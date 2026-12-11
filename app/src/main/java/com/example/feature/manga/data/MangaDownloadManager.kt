package com.example.feature.manga.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class MangaDownloadManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("pv_manga_downloads", Context.MODE_PRIVATE)
    private val rootDir = File(context.filesDir, "manga_downloads").apply { mkdirs() }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _downloads = MutableStateFlow<List<MangaChapterDownload>>(loadManifest())
    val downloads: StateFlow<List<MangaChapterDownload>> = _downloads.asStateFlow()

    private val pausedIds = mutableSetOf<String>()

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun getDownloadedPages(chapterId: String): List<String>? {
        val item = _downloads.value.firstOrNull { it.chapterId == chapterId && it.completed } ?: return null
        val valid = item.localPaths.filter { File(it).exists() }
        return if (valid.isNotEmpty()) valid else null
    }

    fun pauseDownload(chapterId: String) {
        pausedIds.add(chapterId)
        updateEntry(chapterId) { it.copy(paused = true) }
    }

    fun totalStorageBytes(): Long = _downloads.value.sumOf { it.bytesSize }

    fun deleteChapter(chapterId: String) {
        pausedIds.remove(chapterId)
        val item = _downloads.value.firstOrNull { it.chapterId == chapterId }
        if (item != null) {
            File(rootDir, "${item.mangaId}/$chapterId").deleteRecursively()
        }
        val next = _downloads.value.filterNot { it.chapterId == chapterId }
        _downloads.value = next
        saveManifest(next)
    }

    suspend fun downloadChapter(
        mangaId: String,
        mangaTitle: String,
        chapterId: String,
        chapterNum: String,
        pageUrls: List<String>,
        wifiOnly: Boolean,
    ): Result<MangaChapterDownload> = withContext(Dispatchers.IO) {
        if (wifiOnly && !isWifiConnected()) {
            return@withContext Result.failure(IllegalStateException("Wi-Fi only downloads enabled. Connect to Wi-Fi or disable in Reader Settings."))
        }
        if (pageUrls.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No pages available for this chapter."))
        }
        pausedIds.remove(chapterId)
        val dir = File(rootDir, "$mangaId/$chapterId").apply { mkdirs() }
        val localPaths = mutableListOf<String>()
        var totalBytes = 0L

        val initial = MangaChapterDownload(
            mangaId = mangaId,
            mangaTitle = mangaTitle,
            chapterId = chapterId,
            chapterNum = chapterNum,
            downloadedPages = 0,
            totalPages = pageUrls.size,
            bytesSize = 0L,
            completed = false,
            paused = false,
        )
        upsertEntry(initial)

        for ((idx, url) in pageUrls.withIndex()) {
            if (pausedIds.contains(chapterId)) {
                return@withContext Result.failure(IllegalStateException("Download paused"))
            }
            val outFile = File(dir, "page_${idx.toString().padStart(4, '0')}.jpg")
            if (!outFile.exists() || outFile.length() == 0L) {
                val ok = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "ProphecyVerse/1.0")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val bytes = resp.body?.bytes() ?: error("Empty image")
                        outFile.writeBytes(bytes)
                    }
                }.isSuccess
                if (!ok) {
                    return@withContext Result.failure(IllegalStateException("Failed downloading page ${idx + 1}"))
                }
            }
            totalBytes += outFile.length()
            localPaths.add(outFile.absolutePath)
            upsertEntry(
                initial.copy(
                    downloadedPages = idx + 1,
                    bytesSize = totalBytes,
                    localPaths = localPaths.toList(),
                )
            )
        }

        val done = initial.copy(
            downloadedPages = pageUrls.size,
            bytesSize = totalBytes,
            completed = true,
            paused = false,
            localPaths = localPaths,
        )
        upsertEntry(done)
        Result.success(done)
    }

    private fun upsertEntry(entry: MangaChapterDownload) {
        val next = _downloads.value.toMutableList()
        val idx = next.indexOfFirst { it.chapterId == entry.chapterId }
        if (idx >= 0) next[idx] = entry else next.add(0, entry)
        _downloads.value = next
        saveManifest(next)
    }

    private fun updateEntry(chapterId: String, transform: (MangaChapterDownload) -> MangaChapterDownload) {
        val next = _downloads.value.map { if (it.chapterId == chapterId) transform(it) else it }
        _downloads.value = next
        saveManifest(next)
    }

    private fun saveManifest(list: List<MangaChapterDownload>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(JSONObject().apply {
                put("mangaId", d.mangaId)
                put("mangaTitle", d.mangaTitle)
                put("chapterId", d.chapterId)
                put("chapterNum", d.chapterNum)
                put("downloadedPages", d.downloadedPages)
                put("totalPages", d.totalPages)
                put("bytesSize", d.bytesSize)
                put("completed", d.completed)
                put("paused", d.paused)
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
                MangaChapterDownload(
                    mangaId = o.optString("mangaId", ""),
                    mangaTitle = o.optString("mangaTitle", ""),
                    chapterId = o.optString("chapterId", ""),
                    chapterNum = o.optString("chapterNum", ""),
                    downloadedPages = o.optInt("downloadedPages", 0),
                    totalPages = o.optInt("totalPages", 0),
                    bytesSize = o.optLong("bytesSize", 0L),
                    completed = o.optBoolean("completed", false),
                    paused = o.optBoolean("paused", false),
                    localPaths = List(pArr.length()) { pIdx -> pArr.optString(pIdx) },
                )
            }.filter { it.chapterId.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
