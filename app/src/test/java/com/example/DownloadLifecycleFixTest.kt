package com.example

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.AndroidMediaStoreVideoWriter
import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadManager
import com.example.data.download.DownloadUiStatus
import com.example.data.local.AppDatabase
import com.example.data.remote.DirectPlayData
import com.example.data.remote.ProphecySourceDto
import com.example.data.repository.VerifiedEpisodePlayback
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class DownloadLifecycleFixTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun fakePlayback(url: String): VerifiedEpisodePlayback {
        val src = ProphecySourceDto(id = "src_1", quality = "1080p", language = "English")
        val play = DirectPlayData(playbackUrl = url, urlType = "mp4", headers = emptyList())
        return VerifiedEpisodePlayback(source = src, directData = play, candidates = listOf(src))
    }

    @Test
    fun `normal download completes once and duplicate request does not restart`() = runBlocking {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val requestCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCount.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/ep1.mp4")) }
        )

        dm.startOrResumeDownload("anime_1", "ep_1", 1, 1, "Ep 1", "Test Anime", null)
        dm.awaitJobForTesting("ep_1")

        val entry = db.downloadDao().getDownload("ep_1")
        assertNotNull(entry)
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(payload.size.toLong(), entry?.downloadedBytes)
        assertEquals(payload.size.toLong(), entry?.totalBytes)
        assertTrue(File(entry?.localFilePath.orEmpty()).exists())
        assertEquals(1, requestCount.get())

        // Duplicate request on completed download must not re-download
        dm.startOrResumeDownload("anime_1", "ep_1", 1, 1, "Ep 1", "Test Anime", null)
        dm.awaitJobForTesting("ep_1")
        assertEquals(1, requestCount.get())
        assertEquals("COMPLETED", db.downloadDao().getDownload("ep_1")?.downloadStatus)
    }

    @Test
    fun `http 416 when temp file is already 100 percent finalizes instead of restarting`() = runBlocking {
        val payload = ByteArray(2048) { (it % 127).toByte() }
        val requestCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val count = requestCount.incrementAndGet()
                val range = chain.request().header("Range")
                if (count == 1 && range == "bytes=${payload.size}-") {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(416)
                        .message("Range Not Satisfiable")
                        .header("Content-Range", "bytes */${payload.size}")
                        .body(ByteArray(0).toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(payload.toResponseBody("video/mp4".toMediaType()))
                        .build()
                }
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/ep416.mp4")) }
        )

        // Pre-populate exact temp file at 100% size
        val epDir = File(dm.getAppPrivateMediaDir(), "Anime416/Episode_01").apply { mkdirs() }
        val tempFile = File(epDir, "Episode_01.tmp")
        tempFile.writeBytes(payload)

        dm.startOrResumeDownload("anime_416", "ep_416", 1, 1, "Ep 1", "Anime416", null)
        dm.awaitJobForTesting("ep_416")

        val entry = db.downloadDao().getDownload("ep_416")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(payload.size.toLong(), entry?.totalBytes)
        assertEquals(1, requestCount.get()) // Did NOT restart from 0%
        assertFalse(tempFile.exists())
        assertTrue(File(epDir, "Episode_01.mp4").exists())
    }

    @Test
    fun `http 206 byte-range resume completes once`() = runBlocking {
        val fullPayload = ByteArray(1500) { (it % 199).toByte() }
        val partial = fullPayload.copyOfRange(0, 500)
        val remaining = fullPayload.copyOfRange(500, 1500)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                assertEquals("bytes=500-", chain.request().header("Range"))
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Range", "bytes 500-1499/${fullPayload.size}")
                    .body(remaining.toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/ep206.mp4")) }
        )

        val epDir = File(dm.getAppPrivateMediaDir(), "Anime206/Episode_01").apply { mkdirs() }
        File(epDir, "Episode_01.tmp").writeBytes(partial)

        dm.startOrResumeDownload("anime_206", "ep_206", 1, 1, "Ep 1", "Anime206", null)
        dm.awaitJobForTesting("ep_206")

        val entry = db.downloadDao().getDownload("ep_206")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(fullPayload.size.toLong(), entry?.totalBytes)
        assertEquals(fullPayload.toList(), File(entry?.localFilePath.orEmpty()).readBytes().toList())
    }

    @Test
    fun `permanent http 404 fails cleanly without infinite retries`() = runBlocking {
        val requestCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCount.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body(ByteArray(0).toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/missing.mp4")) }
        )

        dm.startOrResumeDownload("anime_404", "ep_404", 1, 1, "Ep 1", "Anime404", null)
        dm.awaitJobForTesting("ep_404")

        val entry = db.downloadDao().getDownload("ep_404")
        assertEquals("FAILED", entry?.downloadStatus)
        assertEquals(1, requestCount.get())
    }

    @Test
    fun `state labels map queued and verifying properly`() {
        assertEquals("Queued", DownloadUiStatus.labelFor("QUEUED"))
        assertEquals("Verifying File", DownloadUiStatus.labelFor("VERIFYING"))
        assertEquals("Download Completed", DownloadUiStatus.labelFor("COMPLETED"))
        assertEquals("Download Cancelled", DownloadUiStatus.labelFor("CANCELLED"))
    }
}
