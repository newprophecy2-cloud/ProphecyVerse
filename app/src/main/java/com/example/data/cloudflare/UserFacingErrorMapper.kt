package com.example.data.cloudflare

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Maps network/HTTP/runtime errors into safe, user-friendly messages.
 * Never exposes raw Worker URLs, hostnames, tokens, or stack traces.
 */
object UserFacingErrorMapper {
    const val CONNECTING = "Connecting..."
    const val NO_INTERNET = "No Internet Connection"
    const val TIMEOUT = "Connection Timeout. Try Again."
    const val SERVICE_UNAVAILABLE = "Service Temporarily Unavailable"
    const val WAITING_FOR_CONNECTION = "Waiting for Connection..."
    const val SUCCESSFULLY_SYNCED = "Successfully Synced"
    const val SOMETHING_WENT_WRONG = "Something Went Wrong"

    private val SENSITIVE_PATTERN = Regex(
        """(https?://\S+|[a-zA-Z0-9.-]+\.workers\.dev\S*|Bearer\s+\S+|\b\d{1,3}(?:\.\d{1,3}){3}\b|Exception:|Throwable:)""",
        RegexOption.IGNORE_CASE
    )

    fun mapException(t: Throwable?): String {
        if (t == null) return SOMETHING_WENT_WRONG
        return when (t) {
            is UnknownHostException,
            is ConnectException,
            is NoRouteToHostException -> NO_INTERNET
            is SocketTimeoutException,
            is InterruptedIOException -> TIMEOUT
            is SSLException -> SERVICE_UNAVAILABLE
            else -> {
                val msg = t.message.orEmpty()
                when {
                    msg.contains("Unable to resolve host", ignoreCase = true) ||
                        msg.contains("Failed to connect", ignoreCase = true) ||
                        msg.contains("Network is unreachable", ignoreCase = true) ||
                        msg.contains("Software caused connection abort", ignoreCase = true) -> NO_INTERNET
                    msg.contains("timeout", ignoreCase = true) ||
                        msg.contains("timed out", ignoreCase = true) -> TIMEOUT
                    else -> SOMETHING_WENT_WRONG
                }
            }
        }
    }

    fun mapHttpError(code: Int, rawError: String? = null): String {
        if (code in 500..599 || code == 429) return SERVICE_UNAVAILABLE
        if (code == 408) return TIMEOUT
        return sanitizeMessage(rawError) ?: SOMETHING_WENT_WRONG
    }

    fun sanitizeMessage(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (SENSITIVE_PATTERN.containsMatchIn(trimmed)) {
            return when {
                trimmed.contains("timeout", ignoreCase = true) -> TIMEOUT
                trimmed.contains("resolve host", ignoreCase = true) ||
                    trimmed.contains("connect", ignoreCase = true) -> NO_INTERNET
                trimmed.contains("502") || trimmed.contains("503") || trimmed.contains("504") -> SERVICE_UNAVAILABLE
                else -> SOMETHING_WENT_WRONG
            }
        }
        return trimmed
    }
}
