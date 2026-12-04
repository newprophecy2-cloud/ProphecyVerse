package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

object R2MediaUploader {
    sealed class UploadResult {
        data class Success(val url: String) : UploadResult()
        data class Error(val message: String) : UploadResult()
    }

    suspend fun uploadProfilePhoto(
        context: Context,
        imageUri: Uri
    ): UploadResult = withContext(Dispatchers.IO) {
        val jpegBytes = runCatching {
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                val rawBitmap = BitmapFactory.decodeStream(input) ?: return@runCatching null
                val maxSide = 512
                val scale = minOf(
                    maxSide.toFloat() / rawBitmap.width.coerceAtLeast(1),
                    maxSide.toFloat() / rawBitmap.height.coerceAtLeast(1),
                    1f
                )
                val targetW = (rawBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (rawBitmap.height * scale).toInt().coerceAtLeast(1)
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
                } else rawBitmap
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                if (scaled !== rawBitmap) scaled.recycle()
                rawBitmap.recycle()
                out.toByteArray()
            }
        }.getOrNull()

        if (jpegBytes == null || jpegBytes.isEmpty()) {
            return@withContext UploadResult.Error("Could not read selected image.")
        }

        val res = CloudflareApiClient.uploadProfilePhoto(context, jpegBytes)
        val url = res.optString("photoUrl").trim()
        if (res.optBoolean("ok", false) && url.isNotBlank()) {
            UploadResult.Success(url)
        } else {
            UploadResult.Error(res.optString("error", "R2 upload failed."))
        }
    }
}
