package com.example.feature.musicsports.data

import android.os.Build
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class MusicDownloadManagerTest {

    @Test
    fun `validateDownloadableAudioUrl accepts direct https audio url`() {
        assertNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/audio/track123.mp3"))
        assertNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/audio/track123.m4a?token=abc"))
    }

    @Test
    fun `validateDownloadableAudioUrl rejects empty, non-https, and playlist stream urls`() {
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl(""))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("http://cdn.example.com/track.mp3"))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/live/master.m3u8?token=1"))
        assertNotNull(MusicDownloadManager.validateDownloadableAudioUrl("https://cdn.example.com/live/manifest.mpd"))
    }

    @Test
    fun `isUnsupportedStreamContentType rejects html and streaming manifests`() {
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("text/html; charset=utf-8"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/vnd.apple.mpegurl"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/dash+xml"))
        assertTrue(MusicDownloadManager.isUnsupportedStreamContentType("application/json"))
        assertFalse(MusicDownloadManager.isUnsupportedStreamContentType("audio/mpeg"))
        assertFalse(MusicDownloadManager.isUnsupportedStreamContentType("audio/mp4"))
    }

    @Test
    fun `inferAudioExtension detects common audio formats`() {
        assertEquals("m4a", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.m4a", "audio/mp4"))
        assertEquals("aac", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.aac", "audio/aac"))
        assertEquals("ogg", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.ogg", "audio/ogg"))
        assertEquals("flac", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/a.flac", "audio/flac"))
        assertEquals("mp3", MusicDownloadManager.inferAudioExtension("https://cdn.example.com/stream?id=1", "audio/mpeg"))
    }

    @Test
    fun `sanitizeTrackKey strips unsafe filename characters`() {
        val sanitized = MusicDownloadManager.sanitizeTrackKey("../deezer:track/123?foo=bar")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains(":"))
    }

    @Test
    fun `parseContentRangeTotal extracts server total from 416 header`() {
        assertEquals(123456L, MusicDownloadManager.parseContentRangeTotal("bytes */123456"))
        assertEquals(500L, MusicDownloadManager.parseContentRangeTotal("bytes 0-499/500"))
        assertNull(MusicDownloadManager.parseContentRangeTotal("bytes */*"))
        assertNull(MusicDownloadManager.parseContentRangeTotal(null))
        assertNull(MusicDownloadManager.parseContentRangeTotal(""))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class MusicDownload416Test {

    private fun track(id: String) = MusicTrack(
        id = id,
        providerId = "test",
        title = "Test Track",
        artistName = "Tester",
        playbackType = PlaybackCapabilityType.FULL_STREAM,
        isPreview = false,
        streamUrl = "https://cdn.example.com/audio/$id.mp3"
    )

    @Test
    fun `http 416 with complete part file finalizes instead of restarting from zero`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val payload = ByteArray(2048) { (it % 113).toByte() }
        val requestCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCount.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(416)
                    .message("Range Not Satisfiable")
                    .header("Content-Range", "bytes */${payload.size}")
                    .body(ByteArray(0).toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val manager = MusicDownloadManager.createForTesting(context, client) { track ->
            Result.success(track.streamUrl)
        }
        val storageDir = File(context.filesDir, "downloaded_music")
        val safeKey = MusicDownloadManager.sanitizeTrackKey("track416")
        val partFile = File(storageDir, "$safeKey.part").apply { parentFile?.mkdirs() }
        partFile.writeBytes(payload)

        manager.downloadTrack(track("track416"))

        // Poll briefly: downloadTrack launches on the manager IO scope.
        val deadline = System.currentTimeMillis() + 10_000L
        var state: MusicDownloadState? = null
        while (System.currentTimeMillis() < deadline) {
            state = manager.downloadStates.value["track416"]
            if (state?.status == MusicDownloadStatus.COMPLETED || state?.status == MusicDownloadStatus.FAILED) break
            Thread.sleep(50L)
        }

        assertEquals(MusicDownloadStatus.COMPLETED, state?.status)
        assertEquals(100, state?.progressPercent)
        assertEquals(1, requestCount.get()) // did NOT delete-and-restart from 0%
        assertFalse(partFile.exists())
        val finalFile = File(storageDir, "$safeKey.mp3")
        assertTrue(finalFile.exists())
        assertEquals(payload.size.toLong(), finalFile.length())
    }

    @Test
    fun `http 200 to a range request restarts cleanly without appending`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fullPayload = ByteArray(1500) { (it % 97).toByte() }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                // Server ignores Range and returns the full body with 200.
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(fullPayload.toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val manager = MusicDownloadManager.createForTesting(context, client) { track ->
            Result.success(track.streamUrl)
        }
        val storageDir = File(context.filesDir, "downloaded_music")
        val safeKey = MusicDownloadManager.sanitizeTrackKey("track200")
        File(storageDir, "$safeKey.part").apply { parentFile?.mkdirs() }
            .writeBytes(fullPayload.copyOfRange(0, 500))

        manager.downloadTrack(track("track200"))

        val deadline = System.currentTimeMillis() + 10_000L
        var state: MusicDownloadState? = null
        while (System.currentTimeMillis() < deadline) {
            state = manager.downloadStates.value["track200"]
            if (state?.status == MusicDownloadStatus.COMPLETED || state?.status == MusicDownloadStatus.FAILED) break
            Thread.sleep(50L)
        }

        assertEquals(MusicDownloadStatus.COMPLETED, state?.status)
        val finalFile = File(storageDir, "$safeKey.mp3")
        assertTrue(finalFile.exists())
        // Exactly the full payload once — NOT partial(500) + full(1500) appended.
        assertEquals(fullPayload.size.toLong(), finalFile.length())
        assertEquals(fullPayload.toList(), finalFile.readBytes().toList())
    }
}
