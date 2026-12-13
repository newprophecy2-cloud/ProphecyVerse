package com.example.data.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Downloads authorized non-DRM HLS (.m3u8) and DASH (.mpd) streams into a single playable file,
 * preserving HTTP headers, reporting segment-level progress, and supporting cancellation/pause.
 */
object StreamingSegmentDownloader {

    class UnsupportedDrmException(message: String) : IOException(message)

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
        val isDash = trimmed.startsWith("<") && (trimmed.contains("<MPD", ignoreCase = true) || manifestUrl.substringBefore('?').lowercase().endsWith(".mpd"))

        val segmentUrls: List<String>
        var aesKeyBytes: ByteArray? = null
        var aesIvBytes: ByteArray? = null

        if (isDash) {
            if (trimmed.contains("<ContentProtection", ignoreCase = true)) {
                throw UnsupportedDrmException("DRM-protected streams cannot be downloaded")
            }
            segmentUrls = parseDashSegments(manifestUrl, trimmed)
        } else {
            val (resolvedPlaylistUrl, playlistText) = resolveHlsMediaPlaylist(
                okHttpClient,
                manifestUrl,
                trimmed,
                headers,
                preferredQuality
            )
            val parsed = parseHlsPlaylist(resolvedPlaylistUrl, playlistText, okHttpClient, headers)
            segmentUrls = parsed.segments
            aesKeyBytes = parsed.aesKey
            aesIvBytes = parsed.aesIv
        }

        if (segmentUrls.isEmpty()) {
            throw IOException("No downloadable media segments found in stream")
        }

        val totalSegments = segmentUrls.size
        val metaFile = File("${tempFile.absolutePath}.segmeta")
        var startIndex = 0
        var downloadedBytes = 0L

        if (tempFile.exists() && metaFile.exists()) {
            val parts = runCatching { metaFile.readText().trim().split(":") }.getOrNull()
            if (parts != null && parts.size == 2) {
                val savedIdx = parts[0].toIntOrNull() ?: 0
                val savedBytes = parts[1].toLongOrNull() ?: 0L
                if (savedIdx in 1 until totalSegments && tempFile.length() == savedBytes) {
                    startIndex = savedIdx
                    downloadedBytes = savedBytes
                }
            }
        }

        if (startIndex == 0 && tempFile.exists()) {
            tempFile.delete()
        }
        tempFile.parentFile?.mkdirs()

        FileOutputStream(tempFile, startIndex > 0).use { out ->
            var lastSpeedAt = System.currentTimeMillis()
            var bytesSinceSpeed = 0L
            var currentSpeed = 0L

            for (idx in startIndex until totalSegments) {
                if (isCancelledOrPaused()) {
                    metaFile.writeText("$idx:$downloadedBytes")
                    return@withContext downloadedBytes
                }

                val segUrl = segmentUrls[idx]
                val segBytes = fetchBytes(okHttpClient, segUrl, headers)
                val finalBytes = if (aesKeyBytes != null) {
                    decryptAes128(segBytes, aesKeyBytes, aesIvBytes ?: indexToIv(idx))
                } else {
                    segBytes
                }
                out.write(finalBytes)
                downloadedBytes += finalBytes.size
                bytesSinceSpeed += finalBytes.size

                val now = System.currentTimeMillis()
                if (now - lastSpeedAt >= 1000L) {
                    currentSpeed = (bytesSinceSpeed * 1000L) / (now - lastSpeedAt).coerceAtLeast(1L)
                    bytesSinceSpeed = 0L
                    lastSpeedAt = now
                }
                val avgSegSize = (downloadedBytes / (idx + 1).coerceAtLeast(1)).coerceAtLeast(64L * 1024L)
                val estimatedTotal = (avgSegSize * totalSegments).coerceAtLeast(downloadedBytes)
                onProgress(downloadedBytes, estimatedTotal, currentSpeed)
            }
            out.flush()
        }

        metaFile.delete()
        if (!tempFile.exists() || tempFile.length() <= 0L) {
            throw IOException("Downloaded stream file is empty")
        }
        if (finalFile.exists()) finalFile.delete()
        if (!tempFile.renameTo(finalFile)) {
            tempFile.copyTo(finalFile, overwrite = true)
            tempFile.delete()
        }
        finalFile.length()
    }

    private data class ParsedHls(
        val segments: List<String>,
        val aesKey: ByteArray?,
        val aesIv: ByteArray?
    )

    private fun resolveHlsMediaPlaylist(
        client: OkHttpClient,
        baseUrl: String,
        body: String,
        headers: List<List<String>>,
        preferredQuality: String?
    ): Pair<String, String> {
        if (!body.contains("#EXT-X-STREAM-INF")) return baseUrl to body

        val lines = body.lines()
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
        val chosen = if (targetHeight != null) {
            variants.minByOrNull { (_, info, _) ->
                val h = Regex("RESOLUTION=\\d+x(\\d+)").find(info)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 720
                kotlin.math.abs(h - targetHeight)
            }?.third
        } else {
            variants.maxByOrNull { it.first }?.third
        } ?: return baseUrl to body

        val mediaText = fetchText(client, chosen, headers)
        return chosen to mediaText
    }

    private fun parseHlsPlaylist(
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

    private fun parseDashSegments(mpdUrl: String, xml: String): List<String> {
        val result = mutableListOf<String>()
        val repMatches = Regex("<Representation([^>]*)>", RegexOption.IGNORE_CASE).findAll(xml).toList()
        val videoRep = repMatches.firstOrNull { m ->
            val attrs = m.groupValues[1]
            attrs.contains("video", ignoreCase = true) || attrs.contains("hev", ignoreCase = true) || attrs.contains("avc", ignoreCase = true)
        } ?: repMatches.firstOrNull()
        val repId = videoRep?.let {
            Regex("\\bid=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(it.groupValues[1])?.groupValues?.getOrNull(1)?.trim()
        }.orEmpty()
        val baseUrl = Regex("<BaseURL>([^<]+)</BaseURL>", RegexOption.IGNORE_CASE)
            .find(xml)?.groupValues?.getOrNull(1)?.trim()
        if (!baseUrl.isNullOrBlank() && !xml.contains("<SegmentTemplate", ignoreCase = true)) {
            result += resolveUrl(mpdUrl, baseUrl)
            return result
        }

        val tplMatch = Regex("<SegmentTemplate([^>]*)>", RegexOption.IGNORE_CASE).find(xml)
        if (tplMatch != null) {
            val attrs = tplMatch.groupValues[1]
            val init = Regex("initialization=\"([^\"]+)\"").find(attrs)?.groupValues?.getOrNull(1)
            val media = Regex("media=\"([^\"]+)\"").find(attrs)?.groupValues?.getOrNull(1)
            val startNumber = Regex("startNumber=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
            val timescale = Regex("timescale=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            val segDuration = Regex("duration=\"(\\d+)\"").find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val effectiveBase = if (!baseUrl.isNullOrBlank()) resolveUrl(mpdUrl, baseUrl) else mpdUrl
            if (!init.isNullOrBlank()) {
                val initPath = init.replace("\$RepresentationID\$", repId)
                result += resolveUrl(effectiveBase, initPath)
            }
            if (!media.isNullOrBlank()) {
                val timelineMatches = Regex("<S[^>]*r=\"?(\\d+)\"?[^>]*/>").findAll(xml).toList()
                val sTagCount = Regex("<S\\b", RegexOption.IGNORE_CASE).findAll(xml).count()
                val totalCount = when {
                    timelineMatches.isNotEmpty() -> timelineMatches.sumOf { (it.groupValues[1].toIntOrNull() ?: 0) + 1 }
                    sTagCount > 0 -> sTagCount
                    segDuration != null && segDuration > 0.0 -> {
                        val mpdDurSec = parseIso8601DurationSeconds(
                            Regex("mediaPresentationDuration=\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1)
                        )
                        if (mpdDurSec != null && mpdDurSec > 0.0) {
                            kotlin.math.ceil(mpdDurSec / (segDuration / timescale)).toInt().coerceIn(1, 5000)
                        } else 1
                    }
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
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun fetchBytes(client: OkHttpClient, url: String, headers: List<List<String>>): ByteArray {
        val req = Request.Builder().url(url).apply {
            headers.forEach { if (it.size >= 2) header(it[0], it[1]) }
        }.get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.bytes() ?: ByteArray(0)
        }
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
