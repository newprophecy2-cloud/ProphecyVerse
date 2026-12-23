package com.example.data.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Downloads authorized non-DRM HLS (.m3u8) and DASH (.mpd) streams into a single playable MP4 file,
 * resolving both video and demuxed audio tracks, remuxing with MediaExtractor/MediaMuxer to preserve
 * original PTS timestamps and A/V sync, and supporting cancellation/pause/resume.
 */
object StreamingSegmentDownloader {

    private const val TAG = "SegmentDownloader"
    // Bounded parallel segment fetches (ordered writes). 4 keeps memory bounded
    // (one segment buffer each) while overlapping per-segment RTT/connection setup.
    private const val MAX_CONCURRENT_SEGMENT_FETCHES = 4

    class UnsupportedDrmException(message: String) : IOException(message)
    class NonRetryableStreamException(message: String) : IOException(message)

    /**
     * A segment/playlist request was rejected (401/403/404/410) — almost always an
     * expired signed URL. The caller refreshes the source and resumes; the
     * `.segmeta` markers preserve already-downloaded segments.
     */
    class SourceExpiredStreamException(message: String) : IOException(message)

    data class TrackInspection(
        val hasVideo: Boolean,
        val hasAudio: Boolean,
        val videoMime: String?,
        val audioMime: String?
    )

    private data class SegmentStream(
        val segments: List<String>,
        val aesKey: ByteArray? = null,
        val aesIv: ByteArray? = null
    )

    suspend fun downloadManifest(
        okHttpClient: OkHttpClient,
        manifestUrl: String,
        headers: List<List<String>>,
        preferredQuality: String?,
        tempFile: File,
        finalFile: File,
        isCancelledOrPaused: () -> Boolean,
        onProgress: suspend (downloadedBytes: Long, estimatedTotalBytes: Long, speedBps: Long) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        val initialBody = fetchText(okHttpClient, manifestUrl, headers)
        val trimmed = initialBody.trimStart()
        val isDash = trimmed.startsWith("<") && (
            trimmed.contains("<MPD", ignoreCase = true) ||
                manifestUrl.substringBefore('?').lowercase().endsWith(".mpd")
            )

        val videoStream: SegmentStream
        val audioStream: SegmentStream?

        if (isDash) {
            if (trimmed.contains("<ContentProtection", ignoreCase = true)) {
                throw UnsupportedDrmException("DRM-protected streams cannot be downloaded")
            }
            val dash = parseDashStreams(manifestUrl, trimmed)
            videoStream = SegmentStream(dash.first)
            audioStream = dash.second.takeIf { it.isNotEmpty() }?.let { SegmentStream(it) }
        } else {
            val resolved = resolveHlsStreams(
                okHttpClient,
                manifestUrl,
                trimmed,
                headers,
                preferredQuality
            )
            val vParsed = parseHlsPlaylist(resolved.videoPlaylistUrl, resolved.videoPlaylistBody, okHttpClient, headers)
            videoStream = SegmentStream(vParsed.segments, vParsed.aesKey, vParsed.aesIv)
            audioStream = if (!resolved.audioPlaylistUrl.isNullOrBlank() && !resolved.audioPlaylistBody.isNullOrBlank()) {
                val aParsed = parseHlsPlaylist(resolved.audioPlaylistUrl, resolved.audioPlaylistBody, okHttpClient, headers)
                aParsed.segments.takeIf { it.isNotEmpty() }?.let {
                    SegmentStream(it, aParsed.aesKey, aParsed.aesIv)
                }
            } else {
                null
            }
        }

        if (videoStream.segments.isEmpty()) {
            throw IOException("No downloadable media segments found in stream")
        }

        tempFile.parentFile?.mkdirs()
        val videoTmp = if (audioStream != null) File("${tempFile.absolutePath}.vid") else tempFile
        val audioTmp = if (audioStream != null) File("${tempFile.absolutePath}.aud") else null

        val totalSegments = videoStream.segments.size + (audioStream?.segments?.size ?: 0)
        var cumulativeBytes = 0L

        val videoDone = downloadSegmentStream(
            okHttpClient = okHttpClient,
            stream = videoStream,
            headers = headers,
            outFile = videoTmp,
            totalSegmentsOverall = totalSegments,
            baseSegmentsDone = 0,
            baseBytesDone = 0L,
            isCancelledOrPaused = isCancelledOrPaused,
            onProgress = { dl, est, spd ->
                cumulativeBytes = dl
                onProgress(dl, est, spd)
            }
        )
        if (isCancelledOrPaused()) {
            return@withContext cumulativeBytes
        }

        if (audioStream != null && audioTmp != null) {
            downloadSegmentStream(
                okHttpClient = okHttpClient,
                stream = audioStream,
                headers = headers,
                outFile = audioTmp,
                totalSegmentsOverall = totalSegments,
                baseSegmentsDone = videoStream.segments.size,
                baseBytesDone = videoDone,
                isCancelledOrPaused = isCancelledOrPaused,
                onProgress = { dl, est, spd ->
                    onProgress(dl, est, spd)
                }
            )
            if (isCancelledOrPaused()) {
                return@withContext videoDone + audioTmp.length()
            }

            // Mux separate video + audio into tempFile preserving original PTS timestamps
            val muxedOk = muxStreamsToMp4(videoTmp, audioTmp, tempFile)
            if (!muxedOk) {
                throw NonRetryableStreamException("Failed to mux downloaded audio and video tracks into MP4")
            }
        } else {
            // Normalize single muxed stream (e.g. .ts or fragmented .mp4) into clean MP4 when supported
            val remuxedTmp = File("${tempFile.absolutePath}.mux")
            if (muxStreamsToMp4(tempFile, null, remuxedTmp) && remuxedTmp.length() > 0L) {
                tempFile.delete()
                if (!remuxedTmp.renameTo(tempFile)) {
                    remuxedTmp.copyTo(tempFile, overwrite = true)
                    remuxedTmp.delete()
                }
            } else {
                remuxedTmp.delete()
            }
        }

        if (!tempFile.exists() || tempFile.length() <= 0L) {
            throw NonRetryableStreamException("Downloaded stream file is empty")
        }

        val tracks = inspectTracks(tempFile)
        if (audioStream != null && !tracks.hasAudio) {
            throw NonRetryableStreamException("Downloaded file is missing expected audio track")
        }

        if (finalFile.exists()) finalFile.delete()
        if (!tempFile.renameTo(finalFile)) {
            tempFile.copyTo(finalFile, overwrite = true)
            tempFile.delete()
        }
        // Clean up segment temp files and DONE markers only AFTER finalFile is verified & moved
        if (audioStream != null && audioTmp != null) {
            videoTmp.delete()
            File("${videoTmp.absolutePath}.segmeta").delete()
            audioTmp.delete()
            File("${audioTmp.absolutePath}.segmeta").delete()
        } else {
            File("${tempFile.absolutePath}.segmeta").delete()
        }
        finalFile.length()
    }

    private suspend fun downloadSegmentStream(
        okHttpClient: OkHttpClient,
        stream: SegmentStream,
        headers: List<List<String>>,
        outFile: File,
        totalSegmentsOverall: Int,
        baseSegmentsDone: Int,
        baseBytesDone: Long,
        isCancelledOrPaused: () -> Boolean,
        onProgress: suspend (downloadedBytes: Long, estimatedTotalBytes: Long, speedBps: Long) -> Unit
    ): Long {
        val totalSegments = stream.segments.size
        val metaFile = File("${outFile.absolutePath}.segmeta")
        var startIndex = 0
        var streamBytes = 0L

        if (outFile.exists() && metaFile.exists()) {
            val rawMeta = runCatching { metaFile.readText().trim() }.getOrNull().orEmpty()
            if (rawMeta.startsWith("DONE:")) {
                val savedBytes = rawMeta.removePrefix("DONE:").toLongOrNull() ?: 0L
                if (savedBytes > 0L && outFile.length() == savedBytes) {
                    return savedBytes
                }
            }
            val parts = rawMeta.split(":")
            if (parts.size == 2) {
                val savedIdx = parts[0].toIntOrNull() ?: 0
                val savedBytes = parts[1].toLongOrNull() ?: 0L
                if (savedIdx in 1 until totalSegments && outFile.length() == savedBytes) {
                    startIndex = savedIdx
                    streamBytes = savedBytes
                }
            }
        }

        if (startIndex == 0 && outFile.exists()) {
            outFile.delete()
        }
        outFile.parentFile?.mkdirs()

        // Segments are fetched with a sliding window of bounded concurrency (4 in flight)
        // and WRITTEN strictly in playlist order, so the output file is byte-identical
        // while avoiding head-of-line stalls across fixed batches.
        val fetchSemaphore = Semaphore(MAX_CONCURRENT_SEGMENT_FETCHES)
        BufferedOutputStream(FileOutputStream(outFile, startIndex > 0), 256 * 1024).use { out ->
            var lastSpeedAt = System.currentTimeMillis()
            var bytesSinceSpeed = 0L
            var currentSpeed = 0L
            var nextFetchIdx = startIndex
            var writtenIdx = startIndex

            coroutineScope {
                val window = ArrayDeque<Deferred<ByteArray>>(MAX_CONCURRENT_SEGMENT_FETCHES)
                fun enqueueNext() {
                    if (nextFetchIdx >= totalSegments) return
                    val segIdx = nextFetchIdx++
                    window.addLast(
                        async(Dispatchers.IO) {
                            fetchSemaphore.withPermit {
                                val segBytes = fetchBytes(okHttpClient, stream.segments[segIdx], headers)
                                if (stream.aesKey != null) {
                                    decryptAes128(segBytes, stream.aesKey, stream.aesIv ?: indexToIv(segIdx))
                                } else {
                                    segBytes
                                }
                            }
                        }
                    )
                }

                repeat(minOf(MAX_CONCURRENT_SEGMENT_FETCHES, totalSegments - startIndex)) {
                    enqueueNext()
                }

                while (window.isNotEmpty()) {
                    if (isCancelledOrPaused()) {
                        window.forEach { it.cancel() }
                        out.flush()
                        metaFile.writeText("$writtenIdx:$streamBytes")
                        return@coroutineScope
                    }

                    val finalBytes = window.removeFirst().await()
                    if (isCancelledOrPaused()) {
                        window.forEach { it.cancel() }
                        out.flush()
                        metaFile.writeText("$writtenIdx:$streamBytes")
                        return@coroutineScope
                    }

                    // Keep the pipeline full before writing to disk.
                    enqueueNext()

                    out.write(finalBytes)
                    streamBytes += finalBytes.size
                    bytesSinceSpeed += finalBytes.size

                    val now = System.currentTimeMillis()
                    if (now - lastSpeedAt >= 1000L) {
                        currentSpeed = (bytesSinceSpeed * 1000L) / (now - lastSpeedAt).coerceAtLeast(1L)
                        bytesSinceSpeed = 0L
                        lastSpeedAt = now
                    }
                    val doneSegs = (baseSegmentsDone + writtenIdx + 1).coerceAtLeast(1)
                    val remainingSegs = (totalSegmentsOverall - doneSegs).coerceAtLeast(0)
                    val totalBytesSoFar = baseBytesDone + streamBytes
                    val avgSegSize = (totalBytesSoFar / doneSegs).coerceAtLeast(64L * 1024L)
                    // Keep estimatedTotal strictly > totalBytesSoFar while segments remain so progress never hits 100% early
                    val estimatedTotal = maxOf(
                        avgSegSize * totalSegmentsOverall,
                        totalBytesSoFar + remainingSegs.toLong() * 16_384L
                    )
                    onProgress(totalBytesSoFar, estimatedTotal, currentSpeed)
                    writtenIdx++
                }
            }
            if (isCancelledOrPaused()) {
                return baseBytesDone + streamBytes
            }
            out.flush()
        }
        metaFile.writeText("DONE:$streamBytes")
        return streamBytes
    }

    /**
     * Remuxes video + optional demuxed audio into an MP4 container using MediaExtractor + MediaMuxer,
     * preserving original sample presentationTimeUs and codec initialization data (no artificial delay).
     */
    fun muxStreamsToMp4(videoSource: File, audioSource: File?, outputMp4: File): Boolean {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            videoExtractor = MediaExtractor().apply { setDataSource(videoSource.absolutePath) }
            val vTrackIdx = findTrackIndex(videoExtractor, "video/")
            val embeddedAudioIdx = if (audioSource == null) findTrackIndex(videoExtractor, "audio/") else -1
            if (vTrackIdx < 0 && embeddedAudioIdx < 0) return false

            var aTrackIdx = -1
            if (audioSource != null && audioSource.exists() && audioSource.length() > 0L) {
                audioExtractor = MediaExtractor().apply { setDataSource(audioSource.absolutePath) }
                aTrackIdx = findTrackIndex(audioExtractor, "audio/")
                if (aTrackIdx < 0) return false
            }

            if (outputMp4.exists()) outputMp4.delete()
            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var muxVideoTrack = -1
            var muxAudioTrack = -1

            if (vTrackIdx >= 0) {
                videoExtractor.selectTrack(vTrackIdx)
                muxVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(vTrackIdx))
            }
            if (embeddedAudioIdx >= 0) {
                videoExtractor.selectTrack(embeddedAudioIdx)
                muxAudioTrack = muxer.addTrack(videoExtractor.getTrackFormat(embeddedAudioIdx))
            } else if (audioExtractor != null && aTrackIdx >= 0) {
                audioExtractor.selectTrack(aTrackIdx)
                muxAudioTrack = muxer.addTrack(audioExtractor.getTrackFormat(aTrackIdx))
            }

            if (muxVideoTrack < 0 && muxAudioTrack < 0) return false

            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            // Write interleaved samples from videoExtractor (preserving original PTS)
            if (vTrackIdx >= 0 || embeddedAudioIdx >= 0) {
                while (true) {
                    val sampleTrack = videoExtractor.sampleTrackIndex
                    if (sampleTrack < 0) break
                    val size = videoExtractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = videoExtractor.sampleTime.coerceAtLeast(0L)
                    info.flags = videoExtractor.sampleFlags
                    val targetTrack = when (sampleTrack) {
                        vTrackIdx -> muxVideoTrack
                        embeddedAudioIdx -> muxAudioTrack
                        else -> -1
                    }
                    if (targetTrack >= 0) {
                        muxer.writeSampleData(targetTrack, buffer, info)
                    }
                    videoExtractor.advance()
                }
            }

            // Write audio samples from demuxed audioExtractor (preserving original PTS)
            if (audioExtractor != null && muxAudioTrack >= 0) {
                while (true) {
                    val size = audioExtractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(muxAudioTrack, buffer, info)
                    audioExtractor.advance()
                }
            }

            muxer.stop()
            true
        } catch (e: Exception) {
            Log.w(TAG, "MediaMuxer remux failed: ${e.message}")
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
        }
    }

    fun inspectTracks(file: File): TrackInspection {
        if (!file.exists() || file.length() <= 0L) {
            return TrackInspection(hasVideo = false, hasAudio = false, videoMime = null, audioMime = null)
        }
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var vMime: String? = null
            var aMime: String? = null
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && vMime == null) vMime = mime
                if (mime.startsWith("audio/") && aMime == null) aMime = mime
            }
            TrackInspection(
                hasVideo = vMime != null,
                hasAudio = aMime != null,
                videoMime = vMime,
                audioMime = aMime
            )
        } catch (_: Exception) {
            TrackInspection(hasVideo = false, hasAudio = false, videoMime = null, audioMime = null)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private data class ResolvedHlsStreams(
        val videoPlaylistUrl: String,
        val videoPlaylistBody: String,
        val audioPlaylistUrl: String?,
        val audioPlaylistBody: String?
    )

    private data class ParsedHls(
        val segments: List<String>,
        val aesKey: ByteArray?,
        val aesIv: ByteArray?
    )

    private fun resolveHlsStreams(
        client: OkHttpClient,
        baseUrl: String,
        body: String,
        headers: List<List<String>>,
        preferredQuality: String?
    ): ResolvedHlsStreams {
        if (!body.contains("#EXT-X-STREAM-INF")) {
            return ResolvedHlsStreams(baseUrl, body, null, null)
        }

        val lines = body.lines()
        val audioRenditions = mutableListOf<Triple<String, Boolean, String>>() // groupId, isDefault, uri
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO", ignoreCase = true)) {
                val groupId = Regex("GROUP-ID=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1).orEmpty()
                val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1).orEmpty()
                val isDefault = line.contains("DEFAULT=YES", ignoreCase = true)
                if (uri.isNotBlank()) {
                    audioRenditions += Triple(groupId, isDefault, resolveUrl(baseUrl, uri))
                }
            }
        }

        val variants = mutableListOf<Triple<Int, String, String>>()
        val targetHeight = preferredQuality?.let { Regex("(\\d{3,4})").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val resH = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val nextUri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                if (!nextUri.isNullOrBlank()) {
                    val abs = resolveUrl(baseUrl, nextUri)
                    variants += Triple(resH * 100_000 + bw, line, abs)
                }
            }
        }
        val chosenVariant = if (targetHeight != null) {
            variants.minByOrNull { (_, info, _) ->
                val h = Regex("RESOLUTION=\\d+x(\\d+)").find(info)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 720
                kotlin.math.abs(h - targetHeight)
            }
        } else {
            variants.maxByOrNull { it.first }
        } ?: return ResolvedHlsStreams(baseUrl, body, null, null)

        val chosenVideoUrl = chosenVariant.third
        val videoText = fetchText(client, chosenVideoUrl, headers)

        val audioGroup = Regex("AUDIO=\"([^\"]+)\"").find(chosenVariant.second)?.groupValues?.getOrNull(1)
        val chosenAudioUrl = when {
            !audioGroup.isNullOrBlank() ->
                audioRenditions.firstOrNull { it.first == audioGroup && it.second }?.third
                    ?: audioRenditions.firstOrNull { it.first == audioGroup }?.third
            else -> audioRenditions.firstOrNull { it.second }?.third ?: audioRenditions.firstOrNull()?.third
        }
        val audioText = chosenAudioUrl?.let { runCatching { fetchText(client, it, headers) }.getOrNull() }

        return ResolvedHlsStreams(chosenVideoUrl, videoText, chosenAudioUrl, audioText)
    }

    private suspend fun parseHlsPlaylist(
        playlistUrl: String,
        text: String,
        client: OkHttpClient,
        headers: List<List<String>>
    ): ParsedHls {
        val segments = mutableListOf<String>()
        var aesKey: ByteArray? = null
        var aesIv: ByteArray? = null

        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-KEY:")) {
                val method = Regex("METHOD=([^,\\s]+)").find(line)?.groupValues?.getOrNull(1).orEmpty()
                if (method.equals("SAMPLE-AES", ignoreCase = true) ||
                    method.equals("SAMPLE-AES-CTR", ignoreCase = true) ||
                    line.contains("urn:uuid:", ignoreCase = true)
                ) {
                    throw UnsupportedDrmException("DRM-protected HLS stream cannot be downloaded")
                }
                if (method.equals("AES-128", ignoreCase = true)) {
                    val keyUri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                    if (!keyUri.isNullOrBlank()) {
                        aesKey = fetchBytes(client, resolveUrl(playlistUrl, keyUri), headers)
                    }
                    val ivHex = Regex("IV=0[xX]([0-9a-fA-F]+)").find(line)?.groupValues?.getOrNull(1)
                    if (!ivHex.isNullOrBlank()) {
                        aesIv = hexToBytes(ivHex.padStart(32, '0').takeLast(32))
                    }
                }
            } else if (line.startsWith("#EXT-X-MAP:")) {
                val mapUri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                if (!mapUri.isNullOrBlank()) {
                    segments += resolveUrl(playlistUrl, mapUri)
                }
            } else if (!line.startsWith("#")) {
                segments += resolveUrl(playlistUrl, line)
            }
        }
        return ParsedHls(segments, aesKey, aesIv)
    }

    /**
     * Parses DASH MPD into (videoSegments, audioSegments) so both AdaptationSets are downloaded and muxed.
     */
    fun parseDashStreams(mpdUrl: String, xml: String): Pair<List<String>, List<String>> {
        val mpdDurSec = parseIso8601DurationSeconds(
            Regex("mediaPresentationDuration=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1)
        )
        val topBaseUrl = Regex("<BaseURL>([^<]+)</BaseURL>", RegexOption.IGNORE_CASE)
            .find(xml)?.groupValues?.getOrNull(1)?.trim()

        val adaptationBlocks = Regex("<AdaptationSet([^>]*)>([\\s\\S]*?)</AdaptationSet>", RegexOption.IGNORE_CASE)
            .findAll(xml)
            .toList()

        if (adaptationBlocks.isEmpty()) {
            // Fallback for MPDs without explicit AdaptationSet wrappers
            return parseDashBlockSegments(mpdUrl, xml, "", topBaseUrl, mpdDurSec) to emptyList()
        }

        var videoSegs: List<String> = emptyList()
        var audioSegs: List<String> = emptyList()

        for (block in adaptationBlocks) {
            val asAttrs = block.groupValues[1]
            val asBody = block.groupValues[2]
            val combined = "$asAttrs $asBody"
            val isAudio = asAttrs.contains("mimeType=\"audio", ignoreCase = true) ||
                asAttrs.contains("contentType=\"audio", ignoreCase = true) ||
                asBody.contains("mimeType=\"audio", ignoreCase = true) ||
                Regex("codecs=\"[^\"]*(mp4a|ac-3|ec-3|opus|vorbis)", RegexOption.IGNORE_CASE).containsMatchIn(combined)
            val isVideo = asAttrs.contains("mimeType=\"video", ignoreCase = true) ||
                asAttrs.contains("contentType=\"video", ignoreCase = true) ||
                asBody.contains("mimeType=\"video", ignoreCase = true) ||
                Regex("codecs=\"[^\"]*(avc|hev|hvc|vp9|av01)", RegexOption.IGNORE_CASE).containsMatchIn(combined)

            if (isAudio && audioSegs.isEmpty()) {
                audioSegs = parseDashBlockSegments(mpdUrl, asBody, asAttrs, topBaseUrl, mpdDurSec)
            } else if ((isVideo || !isAudio) && videoSegs.isEmpty()) {
                videoSegs = parseDashBlockSegments(mpdUrl, asBody, asAttrs, topBaseUrl, mpdDurSec)
            }
        }

        return videoSegs to audioSegs
    }

    private fun parseDashBlockSegments(
        mpdUrl: String,
        blockXml: String,
        parentAttrs: String,
        topBaseUrl: String?,
        mpdDurSec: Double?
    ): List<String> {
        val result = mutableListOf<String>()
        val repMatches = Regex("<Representation([^>]*)>", RegexOption.IGNORE_CASE).findAll(blockXml).toList()
        val chosenRep = repMatches.firstOrNull()
        val repAttrs = chosenRep?.groupValues?.getOrNull(1).orEmpty()
        val repId = Regex("\\bid=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .find(repAttrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val localBase = Regex("<BaseURL>([^<]+)</BaseURL>", RegexOption.IGNORE_CASE)
            .find(blockXml)?.groupValues?.getOrNull(1)?.trim() ?: topBaseUrl
        val effectiveBase = if (!localBase.isNullOrBlank()) resolveUrl(mpdUrl, localBase) else mpdUrl

        if (!localBase.isNullOrBlank() && !blockXml.contains("<SegmentTemplate", ignoreCase = true)) {
            result += effectiveBase
            return result
        }

        val tplMatch = Regex("<SegmentTemplate([^>]*)>", RegexOption.IGNORE_CASE).find(blockXml)
        if (tplMatch != null) {
            val attrs = "${parentAttrs} ${tplMatch.groupValues[1]}"
            val init = Regex("initialization=\"([^\"]+)\"").find(attrs)?.groupValues?.getOrNull(1)
            val media = Regex("media=\"([^\"]+)\"").find(attrs)?.groupValues?.getOrNull(1)
            val startNumber = Regex("startNumber=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
            val timescale = Regex("timescale=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            val segDuration = Regex("duration=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

            if (!init.isNullOrBlank()) {
                val initPath = init.replace("\$RepresentationID\$", repId)
                result += resolveUrl(effectiveBase, initPath)
            }
            if (!media.isNullOrBlank()) {
                val timelineMatches = Regex("<S[^>]*r=\"?(\\d+)\"?[^>]*/>").findAll(blockXml).toList()
                val sTagCount = Regex("<S\\b", RegexOption.IGNORE_CASE).findAll(blockXml).count()
                val totalCount = when {
                    timelineMatches.isNotEmpty() -> timelineMatches.sumOf { (it.groupValues[1].toIntOrNull() ?: 0) + 1 }
                    sTagCount > 0 -> sTagCount
                    segDuration != null && segDuration > 0.0 && mpdDurSec != null && mpdDurSec > 0.0 ->
                        kotlin.math.ceil(mpdDurSec / (segDuration / timescale)).toInt().coerceIn(1, 5000)
                    else -> 1
                }
                val numFmtRegex = Regex("\\\$Number(?:%0(\\d+)d)?\\\$")
                for (n in startNumber until (startNumber + totalCount)) {
                    var segPath = media.replace("\$RepresentationID\$", repId)
                    segPath = numFmtRegex.replace(segPath) { mr ->
                        val width = mr.groupValues.getOrNull(1)?.toIntOrNull()
                        if (width != null && width > 0) n.toString().padStart(width, '0') else n.toString()
                    }
                    result += resolveUrl(effectiveBase, segPath)
                }
            }
        }
        return result
    }

    private fun parseIso8601DurationSeconds(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val m = Regex("^PT(?:(\\d+(?:\\.\\d+)?)H)?(?:(\\d+(?:\\.\\d+)?)M)?(?:(\\d+(?:\\.\\d+)?)S)?$", RegexOption.IGNORE_CASE)
            .find(raw.trim()) ?: return null
        val h = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val s = m.groupValues[3].toDoubleOrNull() ?: 0.0
        return h * 3600.0 + min * 60.0 + s
    }

    private fun fetchText(client: OkHttpClient, url: String, headers: List<List<String>>): String {
        val req = Request.Builder().url(url).apply {
            headers.forEach { if (it.size >= 2) header(it[0], it[1]) }
        }.get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                if (resp.code in setOf(400, 401, 403, 404, 410)) {
                    throw SourceExpiredStreamException("HTTP ${resp.code}")
                }
                throw IOException("HTTP ${resp.code}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private suspend fun fetchBytes(client: OkHttpClient, url: String, headers: List<List<String>>): ByteArray {
        var lastError: IOException? = null
        for (attempt in 1..3) {
            try {
                val req = Request.Builder().url(url).apply {
                    headers.forEach { if (it.size >= 2) header(it[0], it[1]) }
                }.get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code in setOf(400, 401, 403, 404, 410)) {
                            // Expired signed segment URL: let the caller refresh the
                            // source and resume from .segmeta instead of failing the
                            // whole download.
                            throw SourceExpiredStreamException("HTTP ${resp.code}")
                        }
                        throw IOException("HTTP ${resp.code}")
                    }
                    return resp.body?.bytes() ?: ByteArray(0)
                }
            } catch (nonRetryable: NonRetryableStreamException) {
                throw nonRetryable
            } catch (expired: SourceExpiredStreamException) {
                throw expired
            } catch (e: IOException) {
                lastError = e
                if (attempt < 3) {
                    kotlinx.coroutines.delay(400L * attempt)
                }
            }
        }
        throw lastError ?: IOException("Failed to fetch segment")
    }

    private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private fun indexToIv(index: Int): ByteArray {
        val iv = ByteArray(16)
        iv[12] = ((index shr 24) and 0xFF).toByte()
        iv[13] = ((index shr 16) and 0xFF).toByte()
        iv[14] = ((index shr 8) and 0xFF).toByte()
        iv[15] = (index and 0xFF).toByte()
        return iv
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun resolveUrl(base: String, ref: String): String {
        if (ref.startsWith("http://") || ref.startsWith("https://")) return ref
        return runCatching { URI(base).resolve(ref).toString() }.getOrDefault(ref)
    }
}
