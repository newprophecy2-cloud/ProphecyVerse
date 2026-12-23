package com.example.data.download

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.EpisodeEntry
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntry
import com.example.data.membership.MembershipRepository
import com.example.data.remote.NetworkModule
import com.example.data.repository.AnimeRepository
import com.example.data.repository.UserFacingErrorMapper
import com.example.data.repository.VerifiedEpisodePlayback
import com.example.data.repository.resolveVerifiedPlaybackForEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

class DownloadManager private constructor(
    private val context: Context,
    private val database: AppDatabase = AppDatabase.getInstance(context),
    private val okHttpClient: OkHttpClient = NetworkModule.downloadOkHttpClient,
    private val publicVideoWriter: PublicVideoStorageWriter = AndroidMediaStoreVideoWriter(context),
    private val entitlementVerifier: suspend (String, String?) -> DownloadDestination = { epId, mType ->
        MembershipRepository.getInstance(context).authorizeDownloadDestination(epId, mType)
    },
    private val eligibilityChecker: () -> com.example.data.firebase.DownloadEligibility = {
        com.example.data.firebase.AuthManager.getInstance(context).checkDownloadEligibility()
    },
    private val sourceResolver: suspend (String, EpisodeEntry, String?, Boolean) -> Result<VerifiedEpisodePlayback> = { animeId, episode, preferredSourceId, forceFresh ->
        AnimeRepository.getInstance(context).resolveVerifiedPlaybackForEpisode(
            animeOrBackendId = animeId,
            episode = episode,
            preferredSourceId = preferredSourceId,
            forceResolveFresh = forceFresh,
            isForeground = false
        )
    },
    private val minRequiredFreeBytes: Long = 50L * 1024L * 1024L
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadDao: DownloadDao = database.downloadDao()

    // Bound simultaneous video downloads so many parallel streams cannot saturate the
    // shared 8-connection pool (head-of-line stalls + repeated connection setup).
    // Different episodes still download concurrently; the same episode never runs twice
    // (guarded by activeDownloadIds above this semaphore).
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_VIDEO_DOWNLOADS)

    // Track active jobs in memory
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeDownloadIds = ConcurrentHashMap.newKeySet<String>()
    private val completedDownloadIds = ConcurrentHashMap.newKeySet<String>()
    private val pendingPublicRecords = ConcurrentHashMap<String, PendingMediaRecord>()

    private class PermanentDownloadException(message: String) : IOException(message)

    /** Signed URL expired/was rejected mid-transfer: caller refreshes the source and resumes. */
    private class SourceExpiredException(message: String) : IOException(message)

    // Ephemeral download progress state for live UI observation
    data class LiveProgress(
        val episodeId: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long = 0L,
        val etaSeconds: Long? = null,
        val isPaused: Boolean = false
    )

    private val _liveProgressMap = MutableStateFlow<Map<String, LiveProgress>>(emptyMap())
    val liveProgressMap: StateFlow<Map<String, LiveProgress>> = _liveProgressMap.asStateFlow()

    data class StorageStats(
        val usedBytes: Long,
        val freeBytes: Long,
        val totalDeviceBytes: Long
    )

    private val _storageStats = MutableStateFlow(StorageStats(0L, 0L, 0L))
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val pendingEpisodeSubtitles = java.util.concurrent.ConcurrentHashMap<String, List<Pair<String, String>>>()

    @Volatile
    private var lastManifestDbUpdateMs: Long = 0L

    fun registerEpisodeSubtitles(episodeId: String, subtitles: List<Pair<String, String>>) {
        if (subtitles.isNotEmpty()) {
            pendingEpisodeSubtitles[episodeId] = subtitles
        }
    }

    private suspend fun savePendingSubtitles(episodeId: String, videoFile: File) {
        val subs = pendingEpisodeSubtitles[episodeId].orEmpty()
        if (subs.isEmpty()) return
        runCatching {
            com.example.data.subtitles.SubtitleRepository.saveSubtitlesAlongsideVideo(context, videoFile, subs)
        }.onFailure {
            Log.w(TAG, "Subtitle save failed for $episodeId (video download unaffected): ${it.message}")
        }
    }

    init {
        refreshStorageStats()
        reconcileInterruptedDownloads()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAllDownloads(): Flow<List<DownloadEntry>> =
        com.example.data.firebase.AuthManager.getInstance(context).ownerIdFlow.flatMapLatest { ownerId ->
            downloadDao.observeAllDownloadsForOwner(ownerId)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCompletedDownloads(): Flow<List<DownloadEntry>> =
        com.example.data.firebase.AuthManager.getInstance(context).ownerIdFlow.flatMapLatest { ownerId ->
            downloadDao.observeCompletedDownloadsForOwner(ownerId)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActiveDownloads(): Flow<List<DownloadEntry>> =
        com.example.data.firebase.AuthManager.getInstance(context).ownerIdFlow.flatMapLatest { ownerId ->
            downloadDao.observeActiveDownloadsForOwner(ownerId)
        }
    fun observeDownloadsForAnime(animeId: String): Flow<List<DownloadEntry>> = downloadDao.observeDownloadsForAnime(animeId)
    fun observeDownload(episodeId: String): Flow<DownloadEntry?> = downloadDao.observeDownload(episodeId)
    suspend fun getDownload(episodeId: String): DownloadEntry? = downloadDao.getDownload(episodeId)

    /**
     * Resolves the media stream and begins an app-private background download.
     */
    fun startOrResumeDownload(
        animeId: String,
        episodeId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String?,
        animeTitle: String,
        posterUrl: String?,
        mediaType: String? = "anime",
        preferredQuality: String? = null,
        preferredLanguage: String? = null,
        preferredSourceId: String? = null
    ) {
        if (!activeDownloadIds.add(episodeId)) {
            Log.d(TAG, "Download already active for episode: $episodeId")
            return
        }

        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
          try {
            downloadSemaphore.withPermit {
            try {
                val eligibility = eligibilityChecker()
                if (eligibility is com.example.data.firebase.DownloadEligibility.RequiresLogin) {
                    val authManager = com.example.data.firebase.AuthManager.getInstance(context)
                    authManager.setPendingDownload(
                        com.example.data.firebase.PendingDownload(
                            animeId = animeId,
                            episodeId = episodeId,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            episodeTitle = episodeTitle,
                            animeTitle = animeTitle,
                            posterUrl = posterUrl,
                            mediaType = mediaType,
                            preferredQuality = preferredQuality,
                            preferredLanguage = preferredLanguage,
                            preferredSourceId = preferredSourceId
                        )
                    )
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context,
                            "Downloads require an account. Please log in or register.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    return@launch
                } else if (eligibility is com.example.data.firebase.DownloadEligibility.Suspended) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context,
                            "Downloads disabled: ${eligibility.reason}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    return@launch
                }

                // Authoritative server + tier validation: permanently block NORMAL/GUEST users from downloading
                val targetDestination = try {
                    entitlementVerifier(episodeId, mediaType)
                } catch (authEx: Exception) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context,
                            authEx.message ?: "Downloads are available for Premium and NP-VIP members only.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    return@launch
                }

                val currentOwnerId = com.example.data.cloudflare.CloudflareApiClient.currentOwnerId(context)
                var existing = downloadDao.getDownload(episodeId)
                if (isCompletedDownloadValid(existing)) {
                    completedDownloadIds.add(episodeId)
                    Log.d(TAG, "Download already completed and verified for episode: $episodeId")
                    return@launch
                }
                completedDownloadIds.remove(episodeId)
                val wasPaused = existing?.downloadStatus == "PAUSED"
                if (existing == null) {
                    existing = DownloadEntry(
                        id = episodeId,
                        animeId = animeId,
                        animeTitle = animeTitle,
                        posterUrl = posterUrl,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        episodeTitle = episodeTitle,
                        downloadStatus = "QUEUED",
                        downloadedBytes = 0L,
                        totalBytes = 0L,
                        mediaType = mediaType,
                        quality = preferredQuality,
                        audioLanguage = preferredLanguage,
                        storageDestination = targetDestination.name,
                        createdAt = System.currentTimeMillis(),
                        ownerId = currentOwnerId
                    )
                    downloadDao.upsertDownload(existing)
                } else {
                    existing = existing.copy(
                        downloadStatus = if (wasPaused) "RESUMING" else "QUEUED",
                        errorMessage = null,
                        quality = preferredQuality ?: existing.quality,
                        audioLanguage = preferredLanguage ?: existing.audioLanguage,
                        storageDestination = targetDestination.name,
                        ownerId = currentOwnerId
                    )
                    downloadDao.upsertDownload(existing)
                }

                // Check device available storage
                val mediaDir = getAppPrivateMediaDir()
                val stat = StatFs(mediaDir.path)
                val availableBytes = stat.availableBytes
                if (availableBytes < minRequiredFreeBytes) {
                    downloadDao.upsertDownload(
                        existing.copy(
                            downloadStatus = "FAILED",
                            errorMessage = "Insufficient storage space on device"
                        )
                    )
                    return@launch
                }

                // Cache-first stream URL resolution (Room -> Firestore -> lazy discovery/Resolve)
                // PREPARING = resolving/validating the (possibly refreshed) source URL.
                downloadDao.updateStatusIfIn(
                    episodeId, "PREPARING",
                    listOf("QUEUED", "RESUMING", "PAUSED", "FAILED", "DOWNLOADING")
                )
                DownloadForegroundService.startIfNeeded(context)
                val episode = database.episodeDao().getEpisodeById(episodeId)
                    ?: EpisodeEntry(episodeId, animeId, seasonNumber, episodeNumber, title = episodeTitle)
                var resolutionResult = sourceResolver(
                    animeId,
                    episode,
                    preferredSourceId,
                    false
                )
                if (resolutionResult.isFailure && isTransientResolutionFailure(resolutionResult.exceptionOrNull())) {
                    delay(1_500L)
                    resolutionResult = sourceResolver(
                        animeId,
                        episode,
                        preferredSourceId,
                        false
                    )
                }
                var verified = resolutionResult.getOrNull()
                if (verified != null &&
                    (!com.example.data.streaming.SafePlaybackHeaders.isValidStreamUrl(verified.directData.playbackUrl) ||
                        com.example.data.repository.SourceExpiryTime.isExpiredOrInvalid(verified.directData.expiresAt))
                ) {
                    Log.w(TAG, "Resolved download URL was invalid or expired; forcing a fresh resolution for $episodeId")
                    verified = sourceResolver(
                        animeId,
                        episode,
                        preferredSourceId,
                        true
                    ).getOrNull()
                }
                val isMovie = mediaType.equals("movie", ignoreCase = true) ||
                    seasonNumber == 0 || episodeId.startsWith("movie_")
                val sanitizedAnime = animeTitle.ifBlank { animeId }.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
                val epLabel = if (isMovie) "Movie" else "Episode_${episodeNumber.toString().padStart(2, '0')}"
                val episodeDir = File(mediaDir, "$sanitizedAnime/$epLabel").apply { mkdirs() }
                val baseName = if (isMovie) sanitizedAnime else "Episode_${episodeNumber.toString().padStart(2, '0')}"
                val finalFile = File(episodeDir, "$baseName.mp4")
                val tempFile = File(episodeDir, "$baseName.tmp")
                val hasPartialOnDisk = existing.downloadedBytes > 0L ||
                    listOf(tempFile, File("${tempFile.absolutePath}.vid"), File("${tempFile.absolutePath}.aud"))
                        .any { it.exists() && it.length() > 0L }

                if (verified == null) {
                    val err = resolutionResult.exceptionOrNull()
                    downloadDao.upsertDownload(
                        existing.copy(
                            downloadStatus = "FAILED",
                            errorMessage = if (hasPartialOnDisk) {
                                UserFacingErrorMapper.downloadMessage(err, hasPartialBytes = true)
                            } else {
                                UserFacingErrorMapper.message(
                                    err,
                                    "No verified downloadable source is ready yet. Please try again."
                                )
                            }
                        )
                    )
                    return@launch
                }

                // If the resolved source is a streaming manifest (HLS/DASH), pick a direct MP4 candidate instead.
                verified = preferDirectMp4CandidateIfManifest(verified, animeId, episode, preferredQuality)

                val source = verified.source
                val playData = verified.directData
                val targetUrl = playData.playbackUrl
                val headers = playData.headers
                val protocolHint = playData.urlType
                existing = existing.copy(
                    downloadStatus = "DOWNLOADING",
                    downloadUrl = null,
                    quality = existing.quality ?: source.quality,
                    audioLanguage = existing.audioLanguage ?: source.language,
                    storageDestination = targetDestination.name
                )
                downloadDao.upsertDownload(existing)

                if (!com.example.data.streaming.SafePlaybackHeaders.isValidStreamUrl(targetUrl) ||
                    com.example.data.repository.SourceExpiryTime.isExpiredOrInvalid(playData.expiresAt)
                ) {
                    downloadDao.upsertDownload(
                        existing.copy(
                            downloadStatus = "FAILED",
                            errorMessage = if (hasPartialOnDisk) {
                                "Video source expired. Your downloaded part is saved — tap Resume to continue."
                            } else {
                                "No valid download URL available"
                            }
                        )
                    )
                    return@launch
                }

                if (targetDestination == DownloadDestination.PUBLIC_MEDIA_STORAGE) {
                    // Clean up any stale pending public record before starting/retrying so no duplicates linger.
                    pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                }

                // Refresh-aware loop: if the signed URL expires mid-transfer (401/403/404/410
                // from the CDN), re-resolve a fresh authorized URL for the active source and
                // resume from the exact partial byte offset instead of failing with "No playable source".
                var activeSourceId = source.id.takeIf { it.isNotBlank() } ?: preferredSourceId
                var activeProtocolIsManifest = isManifestTarget(targetUrl, protocolHint)
                var activeExpectedSize = source.sizeBytes?.takeIf { it > 0L } ?: existing.totalBytes
                var currentUrl = targetUrl
                var currentHeaders = headers
                var currentHint = protocolHint
                var refreshAttempts = 0
                while (true) {
                    try {
                        executeDownloadLoop(
                            episodeId = episodeId,
                            url = currentUrl,
                            headers = currentHeaders,
                            tempFile = tempFile,
                            finalFile = finalFile,
                            entry = existing,
                            protocolHint = currentHint
                        )
                        break
                    } catch (expired: SourceExpiredException) {
                        if (completedDownloadIds.contains(episodeId)) break
                        val dbNow = downloadDao.getDownload(episodeId)?.downloadStatus
                        if (dbNow in setOf("COMPLETED", "PAUSED", "CANCELLED")) break
                        if (refreshAttempts >= MAX_SOURCE_REFRESHES) throw expired
                        refreshAttempts++
                        val partialBytes = if (tempFile.exists()) tempFile.length() else 0L
                        Log.w(TAG, "Source expired for $episodeId at $partialBytes bytes; refreshing source=$activeSourceId (attempt $refreshAttempts/$MAX_SOURCE_REFRESHES)")
                        downloadDao.updateStatusIfIn(episodeId, "REFRESHING_SOURCE", listOf("DOWNLOADING", "PREPARING", "RECONNECTING", "QUEUED", "RESUMING"))
                        var refreshed = sourceResolver(animeId, episode, activeSourceId, true).getOrNull()
                        if (refreshed != null && !activeProtocolIsManifest) {
                            refreshed = preferDirectMp4CandidateIfManifest(refreshed, animeId, episode, existing.quality ?: preferredQuality)
                        }
                        val freshUrl = refreshed?.directData?.playbackUrl
                        if (refreshed == null || freshUrl.isNullOrBlank() ||
                            !com.example.data.streaming.SafePlaybackHeaders.isValidStreamUrl(freshUrl)
                        ) {
                            throw expired
                        }
                        val freshHint = refreshed.directData.urlType
                        val newIsManifest = isManifestTarget(freshUrl, freshHint)
                        val newExpectedSize = refreshed.source.sizeBytes?.takeIf { it > 0L } ?: 0L
                        val knownDbTotal = downloadDao.getDownload(episodeId)?.totalBytes ?: activeExpectedSize
                        val incompatiblePartial = (newIsManifest != activeProtocolIsManifest) ||
                            (!newIsManifest && knownDbTotal > 0L && newExpectedSize > 0L && newExpectedSize != knownDbTotal)
                        if (incompatiblePartial) {
                            Log.w(TAG, "Refreshed source for $episodeId is incompatible with partial file; clearing stale partial state")
                            cleanupPartialFiles(tempFile)
                            downloadDao.updateProgressIfNotCompleted(episodeId, "REFRESHING_SOURCE", 0L, newExpectedSize)
                        }
                        activeSourceId = refreshed.source.id.takeIf { it.isNotBlank() } ?: activeSourceId
                        activeProtocolIsManifest = newIsManifest
                        if (newExpectedSize > 0L) activeExpectedSize = newExpectedSize
                        currentUrl = freshUrl
                        currentHeaders = refreshed.directData.headers
                        currentHint = freshHint
                        downloadDao.updateStatusIfIn(episodeId, "DOWNLOADING", listOf("REFRESHING_SOURCE"))
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Download error for $episodeId", e)
                pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                val current = downloadDao.getDownload(episodeId)
                if (current != null &&
                    current.downloadStatus !in setOf("PAUSED", "COMPLETED", "CANCELLED", "VERIFYING") &&
                    !completedDownloadIds.contains(episodeId)
                ) {
                    val hasPartial = current.downloadedBytes > 0L ||
                        (current.localFilePath.isNullOrBlank() && runCatching {
                            val dir = getAppPrivateMediaDir()
                            dir.walkTopDown().any { it.isFile && (it.name.endsWith(".tmp") || it.name.endsWith(".vid")) && it.length() > 0L }
                        }.getOrDefault(false))
                    downloadDao.upsertDownload(
                        current.copy(
                            downloadStatus = "FAILED",
                            errorMessage = UserFacingErrorMapper.downloadMessage(e, hasPartial)
                        )
                    )
                }
            } finally {
                activeJobs.remove(episodeId)
                activeDownloadIds.remove(episodeId)
                removeLiveProgress(episodeId)
                refreshStorageStats()
            }
            }
          } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
          } finally {
            activeJobs.remove(episodeId)
            activeDownloadIds.remove(episodeId)
            removeLiveProgress(episodeId)
          }
        }

        activeJobs[episodeId] = job
        job.start()
    }

    private suspend fun executeDownloadLoop(
        episodeId: String,
        url: String,
        headers: List<List<String>>,
        tempFile: File,
        finalFile: File,
        entry: DownloadEntry,
        protocolHint: String?
    ) {
        var attempt = 0
        while (true) {
            if (completedDownloadIds.contains(episodeId)) return
            val dbStatus = downloadDao.getDownload(episodeId)?.downloadStatus
            if (dbStatus in setOf("COMPLETED", "PAUSED", "CANCELLED")) return
            try {
                executeDownloadAttempt(episodeId, url, headers, tempFile, finalFile, entry, protocolHint)
                return
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (expiredStream: StreamingSegmentDownloader.SourceExpiredStreamException) {
                // HLS/DASH segment or playlist URL expired mid-transfer: refresh source and resume.
                throw SourceExpiredException(expiredStream.message.orEmpty())
            } catch (permanent: PermanentDownloadException) {
                // A permanent-looking HTTP rejection mid-transfer is usually an EXPIRED
                // signed URL, not a missing source: convert to a refresh-and-resume.
                // Genuine local verification failures stay permanent.
                val kind = UserFacingErrorMapper.classify(permanent)
                if (kind == com.example.data.repository.DownloadFailureKind.SOURCE_EXPIRED) {
                    throw SourceExpiredException(permanent.message.orEmpty())
                }
                throw permanent
            } catch (nonRetryable: StreamingSegmentDownloader.NonRetryableStreamException) {
                val kind = UserFacingErrorMapper.classify(nonRetryable)
                if (kind == com.example.data.repository.DownloadFailureKind.SOURCE_EXPIRED) {
                    throw SourceExpiredException(nonRetryable.message.orEmpty())
                }
                throw nonRetryable
            } catch (interrupted: IOException) {
                if (completedDownloadIds.contains(episodeId)) return
                val latestStatus = downloadDao.getDownload(episodeId)?.downloadStatus
                if (latestStatus in setOf("COMPLETED", "PAUSED", "CANCELLED")) return
                val kind = UserFacingErrorMapper.classify(interrupted)
                if (kind == com.example.data.repository.DownloadFailureKind.SOURCE_EXPIRED) {
                    throw SourceExpiredException(interrupted.message.orEmpty())
                }
                if (kind == com.example.data.repository.DownloadFailureKind.VERIFICATION_FAILED) {
                    throw interrupted
                }
                if (attempt >= MAX_INTERRUPTED_RETRIES) throw interrupted
                attempt++
                downloadDao.updateStatusIfIn(episodeId, "RECONNECTING", listOf("DOWNLOADING", "PREPARING"))
                Log.w(
                    TAG,
                    "Download interrupted ($kind) for $episodeId; reconnecting from temp file " +
                        "(attempt $attempt/$MAX_INTERRUPTED_RETRIES)",
                    interrupted
                )
                delay(RETRY_DELAY_MS * attempt)
                downloadDao.updateStatusIfIn(episodeId, "DOWNLOADING", listOf("RECONNECTING"))
            }
        }
    }

    private suspend fun executeDownloadAttempt(
        episodeId: String,
        url: String,
        headers: List<List<String>>,
        tempFile: File,
        finalFile: File,
        entry: DownloadEntry,
        protocolHint: String?
    ) = withContext(Dispatchers.IO) {
        if (completedDownloadIds.contains(episodeId)) return@withContext

        // Bug A fix: route HLS/DASH manifests directly to the segment downloader BEFORE
        // sending any HTTP Range header or deleting tempFile/.segmeta.
        if (isManifestTarget(url, protocolHint)) {
            downloadManifestAndFinalize(episodeId, url, headers, tempFile, finalFile, entry)
            return@withContext
        }

        var downloadedBytes = if (tempFile.exists()) tempFile.length() else 0L

        val effectiveHeaders = sanitizeDownloadHeaders(url, headers)
        val reqBuilder = Request.Builder().url(url)
        effectiveHeaders.forEach { pair ->
            if (pair.size >= 2) reqBuilder.header(pair[0], pair[1])
        }

        // Support HTTP Range requests for resume
        if (downloadedBytes > 0L) {
            reqBuilder.header("Range", "bytes=$downloadedBytes-")
        }

        var response = okHttpClient.newCall(reqBuilder.build()).execute()
        if ((response.code == 403 || response.code == 429) && effectiveHeaders.any { it.size >= 2 && it[0].equals("Referer", ignoreCase = true) }) {
            response.close()
            val noRefReq = Request.Builder().url(url).apply {
                effectiveHeaders.filterNot { it.size >= 2 && it[0].equals("Referer", ignoreCase = true) }
                    .forEach { if (it.size >= 2) header(it[0], it[1]) }
                if (downloadedBytes > 0L) header("Range", "bytes=$downloadedBytes-")
            }.build()
            response = okHttpClient.newCall(noRefReq).execute()
        }
        if (downloadedBytes > 0L && response.isSuccessful && response.code != 206) {
            // Check Content-Type before deleting tempFile: if this turned out to be a manifest
            // without a .m3u8/.mpd hint, preserve tempFile/.segmeta and route to manifest flow.
            if (isManifestResponse(response, url, protocolHint)) {
                response.close()
                downloadManifestAndFinalize(episodeId, url, headers, tempFile, finalFile, entry)
                return@withContext
            }
            // The server ignored Range (or returned a non-partial 200 full response). Restart from byte zero.
            response.close()
            tempFile.delete()
            downloadedBytes = 0L
            response = okHttpClient.newCall(
                Request.Builder().url(url).apply {
                    effectiveHeaders.forEach { if (it.size >= 2) header(it[0], it[1]) }
                }.build()
            ).execute()
        }
        if (downloadedBytes > 0L && response.code == 206) {
            val contentRange = response.header("Content-Range")
            val returnedOffset = contentRange
                ?.substringAfter("bytes ", "")
                ?.substringBefore('-')
                ?.toLongOrNull()
            val returnedTotal = parseContentRangeTotalBytes(contentRange)
            val persistedTotal = downloadDao.getDownload(episodeId)?.totalBytes?.takeIf { it > 0L }
                ?: entry.totalBytes.takeIf { it > 0L }
            val totalMismatch = persistedTotal != null && returnedTotal != null && returnedTotal != persistedTotal
            if (returnedOffset != downloadedBytes || totalMismatch) {
                // Never append bytes unless the server confirms the exact requested offset and total size.
                response.close()
                tempFile.delete()
                downloadedBytes = 0L
                response = okHttpClient.newCall(
                    Request.Builder().url(url).apply {
                        effectiveHeaders.forEach { if (it.size >= 2) header(it[0], it[1]) }
                    }.build()
                ).execute()
            }
        }
        if (!response.isSuccessful && response.code != 206) {
            if (response.code == 416) {
                val persistedTotal = downloadDao.getDownload(episodeId)?.totalBytes?.takeIf { it > 0L }
                    ?: entry.totalBytes.takeIf { it > 0L }
                val rangeTotal = parseContentRangeTotalBytes(response.header("Content-Range"))
                    ?: persistedTotal
                response.close()
                // Critical fix: if tempFile is ALREADY at 100% of server total, verify & finalize instead of deleting and restarting from 1%!
                if (tempFile.exists() && tempFile.length() > 0L && rangeTotal != null && tempFile.length() == rangeTotal) {
                    verifyAndFinalizeFile(episodeId, tempFile, finalFile, rangeTotal, entry)
                    return@withContext
                }
                tempFile.delete()
                downloadedBytes = 0L
                val restartResp = okHttpClient.newCall(
                    Request.Builder().url(url).apply {
                        effectiveHeaders.forEach { if (it.size >= 2) header(it[0], it[1]) }
                    }.build()
                ).execute()
                if (!restartResp.isSuccessful) {
                    val code = restartResp.code
                    restartResp.close()
                    throw PermanentDownloadException("HTTP $code")
                }
                if (isManifestResponse(restartResp, url, protocolHint)) {
                    restartResp.close()
                    downloadManifestAndFinalize(episodeId, url, headers, tempFile, finalFile, entry)
                    return@withContext
                }
                streamResponseBody(episodeId, restartResp, tempFile, finalFile, 0L, entry)
                return@withContext
            } else {
                val code = response.code
                response.close()
                if (code in setOf(400, 401, 403, 404, 410, 451)) {
                    throw PermanentDownloadException("HTTP $code")
                }
                throw IOException("HTTP $code")
            }
        }

        if (isManifestResponse(response, url, protocolHint)) {
            response.close()
            downloadManifestAndFinalize(episodeId, url, headers, tempFile, finalFile, entry)
            return@withContext
        }
        streamResponseBody(episodeId, response, tempFile, finalFile, downloadedBytes, entry)
    }

    private suspend fun downloadManifestAndFinalize(
        episodeId: String,
        url: String,
        headers: List<List<String>>,
        tempFile: File,
        finalFile: File,
        entry: DownloadEntry
    ) {
        StreamingSegmentDownloader.downloadManifest(
            okHttpClient = okHttpClient,
            manifestUrl = url,
            headers = headers,
            preferredQuality = entry.quality,
            tempFile = tempFile,
            finalFile = finalFile,
            isCancelledOrPaused = {
                val job = activeJobs[episodeId]
                job == null || !job.isActive
            },
            onProgress = { dl, total, speed ->
                // Throttle DB writes the same way as the direct path (was: one Room write
                // per segment). Live in-memory progress still updates on every callback.
                val now = System.currentTimeMillis()
                if (now - lastManifestDbUpdateMs >= 3000L || dl >= total) {
                    lastManifestDbUpdateMs = now
                    downloadDao.updateProgress(episodeId, "DOWNLOADING", dl, total)
                }
                updateLiveProgress(episodeId, dl, total, speed)
            }
        )
        val job = activeJobs[episodeId]
        if (job == null || !job.isActive) {
            // Segment download stopped early (job replaced/cancelled without pauseDownload).
            // Persist PAUSED with NonCancellable so Room writes reliably even on job cancel.
            withContext(NonCancellable) {
                val onDisk = listOf(tempFile, File("${tempFile.absolutePath}.vid"), File("${tempFile.absolutePath}.aud"))
                    .sumOf { if (it.exists()) it.length() else 0L }
                val latestTotal = downloadDao.getDownload(episodeId)?.totalBytes ?: entry.totalBytes
                downloadDao.updateProgressIfNotCompleted(episodeId, "PAUSED", onDisk, latestTotal)
                removeLiveProgress(episodeId)
            }
            return
        }
        if (finalFile.exists() && finalFile.canRead() && finalFile.length() > 0L) {
            downloadDao.updateProgress(episodeId, "VERIFYING", finalFile.length(), finalFile.length())
            markCompletedIdempotent(episodeId, finalFile, entry)
        } else {
            throw IOException("Downloaded stream file is empty or unavailable")
        }
    }

    private fun parseContentRangeTotalBytes(contentRange: String?): Long? {
        val raw = contentRange?.trim().orEmpty()
        val slashIdx = raw.lastIndexOf('/')
        if (slashIdx < 0 || slashIdx + 1 >= raw.length) return null
        return raw.substring(slashIdx + 1).trim().toLongOrNull()?.takeIf { it > 0L }
    }

    private fun isCompletedDownloadValid(entry: DownloadEntry?): Boolean {
        if (entry == null || entry.downloadStatus != "COMPLETED") return false
        val path = entry.localFilePath?.trim().orEmpty()
        if (path.isNotBlank()) {
            val f = File(path)
            if (f.exists() && f.isFile && f.canRead() && f.length() > 0L) return true
        }
        val uriStr = entry.publicMediaUri?.trim().orEmpty()
        if (uriStr.isNotBlank()) {
            val ok = runCatching {
                context.contentResolver.openAssetFileDescriptor(android.net.Uri.parse(uriStr), "r")?.use {
                    it.length != 0L
                } ?: false
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private suspend fun verifyAndFinalizeFile(
        episodeId: String,
        tempFile: File,
        finalFile: File,
        expectedTotalBytes: Long,
        entry: DownloadEntry
    ) {
        if (completedDownloadIds.contains(episodeId)) return
        val existing = downloadDao.getDownload(episodeId)
        if (existing?.downloadStatus == "COMPLETED" && isCompletedDownloadValid(existing)) {
            completedDownloadIds.add(episodeId)
            return
        }

        val currentLen = if (tempFile.exists()) tempFile.length() else 0L
        downloadDao.updateProgress(episodeId, "VERIFYING", currentLen, expectedTotalBytes.coerceAtLeast(currentLen))

        if (!tempFile.exists() || !tempFile.canRead() || currentLen <= 0L) {
            throw PermanentDownloadException("Downloaded file is empty or unavailable")
        }

        if (expectedTotalBytes > 0L && currentLen != expectedTotalBytes) {
            if (currentLen < expectedTotalBytes) {
                throw IOException("Incomplete download ($currentLen / $expectedTotalBytes bytes)")
            } else {
                tempFile.delete()
                throw PermanentDownloadException("Downloaded file size mismatch ($currentLen vs $expectedTotalBytes bytes)")
            }
        }

        if (finalFile.exists()) finalFile.delete()
        val moved = tempFile.renameTo(finalFile) || runCatching {
            tempFile.inputStream().use { input ->
                FileOutputStream(finalFile).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            tempFile.delete()
            true
        }.getOrDefault(false)

        if (!moved || !finalFile.exists() || !finalFile.canRead() || finalFile.length() <= 0L) {
            throw PermanentDownloadException("Failed to finalize downloaded file")
        }

        markCompletedIdempotent(episodeId, finalFile, entry)
    }

    private suspend fun markCompletedIdempotent(
        episodeId: String,
        finalFile: File,
        entry: DownloadEntry
    ) {
        if (!completedDownloadIds.add(episodeId)) return
        val latest = downloadDao.getDownload(episodeId) ?: entry
        if (latest.downloadStatus == "COMPLETED" && isCompletedDownloadValid(latest)) return
        val finalSize = finalFile.length()

        if (latest.storageDestination == DownloadDestination.PUBLIC_MEDIA_STORAGE.name) {
            val isMovie = latest.mediaType.equals("movie", ignoreCase = true) ||
                latest.seasonNumber == 0 || episodeId.startsWith("movie_")
            val mimeType = "video/mp4"
            val displayName = DownloadDestinationPolicy.buildPublicDisplayName(
                animeTitle = latest.animeTitle,
                seasonNumber = latest.seasonNumber,
                episodeNumber = latest.episodeNumber,
                quality = latest.quality,
                isMovie = isMovie,
                mimeType = mimeType
            )
            val pendingRecord = publicVideoWriter.createPendingVideo(displayName, mimeType).getOrElse { err ->
                completedDownloadIds.remove(episodeId)
                throw PermanentDownloadException(err.message ?: "Unable to create MediaStore record in Movies/ProphecyVerse/")
            }
            pendingPublicRecords[episodeId] = pendingRecord
            try {
                publicVideoWriter.openOutputStream(pendingRecord).use { out ->
                    finalFile.inputStream().use { input ->
                        input.copyTo(out)
                        out.flush()
                    }
                }
                val committed = publicVideoWriter.commitPendingVideo(pendingRecord, finalSize)
                pendingPublicRecords.remove(episodeId)
                val record = committed.getOrElse { err ->
                    publicVideoWriter.cleanupPendingVideo(pendingRecord)
                    completedDownloadIds.remove(episodeId)
                    throw PermanentDownloadException(err.message ?: "Failed to save video to Movies/ProphecyVerse/")
                }
                finalFile.delete()
                downloadDao.upsertDownload(
                    latest.copy(
                        downloadStatus = "COMPLETED",
                        downloadedBytes = record.byteSize,
                        totalBytes = record.byteSize,
                        localFilePath = record.filePathOrNull,
                        storageDestination = DownloadDestination.PUBLIC_MEDIA_STORAGE.name,
                        publicMediaUri = record.uriString,
                        publicRelativePath = record.relativePath,
                        errorMessage = null
                    )
                )
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching {
                        android.widget.Toast.makeText(
                            context,
                            DownloadUiStatus.PUBLIC_MOVIES_SUCCESS_MESSAGE,
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                refreshStorageStats()
                return
            } catch (e: Exception) {
                pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                completedDownloadIds.remove(episodeId)
                throw e
            }
        }

        downloadDao.upsertDownload(
            latest.copy(
                downloadStatus = "COMPLETED",
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                localFilePath = finalFile.absolutePath,
                errorMessage = null
            )
        )
        savePendingSubtitles(episodeId, finalFile)
        refreshStorageStats()
    }

    private fun sanitizeDownloadHeaders(url: String, headers: List<List<String>>): List<List<String>> {
        val isBcdn = com.example.data.remote.moviebox.MovieBoxAdapter.isBcdnNoRefererHost(url)
        return if (isBcdn) {
            headers.filterNot { it.size >= 2 && (it[0].equals("Referer", ignoreCase = true) || it[0].equals("Origin", ignoreCase = true)) }
        } else {
            headers
        }
    }

    private suspend fun preferDirectMp4CandidateIfManifest(
        initial: VerifiedEpisodePlayback,
        animeId: String,
        episode: EpisodeEntry,
        preferredQuality: String?
    ): VerifiedEpisodePlayback {
        if (!isManifestTarget(initial.directData.playbackUrl, initial.directData.urlType)) {
            return initial
        }
        val directCandidates = initial.candidates.filter { cand ->
            cand.downloadable != false && cand.id != initial.source.id
        }.sortedByDescending { (it.sizeBytes ?: 0L) > 0L }
        val picked = directCandidates.firstOrNull { cand ->
            preferredQuality == null || cand.quality?.contains(preferredQuality, ignoreCase = true) == true
        } ?: directCandidates.firstOrNull()
        if (picked != null) {
            val directRes = sourceResolver(animeId, episode, picked.id, false).getOrNull()
            if (directRes != null) {
                return directRes
            }
        }
        return initial
    }

    private fun cleanupPartialFiles(tempFile: File) {
        val candidates = listOf(
            tempFile,
            File("${tempFile.absolutePath}.segmeta"),
            File("${tempFile.absolutePath}.vid"),
            File("${tempFile.absolutePath}.vid.segmeta"),
            File("${tempFile.absolutePath}.aud"),
            File("${tempFile.absolutePath}.aud.segmeta"),
            File("${tempFile.absolutePath}.mux")
        )
        candidates.forEach { runCatching { if (it.exists()) it.delete() } }
    }

    private fun isManifestTarget(url: String, protocolHint: String?): Boolean {
        val hint = protocolHint.orEmpty().lowercase()
        val path = url.substringBefore('?').lowercase()
        return hint in setOf("hls", "dash", "m3u8", "mpd") ||
            path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    private fun isManifestResponse(response: okhttp3.Response, url: String, protocolHint: String?): Boolean {
        val contentType = response.header("Content-Type").orEmpty().lowercase()
        return isManifestTarget(url, protocolHint) ||
            contentType.contains("mpegurl") || contentType.contains("m3u8") ||
            contentType.contains("dash+xml") || contentType.contains("application/mpd")
    }

    private suspend fun streamResponseBody(
        episodeId: String,
        response: okhttp3.Response,
        tempFile: File,
        finalFile: File,
        alreadyDownloaded: Long,
        entry: DownloadEntry
    ) = withContext(Dispatchers.IO) {
        val body = response.body ?: throw IllegalStateException("Empty download response body")
        val contentLength = body.contentLength()
        // Never treat unknown contentLength (-1L) as alreadyDownloaded (which causes fake 100% progress!)
        val totalBytes = if (contentLength > 0L) alreadyDownloaded + contentLength else 0L

        // Buffered I/O: the raw FileOutputStream/RandomAccessFile issued one syscall per
        // 64 KiB chunk straight from the network loop. Buffering both sides (256 KiB out,
        // 64 KiB in) coalesces writes without loading the video into RAM.
        // RandomAccessFile is Closeable but not an OutputStream, so wrap its channel
        // via FileOutputStream(fd) after seeking — writes continue at the resume offset.
        val rawOutput: java.io.Closeable = if (alreadyDownloaded > 0L) {
            RandomAccessFile(tempFile, "rw").apply { seek(alreadyDownloaded) }
        } else {
            FileOutputStream(tempFile)
        }
        val output: java.io.OutputStream = BufferedOutputStream(
            when (val r = rawOutput) {
                is RandomAccessFile -> FileOutputStream(r.fd)
                is FileOutputStream -> r
                else -> throw IllegalStateException("Unexpected download output type")
            },
            BUFFER_SIZE_BYTES
        )

        var currentDownloaded = alreadyDownloaded
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        val inputStream = BufferedInputStream(body.byteStream(), BUFFER_SIZE_BYTES)

        var lastDbUpdateTime = System.currentTimeMillis()
        var lastUiUpdateTime = 0L
        var lastSpeedTime = System.currentTimeMillis()
        var bytesSinceLastSpeed = 0L
        var currentSpeed = 0L

        try {
            while (true) {
                val currentJob = activeJobs[episodeId]
                if (currentJob == null || !currentJob.isActive) {
                    // NEVER exit silently: a job can become inactive without pauseDownload()
                    // running (e.g. cancelled directly or process recreated). Flush and persist
                    // PAUSED inside NonCancellable so Room writes reliably even on cancellation,
                    // while never overwriting COMPLETED or zeroing out a valid totalBytes.
                    withContext(NonCancellable) {
                        runCatching { output.flush() }
                        if (!completedDownloadIds.contains(episodeId)) {
                            val persistedTotal = maxOf(totalBytes, downloadDao.getDownload(episodeId)?.totalBytes ?: 0L)
                            downloadDao.updateProgressIfNotCompleted(episodeId, "PAUSED", currentDownloaded, persistedTotal)
                        }
                        removeLiveProgress(episodeId)
                    }
                    return@withContext
                }

                val read = inputStream.read(buffer)
                if (read == -1) break

                output.write(buffer, 0, read)

                currentDownloaded += read
                bytesSinceLastSpeed += read

                val now = System.currentTimeMillis()
                if (now - lastSpeedTime >= 1000) {
                    currentSpeed = bytesSinceLastSpeed * 1000 / (now - lastSpeedTime)
                    bytesSinceLastSpeed = 0L
                    lastSpeedTime = now
                }

                // Throttle live in-memory progress updates to ~250ms to avoid UI recomposition overhead
                if (now - lastUiUpdateTime >= 250L) {
                    updateLiveProgress(episodeId, currentDownloaded, totalBytes, currentSpeed)
                    lastUiUpdateTime = now
                }

                // Periodically update database every 3 seconds
                if (now - lastDbUpdateTime >= 3000) {
                    downloadDao.updateProgress(episodeId, "DOWNLOADING", currentDownloaded, totalBytes)
                    lastDbUpdateTime = now
                }
            }

            output.flush()
            when (rawOutput) {
                is RandomAccessFile -> rawOutput.fd.sync()
                is FileOutputStream -> rawOutput.fd.sync()
            }
            output.close()
            inputStream.close()

            updateLiveProgress(episodeId, currentDownloaded, totalBytes, currentSpeed)
            verifyAndFinalizeFile(episodeId, tempFile, finalFile, totalBytes, entry)
        } finally {
            try { output.close() } catch (_: Exception) {}
            try { rawOutput.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
            try { response.close() } catch (_: Exception) {}
        }
    }

    fun pauseDownload(episodeId: String) {
        val job = activeJobs.remove(episodeId)
        job?.cancel()
        pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
        scope.launch {
            // Atomic guarded transition: never overwrite a row that concurrently reached
            // VERIFYING/COMPLETED (finalize in flight) or was cancelled/deleted. VERIFYING
            // is pausable here only if finalize has not committed — the guarded update
            // makes that check-and-set a single SQL statement instead of a racy read-then-write.
            downloadDao.updateStatusIfIn(
                episodeId,
                "PAUSED",
                listOf("QUEUED", "PENDING_RESOLUTION", "DOWNLOADING", "RESUMING", "SAVING_TO_STORAGE", "VERIFYING", "PREPARING", "RECONNECTING", "REFRESHING_SOURCE", "FINALIZING")
            )
            removeLiveProgress(episodeId)
        }
    }

    fun cancelDownload(episodeId: String) {
        val job = activeJobs.remove(episodeId)
        job?.cancel()
        pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
        scope.launch {
            val current = downloadDao.getDownload(episodeId)
            if (current != null) {
                // Delete internal temp file if any (matching exact folder structure)
                val mediaDir = getAppPrivateMediaDir()
                val isMovie = current.mediaType.equals("movie", ignoreCase = true) ||
                    current.seasonNumber == 0 || current.id.startsWith("movie_")
                val sanitizedAnime = current.animeTitle.ifBlank { current.animeId }.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
                val epLabel = if (isMovie) "Movie" else "Episode_${current.episodeNumber.toString().padStart(2, '0')}"
                val baseName = if (isMovie) sanitizedAnime else "Episode_${current.episodeNumber.toString().padStart(2, '0')}"
                val tempFile = File(File(mediaDir, "$sanitizedAnime/$epLabel"), "$baseName.tmp")
                if (tempFile.exists()) tempFile.delete()
                if (current.downloadStatus != "COMPLETED") {
                    publicVideoWriter.deleteCommittedVideo(current.publicMediaUri, null)
                }
                downloadDao.deleteDownload(episodeId)
            }
            removeLiveProgress(episodeId)
            refreshStorageStats()
        }
    }

    /** True while at least one download job is running (used by the foreground service). */
    fun hasActiveDownloads(): Boolean = activeJobs.values.any { it.isActive }

    /** Cancels every active download (notification Cancel action). Completed files are untouched. */
    fun cancelAllActiveDownloads() {
        val ids = activeJobs.keys.toList()
        ids.forEach { cancelDownload(it) }
    }

    fun deleteDownloadedFile(episodeId: String) {
        scope.launch {
            val current = downloadDao.getDownload(episodeId)
            if (current != null) {
                if (current.isPublicMobileStorage) {
                    publicVideoWriter.deleteCommittedVideo(current.publicMediaUri, current.localFilePath)
                } else {
                    current.localFilePath?.let { path ->
                        val f = File(path)
                        if (f.exists()) f.delete()
                    }
                }
                downloadDao.deleteDownload(episodeId)
            }
            refreshStorageStats()
        }
    }

    private suspend fun executePublicMediaDownloadLoop(
        episodeId: String,
        url: String,
        headers: List<List<String>>,
        entry: DownloadEntry,
        isMovie: Boolean,
        protocolHint: String?
    ) {
        var attempt = 0
        while (true) {
            if (completedDownloadIds.contains(episodeId)) return
            val dbStatus = downloadDao.getDownload(episodeId)?.downloadStatus
            if (dbStatus in setOf("COMPLETED", "PAUSED", "CANCELLED")) return
            try {
                executePublicMediaDownloadAttempt(episodeId, url, headers, entry, isMovie, protocolHint)
                return
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                throw cancelled
            } catch (permanent: PermanentDownloadException) {
                pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                throw permanent
            } catch (interrupted: IOException) {
                pendingPublicRecords.remove(episodeId)?.let { publicVideoWriter.cleanupPendingVideo(it) }
                if (completedDownloadIds.contains(episodeId)) return
                val latestStatus = downloadDao.getDownload(episodeId)?.downloadStatus
                if (latestStatus in setOf("COMPLETED", "PAUSED", "CANCELLED")) return
                if (attempt >= MAX_INTERRUPTED_RETRIES) throw interrupted
                attempt++
                Log.w(
                    TAG,
                    "NP-VIP public storage download interrupted for $episodeId; retrying attempt $attempt/$MAX_INTERRUPTED_RETRIES",
                    interrupted
                )
                delay(RETRY_DELAY_MS * attempt)
            }
        }
    }

    private suspend fun executePublicMediaDownloadAttempt(
        episodeId: String,
        url: String,
        headers: List<List<String>>,
        entry: DownloadEntry,
        isMovie: Boolean,
        protocolHint: String?
    ) = withContext(Dispatchers.IO) {
        val effectiveHeaders = sanitizeDownloadHeaders(url, headers)
        val reqBuilder = Request.Builder().url(url)
        effectiveHeaders.forEach { pair ->
            if (pair.size >= 2) reqBuilder.header(pair[0], pair[1])
        }

        var response = okHttpClient.newCall(reqBuilder.build()).execute()
        if ((response.code == 403 || response.code == 429) && effectiveHeaders.any { it.size >= 2 && it[0].equals("Referer", ignoreCase = true) }) {
            response.close()
            val noRefReq = Request.Builder().url(url).apply {
                effectiveHeaders.filterNot { it.size >= 2 && it[0].equals("Referer", ignoreCase = true) }
                    .forEach { if (it.size >= 2) header(it[0], it[1]) }
            }.build()
            response = okHttpClient.newCall(noRefReq).execute()
        }
        response.use { resp ->
            if (!resp.isSuccessful) {
                downloadDao.upsertDownload(
                    entry.copy(
                        downloadStatus = "FAILED",
                        errorMessage = UserFacingErrorMapper.message(IllegalStateException("HTTP ${resp.code}"))
                    )
                )
                return@withContext
            }
            if (isManifestResponse(resp, url, protocolHint)) {
                downloadDao.upsertDownload(
                    entry.copy(
                        downloadStatus = "FAILED",
                        errorMessage = "HLS/DASH streams are not supported for complete downloads"
                    )
                )
                return@withContext
            }

            val body = resp.body ?: throw IllegalStateException("Empty download response body")
            val mimeType = DownloadDestinationPolicy.resolveVideoMimeType(resp.header("Content-Type"), url)
            val displayName = DownloadDestinationPolicy.buildPublicDisplayName(
                animeTitle = entry.animeTitle,
                seasonNumber = entry.seasonNumber,
                episodeNumber = entry.episodeNumber,
                quality = entry.quality,
                isMovie = isMovie,
                mimeType = mimeType
            )

            val pendingRecord = publicVideoWriter.createPendingVideo(displayName, mimeType).getOrElse { err ->
                downloadDao.upsertDownload(
                    entry.copy(
                        downloadStatus = "FAILED",
                        errorMessage = err.message ?: "Unable to create MediaStore record in Movies/ProphecyVerse/"
                    )
                )
                return@withContext
            }
            pendingPublicRecords[episodeId] = pendingRecord

            val contentLength = body.contentLength()
            val totalBytes = if (contentLength > 0L) contentLength else 0L
            var currentDownloaded = 0L
            val buffer = ByteArray(64 * 1024)
            val inputStream = body.byteStream()
            val outputStream = try {
                publicVideoWriter.openOutputStream(pendingRecord)
            } catch (e: Exception) {
                pendingPublicRecords.remove(episodeId)
                publicVideoWriter.cleanupPendingVideo(pendingRecord)
                throw IOException("Failed to open MediaStore output stream", e)
            }

            var lastDbUpdateTime = System.currentTimeMillis()
            var lastUiUpdateTime = 0L
            var lastSpeedTime = System.currentTimeMillis()
            var bytesSinceLastSpeed = 0L
            var currentSpeed = 0L
            var abortedOrCancelled = false

            try {
                while (true) {
                    val currentJob = activeJobs[episodeId]
                    if (currentJob == null || !currentJob.isActive) {
                        abortedOrCancelled = true
                        break
                    }
                    val read = inputStream.read(buffer)
                    if (read == -1) break
                    outputStream.write(buffer, 0, read)
                    currentDownloaded += read
                    bytesSinceLastSpeed += read

                    val now = System.currentTimeMillis()
                    if (now - lastSpeedTime >= 1000L) {
                        currentSpeed = bytesSinceLastSpeed * 1000L / (now - lastSpeedTime)
                        bytesSinceLastSpeed = 0L
                        lastSpeedTime = now
                    }
                    if (now - lastUiUpdateTime >= 250L) {
                        updateLiveProgress(episodeId, currentDownloaded, totalBytes, currentSpeed)
                        lastUiUpdateTime = now
                    }
                    if (now - lastDbUpdateTime >= 3000L) {
                        downloadDao.updateProgress(episodeId, "DOWNLOADING", currentDownloaded, totalBytes)
                        lastDbUpdateTime = now
                    }
                }
                outputStream.flush()
                updateLiveProgress(episodeId, currentDownloaded, totalBytes, currentSpeed)
            } catch (e: Exception) {
                try { outputStream.close() } catch (_: Exception) {}
                try { inputStream.close() } catch (_: Exception) {}
                pendingPublicRecords.remove(episodeId)
                publicVideoWriter.cleanupPendingVideo(pendingRecord)
                throw e
            }

            try { outputStream.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}

            if (abortedOrCancelled) {
                pendingPublicRecords.remove(episodeId)
                publicVideoWriter.cleanupPendingVideo(pendingRecord)
                return@withContext
            }

            if (totalBytes > 0L && currentDownloaded < totalBytes) {
                pendingPublicRecords.remove(episodeId)
                publicVideoWriter.cleanupPendingVideo(pendingRecord)
                throw IOException("Incomplete download ($currentDownloaded / $totalBytes bytes)")
            }

            downloadDao.updateProgress(episodeId, "VERIFYING", currentDownloaded, totalBytes.coerceAtLeast(currentDownloaded))

            val committed = publicVideoWriter.commitPendingVideo(pendingRecord, currentDownloaded)
            pendingPublicRecords.remove(episodeId)
            committed.onSuccess { record ->
                if (completedDownloadIds.add(episodeId)) {
                    downloadDao.upsertDownload(
                        entry.copy(
                            downloadStatus = "COMPLETED",
                            downloadedBytes = record.byteSize,
                            totalBytes = record.byteSize,
                            localFilePath = record.filePathOrNull,
                            storageDestination = DownloadDestination.PUBLIC_MEDIA_STORAGE.name,
                            publicMediaUri = record.uriString,
                            publicRelativePath = record.relativePath,
                            errorMessage = null
                        )
                    )
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        runCatching {
                            android.widget.Toast.makeText(
                                context,
                                DownloadUiStatus.PUBLIC_MOVIES_SUCCESS_MESSAGE,
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }.onFailure { err ->
                publicVideoWriter.cleanupPendingVideo(pendingRecord)
                downloadDao.upsertDownload(
                    entry.copy(
                        downloadStatus = "FAILED",
                        errorMessage = err.message ?: "Failed to save video to Movies/ProphecyVerse/"
                    )
                )
            }
        }
    }

    internal suspend fun awaitJobForTesting(episodeId: String) {
        activeJobs[episodeId]?.join()
    }

    /** Test-only: cancels the live job WITHOUT going through pauseDownload (no status write). */
    internal fun cancelJobForTesting(episodeId: String) {
        activeJobs[episodeId]?.cancel()
    }

    /**
     * Reconciles rows left in in-flight states by process death (app kill/restart).
     * - VERIFYING + valid final file  -> COMPLETED (crash happened after finalize, before UI saw it)
     * - VERIFYING without a valid final file -> PAUSED (resumable; the .tmp is re-verified
     *   against the server total via the HTTP 416 path on resume — never auto-restarted here)
     * - DOWNLOADING/QUEUED/RESUMING with no live job -> PAUSED (resumable, .tmp preserved)
     * Completed rows and their files are never touched.
     */
    private fun reconcileInterruptedDownloads() {
        scope.launch {
            runCatching {
                val interruptedStatuses = listOf(
                    "PREPARING",
                    "RECONNECTING",
                    "REFRESHING_SOURCE",
                    "FINALIZING",
                    "VERIFYING",
                    "DOWNLOADING",
                    "QUEUED",
                    "RESUMING",
                    "PENDING_RESOLUTION",
                    "SAVING_TO_STORAGE"
                )
                val stuck = downloadDao.getDownloadsByStatus(interruptedStatuses)
                for (entry in stuck) {
                    if (activeDownloadIds.contains(entry.id)) continue
                    if (entry.downloadStatus == "VERIFYING" && isCompletedDownloadValid(entry)) {
                        completedDownloadIds.add(entry.id)
                        downloadDao.upsertDownload(
                            entry.copy(
                                downloadStatus = "COMPLETED",
                                downloadedBytes = entry.totalBytes.coerceAtLeast(entry.downloadedBytes),
                                errorMessage = null
                            )
                        )
                        Log.i(TAG, "Reconciled VERIFYING download to COMPLETED after restart: ${entry.id}")
                    } else {
                        downloadDao.updateStatusIfIn(
                            entry.id,
                            "PAUSED",
                            interruptedStatuses
                        )
                    }
                }
            }.onFailure {
                Log.w(TAG, "Download restart reconciliation failed: ${it.message}")
            }
        }
    }

    fun getAppPrivateMediaDir(): File {
        val dir = context.getExternalFilesDir(null)?.resolve("app_downloads")
            ?: context.filesDir.resolve("app_downloads")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun refreshStorageStats() {
        scope.launch {
            val mediaDir = getAppPrivateMediaDir()
            val usedBytes = mediaDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
            val stat = StatFs(mediaDir.path)
            val freeBytes = stat.availableBytes
            val totalDeviceBytes = stat.totalBytes
            _storageStats.value = StorageStats(
                usedBytes = usedBytes,
                freeBytes = freeBytes,
                totalDeviceBytes = totalDeviceBytes
            )
        }
    }

    private fun updateLiveProgress(episodeId: String, downloaded: Long, total: Long, speed: Long) {
        val map = _liveProgressMap.value.toMutableMap()
        val etaSeconds = if (total > 0L && speed > 0L) ((total - downloaded).coerceAtLeast(0L) / speed) else null
        map[episodeId] = LiveProgress(
            episodeId = episodeId,
            downloadedBytes = downloaded,
            totalBytes = total,
            speedBytesPerSec = speed,
            etaSeconds = etaSeconds
        )
        _liveProgressMap.value = map
    }

    private fun removeLiveProgress(episodeId: String) {
        val map = _liveProgressMap.value.toMutableMap()
        map.remove(episodeId)
        _liveProgressMap.value = map
    }

    private fun isTransientResolutionFailure(error: Throwable?): Boolean =
        generateSequence(error) { it.cause }.any { cause ->
            cause is java.io.IOException || cause is java.net.SocketTimeoutException ||
                Regex("HTTP (408|429|5\\d\\d)").containsMatchIn(cause.message.orEmpty()) ||
                cause.message.orEmpty().contains("temporarily", ignoreCase = true)
        }

    companion object {
        private const val TAG = "DownloadManager"
        private const val MAX_INTERRUPTED_RETRIES = 2
        private const val RETRY_DELAY_MS = 1_000L
        // Bounded source refreshes per download start (expired signed URL -> fresh URL -> resume).
        private const val MAX_SOURCE_REFRESHES = 2
        // 256 KiB read/write buffer: large enough to coalesce syscalls on modern UFS/eMMC,
        // small enough to stay cache-friendly. Video is streamed, never loaded into RAM.
        private const val BUFFER_SIZE_BYTES = 256 * 1024
        // Max simultaneous video downloads; the shared OkHttp pool holds 8 connections.
        private const val MAX_CONCURRENT_VIDEO_DOWNLOADS = 3

        @Volatile
        private var INSTANCE: DownloadManager? = null

        fun getInstance(context: Context): DownloadManager {
            return INSTANCE ?: synchronized(this) {
                val instance = DownloadManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }

        internal fun createForTesting(
            context: Context,
            database: AppDatabase,
            okHttpClient: OkHttpClient,
            publicVideoWriter: PublicVideoStorageWriter,
            entitlementVerifier: suspend (String, String?) -> DownloadDestination,
            eligibilityChecker: () -> com.example.data.firebase.DownloadEligibility = {
                com.example.data.firebase.DownloadEligibility.Eligible
            },
            sourceResolver: suspend (String, EpisodeEntry, String?, Boolean) -> Result<VerifiedEpisodePlayback>,
            minRequiredFreeBytes: Long = 1024L
        ): DownloadManager = DownloadManager(
            context = context,
            database = database,
            okHttpClient = okHttpClient,
            publicVideoWriter = publicVideoWriter,
            entitlementVerifier = entitlementVerifier,
            eligibilityChecker = eligibilityChecker,
            sourceResolver = sourceResolver,
            minRequiredFreeBytes = minRequiredFreeBytes
        )
    }
}
