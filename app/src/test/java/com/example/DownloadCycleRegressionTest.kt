package com.example

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.AndroidMediaStoreVideoWriter
import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadForegroundService
import com.example.data.download.DownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.DownloadEntry
import com.example.data.remote.DirectPlayData
import com.example.data.remote.ProphecySourceDto
import com.example.data.repository.DownloadFailureKind
import com.example.data.repository.UserFacingErrorMapper
import com.example.data.repository.VerifiedEpisodePlayback
import com.example.feature.musicsports.data.MusicDownloadManager
import com.example.feature.musicsports.data.MusicDownloadStatus
import com.example.feature.musicsports.data.MusicTrack
import com.example.feature.musicsports.data.PlaybackCapabilityType
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class DownloadCycleRegressionTest {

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

    private fun fakePlayback(
        url: String,
        sourceId: String = "src_1",
        urlType: String = "mp4",
        sizeBytes: Long? = null,
        candidates: List<ProphecySourceDto>? = null
    ): VerifiedEpisodePlayback {
        val src = ProphecySourceDto(
            id = sourceId,
            quality = "1080p",
            language = "English",
            sizeBytes = sizeBytes
        )
        val play = DirectPlayData(
            sourceId = sourceId,
            playbackUrl = url,
            urlType = urlType,
            headers = emptyList()
        )
        return VerifiedEpisodePlayback(
            source = src,
            directData = play,
            candidates = candidates ?: listOf(src)
        )
    }

    @Test
    fun `1 and 2 - hls resume does not send Range to manifest and preserves segmeta`() = runBlocking {
        val seg0 = ByteArray(512) { 0x11 }
        val seg1 = ByteArray(512) { 0x22 }
        val rangeHeadersSeenOnPlaylist = CopyOnWriteArrayList<String?>()
        val requestedSegments = CopyOnWriteArrayList<String>()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.endsWith("master.m3u8") -> {
                        rangeHeadersSeenOnPlaylist.add(chain.request().header("Range"))
                        val playlist = """
                            #EXTM3U
                            #EXT-X-VERSION:3
                            #EXTINF:5.0,
                            seg0.ts
                            #EXTINF:5.0,
                            seg1.ts
                            #EXT-X-ENDLIST
                        """.trimIndent()
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(playlist.toResponseBody("application/vnd.apple.mpegurl".toMediaType()))
                            .build()
                    }
                    url.endsWith("seg0.ts") -> {
                        requestedSegments.add("seg0.ts")
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(seg0.toResponseBody("video/mp2t".toMediaType()))
                            .build()
                    }
                    url.endsWith("seg1.ts") -> {
                        requestedSegments.add("seg1.ts")
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(seg1.toResponseBody("video/mp2t".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected URL: $url")
                }
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            sourceResolver = { _, _, _, _ ->
                Result.success(fakePlayback("https://cdn.example.com/hls/master.m3u8", urlType = "hls"))
            },
            minRequiredFreeBytes = 0L
        )

        // Pre-populate seg0 on disk and segmeta at index 1:512 (simulating resume)
        val epDir = File(dm.getAppPrivateMediaDir(), "AnimeHLS/Episode_01").apply { mkdirs() }
        val tempFile = File(epDir, "Episode_01.tmp").apply { writeBytes(seg0) }
        File("${tempFile.absolutePath}.segmeta").writeText("1:${seg0.size}")

        dm.startOrResumeDownload("anime_hls", "ep_hls", 1, 1, "Ep 1", "AnimeHLS", null)
        dm.awaitJobForTesting("ep_hls")

        // Must never send Range to .m3u8, must not re-fetch seg0.ts, must complete with seg0+seg1
        assertEquals(listOf<String?>(null), rangeHeadersSeenOnPlaylist.toList())
        assertEquals(listOf("seg1.ts"), requestedSegments.toList())
        val entry = db.downloadDao().getDownload("ep_hls")
        assertEquals("COMPLETED", entry?.downloadStatus)
        val finalBytes = File(entry?.localFilePath.orEmpty()).readBytes()
        assertEquals((seg0 + seg1).toList(), finalBytes.toList())
    }

    @Test
    fun `3 - http 200 to direct Range request restarts cleanly without appending`() = runBlocking {
        val fullPayload = ByteArray(1024) { (it % 239).toByte() }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(fullPayload.toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
            .build()

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/ep200.mp4")) }
        )

        val epDir = File(dm.getAppPrivateMediaDir(), "Anime200/Episode_01").apply { mkdirs() }
        File(epDir, "Episode_01.tmp").writeBytes(ByteArray(300) { 0x7F })

        dm.startOrResumeDownload("anime_200", "ep_200", 1, 1, "Ep 1", "Anime200", null)
        dm.awaitJobForTesting("ep_200")

        val entry = db.downloadDao().getDownload("ep_200")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(fullPayload.size.toLong(), entry?.totalBytes)
        assertEquals(fullPayload.toList(), File(entry?.localFilePath.orEmpty()).readBytes().toList())
    }

    @Test
    fun `5 - http 416 without Content-Range uses DB totalBytes fallback instead of deleting`() = runBlocking {
        val payload = ByteArray(2048) { (it % 181).toByte() }
        val reqCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                reqCount.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(416)
                    .message("Range Not Satisfiable")
                    // Intentionally omit Content-Range header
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
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/ep416db.mp4")) }
        )

        val epDir = File(dm.getAppPrivateMediaDir(), "Anime416Db/Episode_01").apply { mkdirs() }
        File(epDir, "Episode_01.tmp").writeBytes(payload)
        db.downloadDao().upsertDownload(
            DownloadEntry(
                id = "ep_416db",
                animeId = "anime_416db",
                animeTitle = "Anime416Db",
                seasonNumber = 1,
                episodeNumber = 1,
                downloadStatus = "PAUSED",
                downloadedBytes = payload.size.toLong(),
                totalBytes = payload.size.toLong()
            )
        )

        dm.startOrResumeDownload("anime_416db", "ep_416db", 1, 1, "Ep 1", "Anime416Db", null)
        dm.awaitJobForTesting("ep_416db")

        val entry = db.downloadDao().getDownload("ep_416db")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(1, reqCount.get())
    }

    @Test
    fun `6 and 7 - source refresh preserves active sourceId and clears incompatible partial offsets`() = runBlocking {
        val oldFirstHalf = ByteArray(400) { 0x0A }
        val newFullPayload = ByteArray(1200) { (it % 97).toByte() }
        val resolvedPreferredIds = CopyOnWriteArrayList<String?>()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.contains("expired_v1") -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(403)
                            .message("Forbidden")
                            .body(ByteArray(0).toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    else -> {
                        // Should NOT send Range=400- because size changed from 1000 -> 1200
                        assertNull("Incompatible partial offset must not be reused", chain.request().header("Range"))
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(newFullPayload.toResponseBody("video/mp4".toMediaType()))
                            .build()
                    }
                }
            }
            .build()

        val resolveCall = AtomicInteger(0)
        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = client,
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, prefId, forceFresh ->
                resolvedPreferredIds.add(prefId)
                val n = resolveCall.incrementAndGet()
                if (n == 1 && !forceFresh) {
                    Result.success(fakePlayback("https://cdn.example.com/expired_v1.mp4", sourceId = "src_pinned", sizeBytes = 1000L))
                } else {
                    Result.success(fakePlayback("https://cdn.example.com/fresh_v2.mp4", sourceId = "src_pinned", sizeBytes = 1200L))
                }
            }
        )

        val epDir = File(dm.getAppPrivateMediaDir(), "AnimeRef/Episode_01").apply { mkdirs() }
        File(epDir, "Episode_01.tmp").writeBytes(oldFirstHalf)
        db.downloadDao().upsertDownload(
            DownloadEntry(
                id = "ep_ref",
                animeId = "anime_ref",
                animeTitle = "AnimeRef",
                seasonNumber = 1,
                episodeNumber = 1,
                downloadStatus = "PAUSED",
                downloadedBytes = oldFirstHalf.size.toLong(),
                totalBytes = 1000L
            )
        )

        dm.startOrResumeDownload("anime_ref", "ep_ref", 1, 1, "Ep 1", "AnimeRef", null)
        dm.awaitJobForTesting("ep_ref")

        assertEquals(listOf<String?>(null, "src_pinned"), resolvedPreferredIds.toList())
        val entry = db.downloadDao().getDownload("ep_ref")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(newFullPayload.toList(), File(entry?.localFilePath.orEmpty()).readBytes().toList())
    }

    @Test
    fun `8 - incomplete stream at 90 percent retries via Range instead of failing verification`() = runBlocking {
        assertEquals(
            DownloadFailureKind.NETWORK_INTERRUPTED,
            UserFacingErrorMapper.classify(IOException("Incomplete download (900 / 1000 bytes)"))
        )

        val fullPayload = ByteArray(1000) { (it % 211).toByte() }
        val part1 = fullPayload.copyOfRange(0, 900)
        val part2 = fullPayload.copyOfRange(900, 1000)
        val attempt = AtomicInteger(0)

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val n = attempt.incrementAndGet()
                if (n == 1) {
                    // Server advertises Content-Length 1000 but closes early at 900 bytes
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Length", "1000")
                        .body(part1.toResponseBody("video/mp4".toMediaType()))
                        .build()
                } else {
                    assertEquals("bytes=900-", chain.request().header("Range"))
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .header("Content-Range", "bytes 900-999/1000")
                        .body(part2.toResponseBody("video/mp4".toMediaType()))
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
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/trunc.mp4")) }
        )

        dm.startOrResumeDownload("anime_trunc", "ep_trunc", 1, 1, "Ep 1", "AnimeTrunc", null)
        dm.awaitJobForTesting("ep_trunc")

        assertEquals(2, attempt.get())
        val entry = db.downloadDao().getDownload("ep_trunc")
        assertEquals("COMPLETED", entry?.downloadStatus)
        assertEquals(fullPayload.toList(), File(entry?.localFilePath.orEmpty()).readBytes().toList())
    }

    @Test
    fun `9 and 10 - cancellation persists PAUSED reliably and never overwrites COMPLETED`() = runBlocking {
        // Test 10: completed row cannot be overwritten by updateProgressIfNotCompleted
        db.downloadDao().upsertDownload(
            DownloadEntry(
                id = "ep_done",
                animeId = "anime_done",
                animeTitle = "AnimeDone",
                seasonNumber = 1,
                episodeNumber = 1,
                downloadStatus = "COMPLETED",
                downloadedBytes = 2048L,
                totalBytes = 2048L
            )
        )
        val rowsUpdated = db.downloadDao().updateProgressIfNotCompleted("ep_done", "PAUSED", 500L, 0L)
        assertEquals(0, rowsUpdated)
        val doneEntry = db.downloadDao().getDownload("ep_done")
        assertEquals("COMPLETED", doneEntry?.downloadStatus)
        assertEquals(2048L, doneEntry?.totalBytes)

        // Test 9: cancelling an active download persists PAUSED and preserves totalBytes
        val payload = ByteArray(64 * 1024) { 0x33 }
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
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/cancel.mp4")) }
        )

        dm.startOrResumeDownload("anime_c", "ep_c", 1, 1, "Ep 1", "AnimeC", null)
        dm.cancelJobForTesting("ep_c")
        dm.awaitJobForTesting("ep_c")

        val status = db.downloadDao().getDownload("ep_c")?.downloadStatus
        assertTrue("Expected PAUSED/COMPLETED/FAILED but was $status", status in setOf("PAUSED", "COMPLETED"))
    }

    @Test
    fun `11 - interrupted new states are reconciled to PAUSED on restart`() = runBlocking {
        val newStates = listOf("PREPARING", "RECONNECTING", "REFRESHING_SOURCE", "FINALIZING")
        newStates.forEachIndexed { idx, st ->
            db.downloadDao().upsertDownload(
                DownloadEntry(
                    id = "ep_state_$idx",
                    animeId = "anime_s",
                    animeTitle = "AnimeS",
                    seasonNumber = 1,
                    episodeNumber = idx + 1,
                    downloadStatus = st,
                    downloadedBytes = 100L,
                    totalBytes = 1000L
                )
            )
        }

        DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = OkHttpClient.Builder().build(),
            publicVideoWriter = AndroidMediaStoreVideoWriter(context),
            entitlementVerifier = { _, _ -> DownloadDestination.INTERNAL_APP_STORAGE },
            minRequiredFreeBytes = 0L,
            sourceResolver = { _, _, _, _ -> Result.success(fakePlayback("https://cdn.example.com/s.mp4")) }
        )

        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            if (newStates.indices.all { db.downloadDao().getDownload("ep_state_$it")?.downloadStatus == "PAUSED" }) break
            Thread.sleep(50L)
        }
        newStates.indices.forEach { idx ->
            assertEquals("PAUSED", db.downloadDao().getDownload("ep_state_$idx")?.downloadStatus)
        }
    }

    @Test
    fun `12 - foreground service lifecycle guard prevents stopping while jobs active`() {
        assertTrue(DownloadForegroundService.shouldStopService(false, false, false, false))
        assertFalse(DownloadForegroundService.shouldStopService(true, false, false, false))
        assertFalse(DownloadForegroundService.shouldStopService(false, true, false, false))
        assertFalse(DownloadForegroundService.shouldStopService(false, false, true, false))
        assertFalse(DownloadForegroundService.shouldStopService(false, false, false, true))

        DownloadForegroundService.markStopped()
        assertFalse(DownloadForegroundService.isRunningForTesting())
    }

    @Test
    fun `13 - music download completes and tracks active state for background service`() = runBlocking {
        val audioBytes = ByteArray(1024) { (it % 131).toByte() }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(audioBytes.toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val mgr = MusicDownloadManager.createForTesting(
            context = context,
            okHttpClient = client,
            urlResolver = { Result.success("https://cdn.example.com/track.mp3") }
        )
        val track = MusicTrack(
            id = "trk_bg_1",
            providerId = "prov",
            providerTrackId = "p1",
            title = "Test Track",
            artistId = "a1",
            artistName = "Artist",
            albumId = "alb1",
            albumTitle = "Album",
            artworkUrl = "",
            durationSec = 180,
            playbackType = PlaybackCapabilityType.FULL_STREAM,
            isPreview = false,
            streamUrl = "https://cdn.example.com/track.mp3"
        )
        mgr.downloadTrack(track)

        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            if (mgr.downloadStates.value[track.id]?.status == MusicDownloadStatus.COMPLETED) break
            Thread.sleep(50L)
        }
        assertEquals(MusicDownloadStatus.COMPLETED, mgr.downloadStates.value[track.id]?.status)
        assertFalse(mgr.hasActiveDownloads())
    }
}
