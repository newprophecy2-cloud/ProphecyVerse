package com.example.data.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

data class PendingMediaRecord(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val relativePath: String,
    val legacyTempFilePath: String? = null,
    val legacyFinalFilePath: String? = null
)

data class CommittedMediaRecord(
    val uriString: String,
    val relativePath: String,
    val byteSize: Long,
    val mimeType: String,
    val filePathOrNull: String? = null
)

interface PublicVideoStorageWriter {
    fun createPendingVideo(displayName: String, mimeType: String): Result<PendingMediaRecord>
    fun openOutputStream(record: PendingMediaRecord): OutputStream
    fun commitPendingVideo(record: PendingMediaRecord, writtenBytes: Long): Result<CommittedMediaRecord>
    fun cleanupPendingVideo(record: PendingMediaRecord)
    fun deleteCommittedVideo(uriString: String?, filePath: String?): Boolean
    fun isVideoReadable(uriString: String?, filePath: String?): Boolean
}

/**
 * Saves NP-VIP authorized videos directly into Android public media storage (`Movies/ProphecyVerse/`)
 * via Scoped Storage MediaStore (API 29+) or public Movies directory (API 24-28 with WRITE_EXTERNAL_STORAGE).
 *
 * Uses zero MANAGE_EXTERNAL_STORAGE permission and leaves no incomplete visible MediaStore record on failure/cancel.
 */
class AndroidMediaStoreVideoWriter(private val context: Context) : PublicVideoStorageWriter {

    override fun createPendingVideo(displayName: String, mimeType: String): Result<PendingMediaRecord> {
        return runCatching {
            val cleanName = displayName.trim().ifBlank { "ProphecyVerse_Video.mp4" }
            val cleanMime = mimeType.ifBlank { "video/mp4" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, cleanName)
                    put(MediaStore.Video.Media.MIME_TYPE, cleanMime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, DownloadUiStatus.PUBLIC_MOVIES_RELATIVE_PATH)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                    ?: throw IOException("MediaStore failed to allocate a video record in Movies/ProphecyVerse/")
                PendingMediaRecord(
                    uriString = uri.toString(),
                    displayName = cleanName,
                    mimeType = cleanMime,
                    relativePath = DownloadUiStatus.PUBLIC_MOVIES_RELATIVE_PATH
                )
            } else {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    throw SecurityException("Storage permission is required on Android 9 and lower to save to Movies/ProphecyVerse/")
                }
                @Suppress("DEPRECATION")
                val moviesRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                val dir = File(moviesRoot, "ProphecyVerse").apply { if (!exists()) mkdirs() }
                val finalFile = uniqueFile(dir, cleanName)
                val tempFile = File(dir, "${finalFile.name}.part")
                PendingMediaRecord(
                    uriString = Uri.fromFile(finalFile).toString(),
                    displayName = finalFile.name,
                    mimeType = cleanMime,
                    relativePath = DownloadUiStatus.PUBLIC_MOVIES_RELATIVE_PATH,
                    legacyTempFilePath = tempFile.absolutePath,
                    legacyFinalFilePath = finalFile.absolutePath
                )
            }
        }
    }

    override fun openOutputStream(record: PendingMediaRecord): OutputStream {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = Uri.parse(record.uriString)
            context.contentResolver.openOutputStream(uri)
                ?: throw IOException("Unable to open MediaStore output stream for $uri")
        } else {
            val tempPath = record.legacyTempFilePath
                ?: throw IOException("Missing legacy temp file path")
            FileOutputStream(File(tempPath))
        }
    }

    override fun commitPendingVideo(record: PendingMediaRecord, writtenBytes: Long): Result<CommittedMediaRecord> {
        if (writtenBytes <= 0L) {
            cleanupPendingVideo(record)
            return Result.failure(IOException("Downloaded video stream is empty"))
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = Uri.parse(record.uriString)
                val resolver = context.contentResolver
                val updateValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                    put(MediaStore.Video.Media.SIZE, writtenBytes)
                }
                val updated = resolver.update(uri, updateValues, null, null)
                if (updated <= 0) {
                    throw IOException("MediaStore failed to publish completed video record")
                }
                if (!isVideoReadable(record.uriString, null)) {
                    throw IOException("Committed MediaStore video could not be verified as readable")
                }
                CommittedMediaRecord(
                    uriString = record.uriString,
                    relativePath = record.relativePath,
                    byteSize = writtenBytes,
                    mimeType = record.mimeType,
                    filePathOrNull = null
                )
            } else {
                val tempFile = record.legacyTempFilePath?.let { File(it) }
                    ?: throw IOException("Missing legacy temp file")
                val finalFile = record.legacyFinalFilePath?.let { File(it) }
                    ?: throw IOException("Missing legacy final file")
                if (!tempFile.exists() || tempFile.length() <= 0L) {
                    throw IOException("Downloaded video file is missing or empty")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!tempFile.renameTo(finalFile) || !finalFile.exists() || finalFile.length() <= 0L) {
                    throw IOException("Failed to finalize video file in Movies/ProphecyVerse/")
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(finalFile.absolutePath),
                    arrayOf(record.mimeType),
                    null
                )
                CommittedMediaRecord(
                    uriString = Uri.fromFile(finalFile).toString(),
                    relativePath = record.relativePath,
                    byteSize = finalFile.length(),
                    mimeType = record.mimeType,
                    filePathOrNull = finalFile.absolutePath
                )
            }
        }.onFailure {
            cleanupPendingVideo(record)
        }
    }

    override fun cleanupPendingVideo(record: PendingMediaRecord) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.delete(Uri.parse(record.uriString), null, null)
            }
        } else {
            runCatching { record.legacyTempFilePath?.let { File(it).delete() } }
        }
    }

    override fun deleteCommittedVideo(uriString: String?, filePath: String?): Boolean {
        var deleted = false
        if (!uriString.isNullOrBlank() && uriString.startsWith("content://")) {
            deleted = runCatching {
                context.contentResolver.delete(Uri.parse(uriString), null, null) > 0
            }.getOrDefault(false)
        }
        if (!filePath.isNullOrBlank()) {
            val f = File(filePath)
            if (f.exists() && f.delete()) deleted = true
        }
        return deleted
    }

    override fun isVideoReadable(uriString: String?, filePath: String?): Boolean {
        if (!uriString.isNullOrBlank() && uriString.startsWith("content://")) {
            val ok = runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(uriString), "r")?.use { afd ->
                    afd.length > 0L || afd.parcelFileDescriptor != null
                } ?: false
            }.getOrDefault(false)
            if (ok) return true
        }
        if (!filePath.isNullOrBlank()) {
            val f = File(filePath)
            if (f.exists() && f.length() > 0L) return true
        }
        return false
    }

    companion object {
        private fun uniqueFile(dir: File, desiredName: String): File {
            val initial = File(dir, desiredName)
            if (!initial.exists()) return initial
            val dot = desiredName.lastIndexOf('.')
            val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
            val ext = if (dot > 0) desiredName.substring(dot) else ""
            for (idx in 1..999) {
                val candidate = File(dir, "${base}_$idx$ext")
                if (!candidate.exists()) return candidate
            }
            return File(dir, "${base}_${System.currentTimeMillis()}$ext")
        }

        fun saveGalleryImageToPublicPictures(
            context: Context,
            title: String,
            mimeType: String,
            bytes: ByteArray
        ): Result<String> = runCatching {
            if (bytes.isEmpty()) throw IOException("Empty gallery image payload")
            val safeTitle = title.replace(Regex("[^a-zA-Z0-9\\s_-]"), "")
                .trim()
                .replace(Regex("\\s+"), "_")
                .take(48)
                .ifBlank { "ProphecyVerse_Art" }
            val ext = when {
                mimeType.contains("png", ignoreCase = true) -> "png"
                mimeType.contains("webp", ignoreCase = true) -> "webp"
                else -> "jpg"
            }
            val displayName = "${safeTitle}_${System.currentTimeMillis()}.$ext"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, DownloadUiStatus.PUBLIC_PICTURES_RELATIVE_PATH)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                    ?: throw IOException("MediaStore could not create image record")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IOException("Could not open MediaStore image output stream")
                    val done = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, done, null, null)
                    uri.toString()
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    throw SecurityException("Storage permission is required on Android 9 and lower to save to Pictures/ProphecyVerse/")
                }
                @Suppress("DEPRECATION")
                val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val dir = File(root, "ProphecyVerse").apply { if (!exists()) mkdirs() }
                val file = File(dir, displayName)
                FileOutputStream(file).use { it.write(bytes) }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
                Uri.fromFile(file).toString()
            }
        }
    }
}
