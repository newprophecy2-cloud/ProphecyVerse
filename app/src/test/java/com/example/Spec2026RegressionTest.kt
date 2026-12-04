package com.example

import com.example.data.cloudflare.UserFacingErrorMapper
import com.example.data.comments.CommentsRepository
import com.example.data.download.StreamingSegmentDownloader
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class Spec2026RegressionTest {

    @Test
    fun userFacingErrorMapperNeverExposesWorkerUrl() {
        val leaked = IllegalStateException(
            "Unable to resolve host \"prophecy-verse-cloud-api.newprophecy4.workers.dev\": No address"
        )
        val mapped = UserFacingErrorMapper.mapException(leaked)
        assertFalse(mapped.contains("workers.dev"))
        assertFalse(mapped.contains("http"))
        assertEquals(UserFacingErrorMapper.NO_INTERNET, mapped)

        assertEquals(
            UserFacingErrorMapper.NO_INTERNET,
            UserFacingErrorMapper.mapException(UnknownHostException("prophecy-verse-cloud-api.newprophecy4.workers.dev"))
        )
        assertEquals(
            UserFacingErrorMapper.TIMEOUT,
            UserFacingErrorMapper.mapException(SocketTimeoutException("timeout"))
        )
        assertEquals(
            UserFacingErrorMapper.SERVICE_UNAVAILABLE,
            UserFacingErrorMapper.mapHttpError(503, "upstream https://prophecy-verse-cloud-api.newprophecy4.workers.dev failed")
        )
    }

    @Test
    fun streamingSegmentDownloaderDownloadsHlsSegmentsAndRejectsDrm() = runBlocking {
        val seg1 = "SEG1_BYTES_".toByteArray()
        val seg2 = "SEG2_BYTES".toByteArray()
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:4.0,
            /seg1.ts
            #EXTINF:4.0,
            /seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent().toByteArray()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/stream/index.m3u8") { ex ->
            ex.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
            ex.sendResponseHeaders(200, playlist.size.toLong())
            ex.responseBody.use { it.write(playlist) }
        }
        server.createContext("/seg1.ts") { ex ->
            ex.sendResponseHeaders(200, seg1.size.toLong())
            ex.responseBody.use { it.write(seg1) }
        }
        server.createContext("/seg2.ts") { ex ->
            ex.sendResponseHeaders(200, seg2.size.toLong())
            ex.responseBody.use { it.write(seg2) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val tmpDir = kotlin.io.path.createTempDirectory("pv_hls_test").toFile()
            val tempFile = File(tmpDir, "ep.part")
            val finalFile = File(tmpDir, "ep.mp4")

            val size = StreamingSegmentDownloader.downloadManifest(
                okHttpClient = OkHttpClient(),
                manifestUrl = "$baseUrl/stream/index.m3u8",
                headers = listOf(listOf("Referer", "https://example.com")),
                preferredQuality = "720p",
                tempFile = tempFile,
                finalFile = finalFile,
                isCancelledOrPaused = { false },
                onProgress = { _, _, _ -> }
            )

            assertTrue(finalFile.exists())
            assertEquals((seg1.size + seg2.size).toLong(), size)
            assertEquals("SEG1_BYTES_SEG2_BYTES", finalFile.readText())
            tmpDir.deleteRecursively()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun streamingSegmentDownloaderRejectsDrmStreams() = runBlocking {
        val drmPlaylist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://fairplay"
            #EXTINF:4.0,
            /seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent().toByteArray()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/drm.m3u8") { ex ->
            ex.sendResponseHeaders(200, drmPlaylist.size.toLong())
            ex.responseBody.use { it.write(drmPlaylist) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val tmpDir = kotlin.io.path.createTempDirectory("pv_drm_test").toFile()
            var threwDrm = false
            try {
                StreamingSegmentDownloader.downloadManifest(
                    okHttpClient = OkHttpClient(),
                    manifestUrl = "$baseUrl/drm.m3u8",
                    headers = emptyList(),
                    preferredQuality = null,
                    tempFile = File(tmpDir, "ep.part"),
                    finalFile = File(tmpDir, "ep.mp4"),
                    isCancelledOrPaused = { false },
                    onProgress = { _, _, _ -> }
                )
            } catch (_: StreamingSegmentDownloader.UnsupportedDrmException) {
                threwDrm = true
            }
            assertTrue(threwDrm)
            tmpDir.deleteRecursively()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun commentUrlFilterPreserved() {
        assertTrue(CommentsRepository.containsUrl("check https://spam.com"))
        assertFalse(CommentsRepository.containsUrl("Great episode! Love the animation."))
    }
}
