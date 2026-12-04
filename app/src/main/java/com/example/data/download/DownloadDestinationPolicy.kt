package com.example.data.download

import com.example.data.membership.MembershipEntitlement
import com.example.data.membership.MembershipTier
import java.util.Locale

/**
 * Authoritative download destination policy (Section 4.3).
 *
 * NORMAL -> Existing APK Internal Storage
 * PREMIUM -> Existing APK Internal Storage
 * NP_VIP (active, authoritative, non-expired, non-revoked) -> Public Mobile Storage (`Movies/ProphecyVerse/`)
 * Expired/Revoked/Unverified NP-VIP -> Existing APK Internal Storage
 */
object DownloadDestinationPolicy {
    fun resolveDestination(
        entitlement: MembershipEntitlement?,
        nowMs: Long = System.currentTimeMillis()
    ): DownloadDestination {
        if (entitlement == null) return DownloadDestination.INTERNAL_APP_STORAGE
        return if (entitlement.effectiveTier(nowMs) == MembershipTier.NP_VIP &&
            entitlement.canUseNpVipPublicDownload(nowMs)
        ) {
            DownloadDestination.PUBLIC_MEDIA_STORAGE
        } else {
            DownloadDestination.INTERNAL_APP_STORAGE
        }
    }

    fun resolveVideoMimeType(contentTypeHeader: String?, url: String): String {
        val header = contentTypeHeader.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        if (header.startsWith("video/") && !header.contains("mpegurl") && !header.contains("dash")) {
            return when (header) {
                "video/mkv" -> "video/x-matroska"
                else -> header
            }
        }
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            cleanPath.endsWith(".mkv") -> "video/x-matroska"
            cleanPath.endsWith(".webm") -> "video/webm"
            cleanPath.endsWith(".mov") -> "video/quicktime"
            else -> "video/mp4"
        }
    }

    fun extensionForMimeType(mimeType: String): String = when (mimeType.lowercase(Locale.ROOT)) {
        "video/x-matroska" -> "mkv"
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        else -> "mp4"
    }

    fun buildPublicDisplayName(
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        quality: String?,
        isMovie: Boolean,
        mimeType: String
    ): String {
        val safeTitle = animeTitle
            .replace(Regex("[^a-zA-Z0-9\\s_-]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .take(48)
            .ifBlank { "ProphecyVerse_Video" }
        val qTag = quality?.replace(Regex("[^a-zA-Z0-9]"), "")?.takeIf { it.isNotBlank() }
        val ext = extensionForMimeType(mimeType)
        val epTag = if (isMovie) "Movie" else "S${seasonNumber.coerceAtLeast(1)}E${episodeNumber.coerceAtLeast(1)}"
        return if (qTag != null) {
            "${safeTitle}_${epTag}_${qTag}.$ext"
        } else {
            "${safeTitle}_${epTag}.$ext"
        }
    }
}
