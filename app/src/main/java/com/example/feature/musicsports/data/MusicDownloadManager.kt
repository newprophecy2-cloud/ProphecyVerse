package com.example.feature.musicsports.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.data.remote.NetworkModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

enum class MusicDownloadStatus {
    IDLE,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED
}

data class DownloadedMusicEntry(
    val track: MusicTrack,
    val localFilePath: String,
    val fileSizeBytes: Long,
    val downloadedAtMs: Long,
) {
    fun toPlayableLocalTrack(): MusicTrack = track.copy(
        playbackType = PlaybackCapabilityType.FULL_LOCAL,
        isPreview = false,
        streamUrl = Uri.fromFile(File(localFilePath)).toString()
    )
}

data class MusicDownloadState(
    val trackId: String,
    val status: MusicDownloadStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val progressPercent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null,
    val localFilePath: String? = null,
)

class MusicDownloadManager private constructor(
    context: Context,
    private val okHttpClient: OkHttpClient = NetworkModule.downloadOkHttpClient,
    private val urlResolver: suspend (MusicTrack) -> Result<String> = { track ->
        MusicSportsRepository(context.applicationContext).resolveAuthorizedPlaybackUrl(track)
    }
) {
    private val appContext = context.applicationContext
    private val storageDir = File(appContext.filesDir, "downloaded_music").apply {
        if (!exists()) mkdirs()
    }
    private val indexFile = File(storageDir, "music_downloads_index.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val indexLock = Any()

    // Bound simultaneous music downloads (different tracks may run in parallel;
    // the same track never runs twice — guarded by activeJobs/getDownloadedTrack).
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_MUSIC_DOWNLOADS)

    private val _downloadedTracks = MutableStateFlow<List<DownloadedMusicEntry>>(emptyList())
    val downloadedTracks: StateFlow<List<DownloadedMusicEntry>> = _downloadedTracks.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, MusicDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, MusicDownloadState>> = _downloadStates.asStateFlow()

    init {
        loadPersistedIndex()
    }

    fun isTrackDownloadable(track: MusicTrack): Boolean {
        if (track.id.startsWith("local_")) return false
        return when (track.playbackType) {
            PlaybackCapabilityType.FULL_STREAM,
            PlaybackCapabilityType.PREVIEW_ONLY -> true
            PlaybackCapabilityType.FULL_LOCAL,
            PlaybackCapabilityType.SUBSCRIPTION_REQUIRED,
            PlaybackCapabilityType.REGION_RESTRICTED,
            PlaybackCapabilityType.UNAVAILABLE -> false
        }
    }

    fun getDownloadedTrack(trackId: String): DownloadedMusicEntry? {
        val entry = _downloadedTracks.value.firstOrNull { it.track.id == trackId } ?: return null
        val file = File(entry.localFilePath)
        return if (file.exists() && file.length() > 0L) entry else null
    }

    fun getTotalStorageBytes(): Long = _downloadedTracks.value.sumOf { entry ->
        val f = File(entry.localFilePath)
        if (f.exists()) f.length() else 0L
    }

    fun hasActiveDownloads(): Boolean = activeJobs.values.any { it.isActive }

    fun downloadTrack(track: MusicTrack) {
        if (!isTrackDownloadable(track)) {
            updateState(
                MusicDownloadState(
                    trackId = track.id,
                    status = MusicDownloadStatus.FAILED,
                    errorMessage = when (track.playbackType) {
                        PlaybackCapabilityType.SUBSCRIPTION_REQUIRED -> "Subscription required to download this track."
                        PlaybackCapabilityType.REGION_RESTRICTED -> "Track is region restricted."
                        PlaybackCapabilityType.FULL_LOCAL -> "Track is already stored on your device."
                        else -> "This track is not available for download."
                    }
                )
            )
            return
        }

        // Prevent duplicate downloads if already completed or actively downloading
        if (getDownloadedTrack(track.id) != null) return
        if (activeJobs[track.id]?.isActive == true) return

        com.example.data.download.DownloadForegroundService.startIfNeeded(appContext)
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
          try {
            downloadSemaphore.withPermit {
            try {
                updateState(
                    MusicDownloadState(
                        trackId = track.id,
                        status = MusicDownloadStatus.DOWNLOADING
                    )
                )

                val resolvedUrl = urlResolver(track).getOrNull()?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: track.streamUrl.trim()

                val validationError = validateDownloadableAudioUrl(resolvedUrl)
                if (validationError != null) {
                    updateState(
                        MusicDownloadState(
                            trackId = track.id,
                            status = MusicDownloadStatus.FAILED,
                            errorMessage = validationError
                        )
                    )
                    return@launch
                }

                val safeKey = sanitizeTrackKey(track.id)
                val partFile = File(storageDir, "$safeKey.part")
                val existingBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L

                val requestBuilder = Request.Builder()
                    .url(resolvedUrl)
                    .header("User-Agent", "ProphecyVerse/1.0.2 (Android)")
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                okHttpClient.newCall(requestBuilder.build()).execute().use { initialResponse ->
                    // HTTP 416 = Range Not Satisfiable: the .part file is already at (or past)
                    // the server total. NEVER delete-and-restart (that was the 100% -> 1% bug):
                    // if the part file matches the server total, finalize it directly.
                    if (initialResponse.code == 416 && existingBytes > 0L) {
                        val rangeTotal = parseContentRangeTotal(initialResponse.header("Content-Range"))
                        initialResponse.close()
                        if (rangeTotal != null && partFile.length() == rangeTotal) {
                            val ext416 = inferAudioExtension(resolvedUrl, "")
                            val final416 = File(storageDir, "$safeKey.$ext416")
                            if (final416.exists()) final416.delete()
                            val moved416 = partFile.renameTo(final416) || run {
                                partFile.copyTo(final416, overwrite = true)
                                partFile.delete()
                                final416.exists()
                            }
                            if (moved416 && final416.length() > 0L) {
                                val entry416 = DownloadedMusicEntry(
                                    track = track.copy(
                                        playbackType = PlaybackCapabilityType.FULL_LOCAL,
                                        isPreview = false,
                                        streamUrl = Uri.fromFile(final416).toString()
                                    ),
                                    localFilePath = final416.absolutePath,
                                    fileSizeBytes = final416.length(),
                                    downloadedAtMs = System.currentTimeMillis()
                                )
                                addOrReplacePersistedEntry(entry416)
                                updateState(
                                    MusicDownloadState(
                                        trackId = track.id,
                                        status = MusicDownloadStatus.COMPLETED,
                                        downloadedBytes = final416.length(),
                                        totalBytes = final416.length(),
                                        progressPercent = 100,
                                        localFilePath = final416.absolutePath
                                    )
                                )
                                return@launch
                            }
                        }
                        // Size unknown/mismatched: fall through to a clean full re-download.
                        partFile.delete()
                    }
                    val response = if (initialResponse.code == 416 && existingBytes > 0L) {
                        // already closed above; issue one clean full request
                        okHttpClient.newCall(
                            Request.Builder()
                                .url(resolvedUrl)
                                .header("User-Agent", "ProphecyVerse/1.0.2 (Android)")
                                .build()
                        ).execute()
                    } else {
                        initialResponse
                    }

                    if (!response.isSuccessful) {
                        updateState(
                            MusicDownloadState(
                                trackId = track.id,
                                status = MusicDownloadStatus.FAILED,
                                errorMessage = "Server returned HTTP ${response.code}."
                            )
                        )
                        return@launch
                    }

                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (isUnsupportedStreamContentType(contentType)) {
                        updateState(
                            MusicDownloadState(
                                trackId = track.id,
                                status = MusicDownloadStatus.FAILED,
                                errorMessage = "Temporary streaming playlists cannot be downloaded as audio files."
                            )
                        )
                        return@launch
                    }

                    val body = response.body ?: throw IllegalStateException("Empty audio response body.")
                    // Never append unless the server confirms the exact requested offset (206).
                    // A 200 to a Range request means "full body" — restart from zero instead
                    // of appending (appending a full body to a partial file corrupts it).
                    var isPartial = response.code == 206 && existingBytes > 0L
                    if (isPartial) {
                        val returnedOffset = response.header("Content-Range")
                            ?.substringAfter("bytes ", "")
                            ?.substringBefore('-')
                            ?.toLongOrNull()
                        if (returnedOffset != existingBytes) {
                            isPartial = false
                        }
                    }
                    if (!isPartial && partFile.exists()) {
                        partFile.delete()
                    }

                    val baseOffset = if (isPartial) existingBytes else 0L
                    val remainingLen = body.contentLength()
                    val totalBytes = if (remainingLen > 0L) baseOffset + remainingLen else -1L
                    var downloaded = baseOffset

                    var lastUiMs = 0L
                    var lastSpeedMs = SystemClock.elapsedRealtime()
                    var bytesSinceSpeed = 0L
                    var speedBps = 0L

                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, isPartial), 256 * 1024).use { output ->
                            val buffer = ByteArray(256 * 1024)
                            while (true) {
                                if (activeJobs[track.id]?.isActive != true) {
                                    // Never exit silently (job replaced/cancelled without
                                    // pauseDownload): persist PAUSED with bytes on disk so
                                    // the UI shows a resumable state, not a frozen percent.
                                    output.flush()
                                    val onDisk = if (partFile.exists()) partFile.length() else downloaded
                                    val pctPaused = if (totalBytes > 0L) {
                                        ((onDisk * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                    } else 0
                                    updateState(
                                        MusicDownloadState(
                                            trackId = track.id,
                                            status = MusicDownloadStatus.PAUSED,
                                            downloadedBytes = onDisk,
                                            totalBytes = totalBytes.coerceAtLeast(0L),
                                            progressPercent = pctPaused
                                        )
                                    )
                                    return@launch
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                bytesSinceSpeed += read

                                val now = SystemClock.elapsedRealtime()
                                if (now - lastSpeedMs >= 1000L) {
                                    speedBps = (bytesSinceSpeed * 1000L) / (now - lastSpeedMs).coerceAtLeast(1L)
                                    bytesSinceSpeed = 0L
                                    lastSpeedMs = now
                                }
                                if (now - lastUiMs >= 250L) {
                                    lastUiMs = now
                                    // Cap at 99% while streaming: 100% is shown only after the
                                    // file is verified and finalized as COMPLETED below.
                                    val pct = if (totalBytes > 0L) {
                                        ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                    } else 0
                                    updateState(
                                        MusicDownloadState(
                                            trackId = track.id,
                                            status = MusicDownloadStatus.DOWNLOADING,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes.coerceAtLeast(0L),
                                            progressPercent = pct,
                                            speedBytesPerSec = speedBps
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (!partFile.exists() || partFile.length() <= 0L || (totalBytes > 0L && downloaded < totalBytes)) {
                        updateState(
                            MusicDownloadState(
                                trackId = track.id,
                                status = MusicDownloadStatus.FAILED,
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes.coerceAtLeast(0L),
                                errorMessage = "Audio download interrupted. Tap Retry to resume."
                            )
                        )
                        return@launch
                    }

                    val ext = inferAudioExtension(resolvedUrl, contentType)
                    val finalFile = File(storageDir, "$safeKey.$ext")
                    if (finalFile.exists()) finalFile.delete()
                    val moved = partFile.renameTo(finalFile) || run {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                        finalFile.exists()
                    }
                    if (!moved || finalFile.length() <= 0L) {
                        updateState(
                            MusicDownloadState(
                                trackId = track.id,
                                status = MusicDownloadStatus.FAILED,
                                errorMessage = "Failed to save downloaded audio file."
                            )
                        )
                        return@launch
                    }

                    val entry = DownloadedMusicEntry(
                        track = track.copy(
                            playbackType = PlaybackCapabilityType.FULL_LOCAL,
                            isPreview = false,
                            streamUrl = Uri.fromFile(finalFile).toString()
                        ),
                        localFilePath = finalFile.absolutePath,
                        fileSizeBytes = finalFile.length(),
                        downloadedAtMs = System.currentTimeMillis()
                    )
                    addOrReplacePersistedEntry(entry)
                    updateState(
                        MusicDownloadState(
                            trackId = track.id,
                            status = MusicDownloadStatus.COMPLETED,
                            downloadedBytes = finalFile.length(),
                            totalBytes = finalFile.length(),
                            progressPercent = 100,
                            localFilePath = finalFile.absolutePath
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateState(
                    MusicDownloadState(
                        trackId = track.id,
                        status = MusicDownloadStatus.FAILED,
                        errorMessage = e.message ?: "Download failed."
                    )
                )
            }
            }
          } catch (cancelled: CancellationException) {
            throw cancelled
          } finally {
            activeJobs.remove(track.id)
          }
        }
        activeJobs[track.id] = job
        job.start()
    }

    fun pauseDownload(trackId: String) {
        activeJobs.remove(trackId)?.cancel()
        val current = _downloadStates.value[trackId]
        val safeKey = sanitizeTrackKey(trackId)
        val partBytes = File(storageDir, "$safeKey.part").takeIf { it.exists() }?.length() ?: current?.downloadedBytes ?: 0L
        val total = current?.totalBytes ?: 0L
        val pct = if (total > 0L) ((partBytes * 100L) / total).toInt().coerceIn(0, 100) else current?.progressPercent ?: 0
        updateState(
            MusicDownloadState(
                trackId = trackId,
                status = MusicDownloadStatus.PAUSED,
                downloadedBytes = partBytes,
                totalBytes = total,
                progressPercent = pct
            )
        )
    }

    fun resumeDownload(track: MusicTrack) {
        downloadTrack(track)
    }

    suspend fun deleteDownloadedTrack(trackId: String) = withContext(Dispatchers.IO) {
        activeJobs.remove(trackId)?.cancel()
        val safeKey = sanitizeTrackKey(trackId)
        File(storageDir, "$safeKey.part").delete()
        val existing = _downloadedTracks.value.firstOrNull { it.track.id == trackId }
        if (existing != null) {
            runCatching { File(existing.localFilePath).delete() }
        }
        removePersistedEntry(trackId)
        _downloadStates.value = _downloadStates.value.toMutableMap().apply { remove(trackId) }
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _downloadedTracks.value.forEach { entry ->
            runCatching { File(entry.localFilePath).delete() }
        }
        storageDir.listFiles()?.forEach { file ->
            if (file.name != indexFile.name) {
                runCatching { file.delete() }
            }
        }
        synchronized(indexLock) {
            _downloadedTracks.value = emptyList()
            _downloadStates.value = emptyMap()
            saveIndexLocked(emptyList())
        }
    }

    private fun updateState(state: MusicDownloadState) {
        _downloadStates.value = _downloadStates.value.toMutableMap().apply {
            put(state.trackId, state)
        }
    }

    private fun loadPersistedIndex() {
        synchronized(indexLock) {
            if (!indexFile.exists()) {
                _downloadedTracks.value = emptyList()
                return
            }
            val loaded = runCatching {
                val arr = JSONArray(indexFile.readText())
                val list = mutableListOf<DownloadedMusicEntry>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val localPath = obj.optString("localFilePath")
                    val file = File(localPath)
                    if (!file.exists() || file.length() <= 0L) continue
                    val trackObj = obj.optJSONObject("track") ?: continue
                    val track = MusicTrack(
                        id = trackObj.optString("id"),
                        providerId = trackObj.optString("providerId"),
                        providerTrackId = trackObj.optString("providerTrackId"),
                        title = trackObj.optString("title"),
                        artistId = trackObj.optString("artistId"),
                        artistName = trackObj.optString("artistName"),
                        albumId = trackObj.optString("albumId"),
                        albumTitle = trackObj.optString("albumTitle"),
                        artworkUrl = trackObj.optString("artworkUrl"),
                        durationSec = trackObj.optInt("durationSec", 0),
                        playbackType = PlaybackCapabilityType.FULL_LOCAL,
                        isPreview = false,
                        streamUrl = Uri.fromFile(file).toString(),
                        explicit = trackObj.optBoolean("explicit", false)
                    )
                    if (track.id.isBlank() || track.title.isBlank()) continue
                    list.add(
                        DownloadedMusicEntry(
                            track = track,
                            localFilePath = localPath,
                            fileSizeBytes = file.length(),
                            downloadedAtMs = obj.optLong("downloadedAtMs", file.lastModified())
                        )
                    )
                }
                list.sortedByDescending { it.downloadedAtMs }
            }.getOrDefault(emptyList())

            _downloadedTracks.value = loaded
            val stateMap = mutableMapOf<String, MusicDownloadState>()
            loaded.forEach { entry ->
                stateMap[entry.track.id] = MusicDownloadState(
                    trackId = entry.track.id,
                    status = MusicDownloadStatus.COMPLETED,
                    downloadedBytes = entry.fileSizeBytes,
                    totalBytes = entry.fileSizeBytes,
                    progressPercent = 100,
                    localFilePath = entry.localFilePath
                )
            }
            _downloadStates.value = stateMap
            if (loaded.isNotEmpty() || indexFile.exists()) {
                saveIndexLocked(loaded)
            }
        }
    }

    private fun addOrReplacePersistedEntry(entry: DownloadedMusicEntry) {
        synchronized(indexLock) {
            val updated = _downloadedTracks.value
                .filterNot { it.track.id == entry.track.id }
                .toMutableList()
                .apply { add(0, entry) }
            _downloadedTracks.value = updated
            saveIndexLocked(updated)
        }
    }

    private fun removePersistedEntry(trackId: String) {
        synchronized(indexLock) {
            val updated = _downloadedTracks.value.filterNot { it.track.id == trackId }
            _downloadedTracks.value = updated
            saveIndexLocked(updated)
        }
    }

    private fun saveIndexLocked(entries: List<DownloadedMusicEntry>) {
        runCatching {
            val arr = JSONArray()
            entries.forEach { entry ->
                val t = entry.track
                val trackObj = JSONObject().apply {
                    put("id", t.id)
                    put("providerId", t.providerId)
                    put("providerTrackId", t.providerTrackId)
                    put("title", t.title)
                    put("artistId", t.artistId)
                    put("artistName", t.artistName)
                    put("albumId", t.albumId)
                    put("albumTitle", t.albumTitle)
                    put("artworkUrl", t.artworkUrl)
                    put("durationSec", t.durationSec)
                    put("explicit", t.explicit)
                }
                arr.put(
                    JSONObject().apply {
                        put("localFilePath", entry.localFilePath)
                        put("fileSizeBytes", entry.fileSizeBytes)
                        put("downloadedAtMs", entry.downloadedAtMs)
                        put("track", trackObj)
                    }
                )
            }
            val tmp = File(storageDir, "music_downloads_index.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        @Volatile
        private var instance: MusicDownloadManager? = null

        fun getInstance(context: Context): MusicDownloadManager {
            return instance ?: synchronized(this) {
                instance ?: MusicDownloadManager(context.applicationContext).also { instance = it }
            }
        }

        private const val MAX_CONCURRENT_MUSIC_DOWNLOADS = 2

        internal fun createForTesting(
            context: Context,
            okHttpClient: OkHttpClient,
            urlResolver: suspend (MusicTrack) -> Result<String>
        ): MusicDownloadManager = MusicDownloadManager(
            context = context,
            okHttpClient = okHttpClient,
            urlResolver = urlResolver
        )

        internal fun validateDownloadableAudioUrl(url: String): String? {
            if (url.isBlank()) return "No downloadable audio URL available for this track."
            val parsed = runCatching { java.net.URI(url) }.getOrNull()
            val scheme = parsed?.scheme?.lowercase()
            if (scheme != "https" || parsed.host.isNullOrBlank()) {
                return "Audio download requires a secure HTTPS file URL."
            }
            val pathLower = (parsed.path ?: url).lowercase()
            if (pathLower.endsWith(".m3u8") || pathLower.contains(".m3u8?") ||
                pathLower.endsWith(".mpd") || pathLower.contains(".mpd?")
            ) {
                return "Temporary streaming playlists (.m3u8/.mpd) cannot be downloaded."
            }
            return null
        }

        internal fun isUnsupportedStreamContentType(contentType: String): Boolean {
            return contentType.contains("text/html") ||
                contentType.contains("mpegurl") ||
                contentType.contains("dash+xml") ||
                contentType.contains("application/json")
        }

        internal fun inferAudioExtension(url: String, contentType: String): String {
            val lowerUrl = url.lowercase()
            return when {
                contentType.contains("mp4") || contentType.contains("m4a") || lowerUrl.contains(".m4a") -> "m4a"
                contentType.contains("aac") || lowerUrl.contains(".aac") -> "aac"
                contentType.contains("ogg") || lowerUrl.contains(".ogg") -> "ogg"
                contentType.contains("flac") || lowerUrl.contains(".flac") -> "flac"
                else -> "mp3"
            }
        }

        internal fun sanitizeTrackKey(trackId: String): String {
            val cleaned = trackId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            return cleaned.ifBlank { "track_${trackId.hashCode()}" }.take(80)
        }

        internal fun parseContentRangeTotal(contentRange: String?): Long? {
            val raw = contentRange?.trim().orEmpty()
            val slashIdx = raw.lastIndexOf('/')
            if (slashIdx < 0 || slashIdx + 1 >= raw.length) return null
            return raw.substring(slashIdx + 1).trim().toLongOrNull()?.takeIf { it > 0L }
        }
    }
}
