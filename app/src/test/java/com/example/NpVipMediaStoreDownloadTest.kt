package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.AndroidMediaStoreVideoWriter
import com.example.data.download.CommittedMediaRecord
import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadDestinationPolicy
import com.example.data.download.DownloadManager
import com.example.data.download.PendingMediaRecord
import com.example.data.download.PublicVideoStorageWriter
import com.example.data.local.AppDatabase
import com.example.data.membership.MembershipEntitlement
import com.example.data.membership.MembershipStatus
import com.example.data.membership.MembershipTier
import com.example.data.remote.DirectPlayData
import com.example.data.remote.ProphecySourceDto
import com.example.data.repository.VerifiedEpisodePlayback
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowStatFs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class NpVipMediaStoreDownloadTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var mediaStoreProvider: InMemoryMediaStoreProvider

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        mediaStoreProvider = InMemoryMediaStoreProvider(context.cacheDir.resolve("mediastore_shadow").apply {
            deleteRecursively()
            mkdirs()
        })
        mediaStoreProvider.attachInfo(
            context,
            android.content.pm.ProviderInfo().apply { authority = MediaStore.AUTHORITY }
        )
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, mediaStoreProvider)
        val appDownloadsDir = context.getExternalFilesDir(null)?.resolve("app_downloads")
            ?: context.filesDir.resolve("app_downloads")
        appDownloadsDir.mkdirs()
        ShadowStatFs.registerStats(appDownloadsDir.path, 1_000_000, 500_000, 500_000)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun fakeOkHttp(
        payload: ByteArray = "FAKE_MP4_VIDEO_BYTES_1234567890".toByteArray(),
        httpCode: Int = 200,
        contentType: String = "video/mp4",
        failWithIo: Boolean = false,
        onRequest: ((okhttp3.Request) -> Unit)? = null
    ): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val req = chain.request()
        onRequest?.invoke(req)
        if (failWithIo) {
            throw IOException("Simulated network drop")
        }
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(httpCode)
            .message(if (httpCode == 200) "OK" else "Error $httpCode")
            .header("Content-Type", contentType)
            .body(
                if (httpCode in 200..299) {
                    payload.toResponseBody(contentType.toMediaType())
                } else {
                    "error".toResponseBody("text/plain".toMediaType())
                }
            )
            .build()
    }.build()

    private fun verifiedSource(
        id: String = "src_1",
        url: String = "https://cdn.example.com/video/ep1.mp4?token=SIGNED_ABC_123&exp=1999999999",
        headers: List<List<String>> = listOf(listOf("Referer", "https://aoneroom.com/"), listOf("X-Custom", "v1")),
        contentType: String = "video/mp4"
    ) = Result.success(
        VerifiedEpisodePlayback(
            source = ProphecySourceDto(id = id, quality = "1080p", language = "Japanese", downloadable = true),
            directData = DirectPlayData(
                mode = "direct",
                sourceId = id,
                playbackUrl = url,
                urlType = "direct",
                contentType = contentType,
                headers = headers
            ),
            candidates = emptyList()
        )
    )

    @Test
    fun normalAndPremiumUseInternalAppPrivateStorageOnly() = runBlocking {
        val now = System.currentTimeMillis()
        val spyWriter = RecordingFakePublicWriter()

        for ((idx, tier) in listOf(MembershipTier.NORMAL, MembershipTier.PREMIUM).withIndex()) {
            val epId = "ep_internal_$idx"
            val ent = MembershipEntitlement(
                uid = "u_$idx",
                tier = tier,
                status = MembershipStatus.ACTIVE,
                expiresAtMs = now + 86_400_000L,
                isAuthoritative = true
            )
            val dm = DownloadManager.createForTesting(
                context = context,
                database = db,
                okHttpClient = fakeOkHttp(),
                publicVideoWriter = spyWriter,
                entitlementVerifier = { _, _ -> DownloadDestinationPolicy.resolveDestination(ent, now) },
                sourceResolver = { _, _, _, _ -> verifiedSource(id = epId) }
            )
            dm.startOrResumeDownload(
                animeId = "anime_1",
                episodeId = epId,
                seasonNumber = 1,
                episodeNumber = idx + 1,
                episodeTitle = "Ep ${idx + 1}",
                animeTitle = "Solo Leveling",
                posterUrl = null,
                preferredQuality = "1080p"
            )
            dm.awaitJobForTesting(epId)

            val saved = db.downloadDao().getDownload(epId)
            assertNotNull(saved)
            assertEquals("COMPLETED", saved!!.downloadStatus)
            assertEquals(DownloadDestination.INTERNAL_APP_STORAGE.name, saved.storageDestination)
            assertNull(saved.publicMediaUri)
            assertTrue(saved.localFilePath!!.contains("app_downloads"))
            assertTrue(File(saved.localFilePath!!).exists())
            assertEquals(0, spyWriter.createdCount.get())
        }
    }

    @Test
    fun npVipSavesDirectlyToMediaStoreMoviesProphecyVerseWithCorrectMimeAndIsReadable() = runBlocking {
        val now = System.currentTimeMillis()
        val ent = MembershipEntitlement(
            uid = "u_vip",
            tier = MembershipTier.NP_VIP,
            status = MembershipStatus.ACTIVE,
            expiresAtMs = now + 86_400_000L,
            isAuthoritative = true
        )
        val realMediaWriter = AndroidMediaStoreVideoWriter(context)
        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(payload = "NP_VIP_MEDIASTORE_VIDEO_PAYLOAD".toByteArray()),
            publicVideoWriter = realMediaWriter,
            entitlementVerifier = { _, _ -> DownloadDestinationPolicy.resolveDestination(ent, now) },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )

        dm.startOrResumeDownload(
            animeId = "anime_vip",
            episodeId = "ep_vip_1",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeTitle = "Arise",
            animeTitle = "Solo Leveling",
            posterUrl = null,
            preferredQuality = "1080p"
        )
        dm.awaitJobForTesting("ep_vip_1")

        val entry = db.downloadDao().getDownload("ep_vip_1")
        assertNotNull(entry)
        assertEquals("download failed: ${entry!!.errorMessage}", "COMPLETED", entry.downloadStatus)
        assertEquals(DownloadDestination.PUBLIC_MEDIA_STORAGE.name, entry.storageDestination)
        assertEquals("Movies/ProphecyVerse/", entry.publicRelativePath)
        assertNotNull(entry.publicMediaUri)
        assertTrue(entry.publicMediaUri!!.startsWith("content://"))
        // Verify no duplicate app-private file created
        assertNull(entry.localFilePath)

        // Verify Robolectric MediaStore record exists with IS_PENDING=0, RELATIVE_PATH, MIME_TYPE
        context.contentResolver.query(
            android.net.Uri.parse(entry.publicMediaUri),
            arrayOf(
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.RELATIVE_PATH,
                MediaStore.Video.Media.IS_PENDING
            ),
            null, null, null
        )?.use { cursor ->
            assertTrue(cursor.moveToFirst())
            val relPath = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.RELATIVE_PATH))
            val mime = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE))
            val pending = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.IS_PENDING))
            assertEquals("Movies/ProphecyVerse/", relPath)
            assertEquals("video/mp4", mime)
            assertEquals(0, pending)
        }

        // Verify bytes written to MediaStore URI are readable
        val readBack = context.contentResolver.openInputStream(android.net.Uri.parse(entry.publicMediaUri))?.readBytes()
        assertNotNull(readBack)
        assertEquals("NP_VIP_MEDIASTORE_VIDEO_PAYLOAD", String(readBack!!))
    }

    @Test
    fun signedUrlQueryParamsAndCustomHeadersArePreservedDuringNpVipDownload() = runBlocking {
        var observedUrl = ""
        var observedReferer: String? = null
        var observedCustom: String? = null
        val signedUrl = "https://cdn.example.com/signed/video.mp4?Policy=xyz123&Signature=abc~456&Key-Pair-Id=APK"

        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp { req ->
                observedUrl = req.url.toString()
                observedReferer = req.header("Referer")
                observedCustom = req.header("X-Custom")
            },
            publicVideoWriter = RecordingFakePublicWriter(),
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ ->
                verifiedSource(
                    url = signedUrl,
                    headers = listOf(listOf("Referer", "https://aoneroom.com/"), listOf("X-Custom", "signedHeader"))
                )
            }
        )

        dm.startOrResumeDownload("a1", "ep_hdr", 1, 1, "Ep1", "Test Show", null)
        dm.awaitJobForTesting("ep_hdr")

        assertEquals(signedUrl, observedUrl)
        assertEquals("https://aoneroom.com/", observedReferer)
        assertEquals("signedHeader", observedCustom)
    }

    @Test
    fun failedHttp403AndNetworkDropCleanUpPendingMediaStoreRecordWithZeroVisibleFiles() = runBlocking {
        val realMediaWriter = AndroidMediaStoreVideoWriter(context)

        // 1) HTTP 403 expired URL
        val dm403 = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(httpCode = 403),
            publicVideoWriter = realMediaWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )
        dm403.startOrResumeDownload("a1", "ep_403", 1, 1, "Ep1", "Show", null)
        dm403.awaitJobForTesting("ep_403")
        assertEquals("FAILED", db.downloadDao().getDownload("ep_403")?.downloadStatus)
        assertEquals(0, mediaStoreProvider.visibleVideoCount())

        // 2) Mid-transfer network IOException
        val spyWriter = RecordingFakePublicWriter()
        val dmNetFail = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(failWithIo = true),
            publicVideoWriter = spyWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )
        dmNetFail.startOrResumeDownload("a1", "ep_io", 1, 2, "Ep2", "Show", null)
        dmNetFail.awaitJobForTesting("ep_io")
        assertEquals("FAILED", db.downloadDao().getDownload("ep_io")?.downloadStatus)
        assertEquals(0, spyWriter.committedUris.size)
        assertEquals(0, spyWriter.activePendingCount())
    }

    @Test
    fun cancelledDownloadCleansUpPendingMediaStoreRecord() = runBlocking {
        val streamStarted = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val blockingClient = OkHttpClient.Builder().addInterceptor { chain ->
            val slowBody = object : ResponseBody() {
                override fun contentType() = "video/mp4".toMediaType()
                override fun contentLength() = 10_000L
                override fun source(): okio.BufferedSource {
                    val src = object : okio.Source {
                        private var sentFirst = false
                        override fun read(sink: okio.Buffer, byteCount: Long): Long {
                            if (!sentFirst) {
                                sentFirst = true
                                sink.writeUtf8("PARTIAL_HEADER_BYTES")
                                streamStarted.countDown()
                                return "PARTIAL_HEADER_BYTES".length.toLong()
                            }
                            allowFinish.await(5, TimeUnit.SECONDS)
                            return -1L
                        }
                        override fun timeout(): okio.Timeout = okio.Timeout.NONE
                        override fun close() {
                            allowFinish.countDown()
                        }
                    }
                    return src.buffer()
                }
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "video/mp4")
                .body(slowBody)
                .build()
        }.build()

        val realWriter = AndroidMediaStoreVideoWriter(context)
        val outputOpened = CountDownLatch(1)
        val instrumentedWriter = object : PublicVideoStorageWriter by realWriter {
            override fun openOutputStream(record: PendingMediaRecord): OutputStream {
                outputOpened.countDown()
                return realWriter.openOutputStream(record)
            }
        }
        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = blockingClient,
            publicVideoWriter = instrumentedWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )

        dm.startOrResumeDownload("a1", "ep_cancel", 1, 5, "Ep5", "Show", null)
        assertTrue("Expected MediaStore output stream to open", outputOpened.await(10, TimeUnit.SECONDS))
        assertTrue("Expected stream read to start", streamStarted.await(10, TimeUnit.SECONDS))
        dm.cancelDownload("ep_cancel")
        allowFinish.countDown()
        dm.awaitJobForTesting("ep_cancel")

        val deadline = System.currentTimeMillis() + 3000L
        while ((db.downloadDao().getDownload("ep_cancel") != null || mediaStoreProvider.totalCount() > 0) &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(25)
        }
        assertNull(db.downloadDao().getDownload("ep_cancel"))
        assertEquals(0, mediaStoreProvider.visibleVideoCount())
        assertEquals(0, mediaStoreProvider.totalCount())
    }

    @Test
    fun mediaStoreInsertionFailureAndInsufficientStorageAndRetryNoDuplicatesWorkCleanly() = runBlocking {
        // 1) Insufficient storage
        val spyWriter = RecordingFakePublicWriter()
        val dmLowSpace = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(),
            publicVideoWriter = spyWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() },
            minRequiredFreeBytes = Long.MAX_VALUE
        )
        dmLowSpace.startOrResumeDownload("a1", "ep_low", 1, 1, "Ep1", "Show", null)
        dmLowSpace.awaitJobForTesting("ep_low")
        val lowEntry = db.downloadDao().getDownload("ep_low")
        assertEquals("FAILED", lowEntry?.downloadStatus)
        assertTrue(lowEntry?.errorMessage.orEmpty().contains("storage", ignoreCase = true))

        // 2) MediaStore insert failure
        val failingWriter = object : PublicVideoStorageWriter by RecordingFakePublicWriter() {
            override fun createPendingVideo(displayName: String, mimeType: String): Result<PendingMediaRecord> =
                Result.failure(IOException("MediaStore unavailable"))
        }
        val dmInsertFail = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(),
            publicVideoWriter = failingWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )
        dmInsertFail.startOrResumeDownload("a1", "ep_ins_fail", 1, 1, "Ep1", "Show", null)
        dmInsertFail.awaitJobForTesting("ep_ins_fail")
        assertEquals("FAILED", db.downloadDao().getDownload("ep_ins_fail")?.downloadStatus)

        // 3) Retry after failure creates exactly one committed record and no leftover pending files
        val retryWriter = RecordingFakePublicWriter(failCommitCount = 1)
        val dmRetry = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp(),
            publicVideoWriter = retryWriter,
            entitlementVerifier = { _, _ -> DownloadDestination.PUBLIC_MEDIA_STORAGE },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )
        dmRetry.startOrResumeDownload("a1", "ep_retry", 1, 3, "Ep3", "Show", null)
        dmRetry.awaitJobForTesting("ep_retry")
        assertEquals("FAILED", db.downloadDao().getDownload("ep_retry")?.downloadStatus)
        assertEquals(0, retryWriter.activePendingCount())

        dmRetry.startOrResumeDownload("a1", "ep_retry", 1, 3, "Ep3", "Show", null)
        dmRetry.awaitJobForTesting("ep_retry")
        assertEquals("COMPLETED", db.downloadDao().getDownload("ep_retry")?.downloadStatus)
        assertEquals(1, retryWriter.committedUris.size)
        assertEquals(0, retryWriter.activePendingCount())
    }

    @Test
    fun midDownloadExpiryAllowsActiveDownloadToFinish_nextDownloadUsesInternalStorage() = runBlocking {
        val currentEnt = arrayOf(DownloadDestination.PUBLIC_MEDIA_STORAGE)
        val writer = RecordingFakePublicWriter()
        val dm = DownloadManager.createForTesting(
            context = context,
            database = db,
            okHttpClient = fakeOkHttp {
                // Simulate NP-VIP expiring mid-download after ep_exp_1 was already authorized
                currentEnt[0] = DownloadDestination.INTERNAL_APP_STORAGE
            },
            publicVideoWriter = writer,
            entitlementVerifier = { _, _ -> currentEnt[0] },
            sourceResolver = { _, _, _, _ -> verifiedSource() }
        )

        // Start ep1 while NP-VIP active; HTTP transfer flips entitlement to expired mid-download
        dm.startOrResumeDownload("a1", "ep_exp_1", 1, 1, "Ep1", "Show", null)
        dm.awaitJobForTesting("ep_exp_1")
        assertEquals(DownloadDestination.PUBLIC_MEDIA_STORAGE.name, db.downloadDao().getDownload("ep_exp_1")?.storageDestination)

        // Next download after expiry MUST revert to internal storage and NOT delete ep1
        dm.startOrResumeDownload("a1", "ep_exp_2", 1, 2, "Ep2", "Show", null)
        dm.awaitJobForTesting("ep_exp_2")
        assertEquals(DownloadDestination.INTERNAL_APP_STORAGE.name, db.downloadDao().getDownload("ep_exp_2")?.storageDestination)
        assertNotNull(db.downloadDao().getDownload("ep_exp_1")?.publicMediaUri)
    }

    @Test
    fun roomMigration15To16PreservesExistingDownloadsWithInternalDefault() {
        val dbName = "migration_15_16_test.db"
        context.deleteDatabase(dbName)
        val callback = object : SupportSQLiteOpenHelper.Callback(15) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `download_entries` (
                        `id` TEXT NOT NULL, `animeId` TEXT NOT NULL, `animeTitle` TEXT NOT NULL,
                        `posterUrl` TEXT, `seasonNumber` INTEGER NOT NULL, `episodeNumber` INTEGER NOT NULL,
                        `episodeTitle` TEXT, `localFilePath` TEXT, `downloadStatus` TEXT NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL,
                        `downloadUrl` TEXT, `mediaType` TEXT, `errorMessage` TEXT,
                        `quality` TEXT DEFAULT NULL, `audioLanguage` TEXT DEFAULT NULL,
                        `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_entries_animeId` ON `download_entries` (`animeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_entries_downloadStatus` ON `download_entries` (`downloadStatus`)")
                db.execSQL("""
                    INSERT INTO `download_entries` (id, animeId, animeTitle, seasonNumber, episodeNumber, localFilePath, downloadStatus, downloadedBytes, totalBytes, createdAt)
                    VALUES ('ep_old', 'a_old', 'Legacy Title', 1, 1, '/tmp/old.mp4', 'COMPLETED', 100, 100, 1000)
                """.trimIndent())
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(dbName).callback(callback).build()
        )
        val v15Db = helper.writableDatabase
        AppDatabase.MIGRATION_15_16.migrate(v15Db)
        v15Db.query("SELECT id, storageDestination, publicMediaUri, publicRelativePath, localFilePath FROM download_entries WHERE id = 'ep_old'")
            .use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ep_old", c.getString(0))
                assertEquals("INTERNAL_APP_STORAGE", c.getString(1))
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
                assertEquals("/tmp/old.mp4", c.getString(4))
            }
        v15Db.close()
        context.deleteDatabase(dbName)
    }

    private class RecordingFakePublicWriter(
        private var failCommitCount: Int = 0
    ) : PublicVideoStorageWriter {
        val createdCount = AtomicInteger(0)
        private val pendingSet = CopyOnWriteArrayList<String>()
        val committedUris = CopyOnWriteArrayList<String>()
        private val buffers = mutableMapOf<String, ByteArrayOutputStream>()

        fun activePendingCount(): Int = pendingSet.size

        override fun createPendingVideo(displayName: String, mimeType: String): Result<PendingMediaRecord> {
            val id = createdCount.incrementAndGet()
            val uri = "content://media/external_primary/video/media/$id"
            pendingSet.add(uri)
            buffers[uri] = ByteArrayOutputStream()
            return Result.success(
                PendingMediaRecord(
                    uriString = uri,
                    displayName = displayName,
                    mimeType = mimeType,
                    relativePath = "Movies/ProphecyVerse/"
                )
            )
        }

        override fun openOutputStream(record: PendingMediaRecord): OutputStream =
            buffers[record.uriString] ?: ByteArrayOutputStream()

        override fun commitPendingVideo(record: PendingMediaRecord, writtenBytes: Long): Result<CommittedMediaRecord> {
            pendingSet.remove(record.uriString)
            if (failCommitCount > 0) {
                failCommitCount--
                return Result.failure(IOException("Simulated MediaStore commit error"))
            }
            committedUris.add(record.uriString)
            return Result.success(
                CommittedMediaRecord(
                    uriString = record.uriString,
                    relativePath = record.relativePath,
                    byteSize = writtenBytes,
                    mimeType = record.mimeType,
                    filePathOrNull = null
                )
            )
        }

        override fun cleanupPendingVideo(record: PendingMediaRecord) {
            pendingSet.remove(record.uriString)
            buffers.remove(record.uriString)
        }

        override fun deleteCommittedVideo(uriString: String?, filePath: String?): Boolean {
            return uriString != null && committedUris.remove(uriString)
        }

        override fun isVideoReadable(uriString: String?, filePath: String?): Boolean =
            uriString != null && committedUris.contains(uriString)
    }

    private class InMemoryMediaStoreProvider(private val backingDir: File) : ContentProvider() {
        private val seq = AtomicInteger(1)
        private val records = ConcurrentHashMap<String, MutableMap<String, Any?>>()
        private val files = ConcurrentHashMap<String, File>()

        fun totalCount(): Int = records.size
        fun visibleVideoCount(): Int = records.values.count { (it[MediaStore.Video.Media.IS_PENDING] as? Int ?: 1) == 0 }

        override fun onCreate(): Boolean = true

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val id = seq.incrementAndGet()
            val itemUri = Uri.withAppendedPath(uri, id.toString())
            val map = ConcurrentHashMap<String, Any?>()
            values?.keySet()?.forEach { k -> map[k] = values.get(k) }
            records[itemUri.toString()] = map
            files[itemUri.toString()] = File(backingDir, "ms_$id.mp4").apply { createNewFile() }
            return itemUri
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            val map = records[uri.toString()] ?: return 0
            values?.keySet()?.forEach { k -> map[k] = values.get(k) }
            return 1
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val removed = records.remove(uri.toString())
            files.remove(uri.toString())?.delete()
            return if (removed != null) 1 else 0
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = projection ?: arrayOf(
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.RELATIVE_PATH,
                MediaStore.Video.Media.IS_PENDING
            )
            val cursor = MatrixCursor(cols)
            val single = records[uri.toString()]
            val targetRows = if (single != null) listOf(single) else records.values.toList()
            for (rowMap in targetRows) {
                cursor.addRow(cols.map { col -> rowMap[col] }.toTypedArray())
            }
            return cursor
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            val file = files[uri.toString()] ?: return null
            val pfdMode = if (mode.contains("w")) {
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
            } else {
                ParcelFileDescriptor.MODE_READ_ONLY
            }
            return ParcelFileDescriptor.open(file, pfdMode)
        }

        override fun getType(uri: Uri): String =
            records[uri.toString()]?.get(MediaStore.Video.Media.MIME_TYPE)?.toString() ?: "video/mp4"
    }
}
