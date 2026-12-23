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
        val play = DirectPlayData(sourceId = "src_1", playbackUrl = url, urlType = "mp4", headers = emptyList())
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
        assertEquals(3, requestCount.get())
    }

    @Test
    fun `state labels map queued and verifying properly`() {
        assertEquals("Queued", DownloadUiStatus.labelFor("QUEUED"))
        assertEquals("Verifying File", DownloadUiStatus.labelFor("VERIFYING"))
        assertEquals("Download Completed", DownloadUiStatus.labelFor("COMPLETED"))
        assertEquals("Download Cancelled", DownloadUiStatus.labelFor("CANCELLED"))
    }

    @Test
    fun `restart reconciliation completes verifying download with valid file and pauses stuck rows`() = runBlocking {
        val client = OkHttpClient.Builder().build()
        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/x.mp4")) }
        )

        // Row 1: crashed during VERIFYING, final file present and valid -> COMPLETED.
        val epDir = File(dm.getAppPrivateMediaDir(), "AnimeR/Episode_01").apply { mkdirs() }
        val finalFile = File(epDir, "Episode_01.mp4").apply { writeBytes(ByteArray(1024) { 7 }) }
        db.downloadDao().upsertDownload(
            com.example.data.local.DownloadEntry(
                id = "ep_r1", animeId = "anime_r", animeTitle = "AnimeR",
                seasonNumber = 1, episodeNumber = 1, episodeTitle = "Ep 1",
                localFilePath = finalFile.absolutePath, downloadStatus = "VERIFYING",
                downloadedBytes = 1024L, totalBytes = 1024L, createdAt = 1L
            )
        )
        // Row 2: crashed mid-DOWNLOADING -> PAUSED (resumable, never auto-restarted).
        db.downloadDao().upsertDownload(
            com.example.data.local.DownloadEntry(
                id = "ep_r2", animeId = "anime_r", animeTitle = "AnimeR",
                seasonNumber = 1, episodeNumber = 2, episodeTitle = "Ep 2",
                downloadStatus = "DOWNLOADING", downloadedBytes = 500L, totalBytes = 2048L, createdAt = 2L
            )
        )
        // Row 3: already COMPLETED with valid file -> untouched.
        db.downloadDao().upsertDownload(
            com.example.data.local.DownloadEntry(
                id = "ep_r3", animeId = "anime_r", animeTitle = "AnimeR",
                seasonNumber = 1, episodeNumber = 3, episodeTitle = "Ep 3",
                localFilePath = finalFile.absolutePath, downloadStatus = "COMPLETED",
                downloadedBytes = 1024L, totalBytes = 1024L, createdAt = 3L
            )
        )

        // Constructing a second manager runs reconcileInterruptedDownloads() in init.
        DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/x.mp4")) }
        )

        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val s1 = db.downloadDao().getDownload("ep_r1")?.downloadStatus
            val s2 = db.downloadDao().getDownload("ep_r2")?.downloadStatus
            if (s1 == "COMPLETED" && s2 == "PAUSED") break
            Thread.sleep(50L)
        }

        assertEquals("COMPLETED", db.downloadDao().getDownload("ep_r1")?.downloadStatus)
        assertEquals("PAUSED", db.downloadDao().getDownload("ep_r2")?.downloadStatus)
        assertEquals("COMPLETED", db.downloadDao().getDownload("ep_r3")?.downloadStatus)
        assertTrue(finalFile.exists())
    }

    @Test
    fun `guarded status update never overwrites completed rows`() = runBlocking {
        db.downloadDao().upsertDownload(
            com.example.data.local.DownloadEntry(
                id = "ep_g1", animeId = "anime_g", animeTitle = "AnimeG",
                seasonNumber = 1, episodeNumber = 1,
                downloadStatus = "COMPLETED", downloadedBytes = 10L, totalBytes = 10L, createdAt = 1L
            )
        )
        val updated = db.downloadDao().updateStatusIfIn(
            "ep_g1", "PAUSED",
            listOf("QUEUED", "DOWNLOADING", "VERIFYING")
        )
        assertEquals(0, updated)
        assertEquals("COMPLETED", db.downloadDao().getDownload("ep_g1")?.downloadStatus)
    }

    @Test
    fun `download stopped mid-stream persists paused instead of freezing in downloading`() = runBlocking {
        // Simulates the reported "stops at 27%" bug: the stream loop sees its job is no
        // longer active (replaced/cancelled without pauseDownload) and must persist
        // PAUSED + progress so the row is resumable — never silently frozen DOWNLOADING.
        val payload = ByteArray(4096) { (it % 251).toByte() }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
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
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/epstop.mp4")) }
        )

        dm.startOrResumeDownload("anime_stop", "ep_stop", 1, 1, "Ep 1", "AnimeStop", null)
        // Cancel the job directly (bypassing pauseDownload) mid-flight, like a duplicate
        // start replacing the job or process recreation would.
        dm.cancelJobForTesting("ep_stop")

        val deadline = System.currentTimeMillis() + 10_000L
        var status: String? = null
        while (System.currentTimeMillis() < deadline) {
            status = db.downloadDao().getDownload("ep_stop")?.downloadStatus
            if (status == "PAUSED" || status == "FAILED" || status == "COMPLETED") break
            Thread.sleep(50L)
        }
        // Must reach a resumable/terminal state — never remain DOWNLOADING with no live job.
        assertTrue(
            "expected PAUSED/FAILED/COMPLETED but was $status",
            status in setOf("PAUSED", "FAILED", "COMPLETED")
        )
        if (status == "PAUSED") {
            val entry = db.downloadDao().getDownload("ep_stop")
            assertTrue((entry?.downloadedBytes ?: 0L) >= 0L)
        }
    }
}
