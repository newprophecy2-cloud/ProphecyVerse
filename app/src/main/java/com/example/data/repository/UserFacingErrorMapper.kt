package com.example.data.repository

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Why a download failed — drives both user copy and retry/refresh decisions. */
enum class DownloadFailureKind {
    /** Signed URL expired or was rejected (401/403/404/410 mid-transfer): refresh the source. */
    SOURCE_EXPIRED,
    /** Connectivity loss / timeout / premature close: safe to resume from partial bytes. */
    NETWORK_INTERRUPTED,
    /** 429/5xx from CDN or origin: bounded retry with backoff. */
    SERVER_UNAVAILABLE,
    /** Local file verification failed (size mismatch, empty, finalize error). */
    VERIFICATION_FAILED,
    /** Not enough free space. */
    INSUFFICIENT_STORAGE,
    /** User cancelled. */
    CANCELLED,
    /** Anything else (genuine unavailability at resolution time, unknown). */
    UNKNOWN
}

/**
 * Converts internal/network failures to stable, non-technical user copy.
 *
 * Download-specific rule: a mid-transfer interruption must NEVER be reported as
 * "No playable source" — that copy is reserved for genuine resolution failure
 * (no source could be obtained at all, before any bytes were downloaded).
 */
object UserFacingErrorMapper {
    fun message(error: Throwable?, fallback: String = "Something went wrong. Please try again."): String {
        val chain = generateSequence(error) { it.cause }.toList()
        if (chain.any { it is SocketTimeoutException || it.message.orEmpty().contains("timeout", true) }) {
            return "Connection timed out. Please try again."
        }
        val text = chain.joinToString(" ") { it.message.orEmpty() }
        val isConnectivityError = chain.any { err ->
            err is UnknownHostException ||
                err is ConnectException ||
                err is NoRouteToHostException ||
                (err is IOException && (
                    err.message.orEmpty().contains("Unable to resolve host", ignoreCase = true) ||
                        err.message.orEmpty().contains("Failed to connect", ignoreCase = true) ||
                        err.message.orEmpty().contains("Network is unreachable", ignoreCase = true) ||
                        err.message.orEmpty().contains("Software caused connection abort", ignoreCase = true)
                    ))
        }
        if (isConnectivityError) return "No internet connection. Please check your network."
        if (text.contains("No streaming provider mapping", ignoreCase = true)) {
            return "This title could not be matched on streaming providers yet."
        }
        if (text.contains("Streaming episode record was not found", ignoreCase = true)) {
            return "This episode or movie is not yet available on streaming providers."
        }
        if (text.contains("backed off", ignoreCase = true)) {
            return "Provider is busy right now. Please tap Retry in a moment."
        }
        val code = Regex("\\b(400|401|403|404|408|409|429|500|502|503|504)\\b").find(text)?.value?.toIntOrNull()
        return when (code) {
            401, 403 -> "You are not authorized to access this content."
            404 -> "No playable source available right now."
            408, 429, 500, 502, 503, 504 -> "Service temporarily unavailable. Please try again later."
            400, 409 -> "This request could not be completed. Please try again."
            else -> fallback
        }
    }

    /**
     * Classifies a download failure. HTTP status codes are matched as whole tokens
     * (`HTTP 403`) so unrelated numbers in messages cannot misclassify the failure.
     */
    fun classify(error: Throwable?): DownloadFailureKind {
        if (error == null) return DownloadFailureKind.UNKNOWN
        val chain = generateSequence(error) { it.cause }.toList()
        val text = chain.joinToString(" ") { it.message.orEmpty() }
        val lower = text.lowercase()
        fun hasCode(code: Int) = Regex("\\bHTTP $code\\b").containsMatchIn(text) ||
            Regex("\\b$code\\b").containsMatchIn(text)
        return when {
            chain.any { it is kotlinx.coroutines.CancellationException } ||
                lower.contains("cancelled") || lower.contains("canceled") -> DownloadFailureKind.CANCELLED
            lower.contains("insufficient storage") || lower.contains("no space") ||
                lower.contains("enospc") -> DownloadFailureKind.INSUFFICIENT_STORAGE
            lower.contains("size mismatch") ||
                lower.contains("empty or unavailable") || lower.contains("failed to finalize") ||
                lower.contains("verification") -> DownloadFailureKind.VERIFICATION_FAILED
            hasCode(400) || hasCode(401) || hasCode(403) || hasCode(404) || hasCode(410) ||
                lower.contains("expired") -> DownloadFailureKind.SOURCE_EXPIRED
            hasCode(429) || hasCode(408) || hasCode(500) || hasCode(502) ||
                hasCode(503) || hasCode(504) -> DownloadFailureKind.SERVER_UNAVAILABLE
            chain.any { it is SocketTimeoutException || it is UnknownHostException ||
                it is ConnectException || it is NoRouteToHostException } ||
                lower.contains("incomplete download") ||
                lower.contains("timeout") || lower.contains("failed to connect") ||
                lower.contains("unable to resolve host") || lower.contains("network is unreachable") ||
                lower.contains("connection abort") || lower.contains("premature") ||
                lower.contains("unexpected end of stream") ||
                chain.any { it is IOException } -> DownloadFailureKind.NETWORK_INTERRUPTED
            else -> DownloadFailureKind.UNKNOWN
        }
    }

    /** User copy for a failed download. [hasPartialBytes] tailors the resume hint. */
    fun downloadMessage(error: Throwable?, hasPartialBytes: Boolean = false): String {
        val resumeHint = if (hasPartialBytes) "Your downloaded part is saved — tap Resume to continue." else "Please try again."
        return when (classify(error)) {
            DownloadFailureKind.SOURCE_EXPIRED ->
                "Video source expired. $resumeHint"
            DownloadFailureKind.NETWORK_INTERRUPTED ->
                "Network connection interrupted. $resumeHint"
            DownloadFailureKind.SERVER_UNAVAILABLE ->
                "Server temporarily unavailable. $resumeHint"
            DownloadFailureKind.VERIFICATION_FAILED ->
                "Download file verification failed. Please retry the download."
            DownloadFailureKind.INSUFFICIENT_STORAGE ->
                "Insufficient storage space on this device."
            DownloadFailureKind.CANCELLED ->
                "Download cancelled."
            DownloadFailureKind.UNKNOWN ->
                message(error, "Download interrupted. $resumeHint")
        }
    }
}
