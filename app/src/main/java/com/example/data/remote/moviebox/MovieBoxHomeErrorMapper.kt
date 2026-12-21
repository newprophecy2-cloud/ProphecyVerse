package com.example.data.remote.moviebox

import kotlinx.coroutines.TimeoutCancellationException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

data class MovieBoxHomeError(
    val message: String,
    val debugCode: String,
    val statusCode: Int? = null
)

data class MovieBoxTabOutcome(
    val tabId: String,
    val label: String,
    val items: List<MovieBoxCatalogItem> = emptyList(),
    val isEmptySuccess: Boolean = false,
    val error: MovieBoxHomeError? = null
) {
    val isSuccess: Boolean get() = error == null
}

data class MovieBoxHomeTabsResult(
    val tabs: Map<String, MovieBoxTabOutcome>
) {
    val orderedTabs: List<MovieBoxTabOutcome>
        get() = listOf("0", "1", "2").mapNotNull { tabs[it] }

    val succeededTabs: List<MovieBoxTabOutcome>
        get() = orderedTabs.filter { it.error == null }

    val failedTabs: List<MovieBoxTabOutcome>
        get() = orderedTabs.filter { it.error != null }

    val allFailed: Boolean
        get() = tabs.isNotEmpty() && failedTabs.size == tabs.size

    val allEmptySuccess: Boolean
        get() = tabs.isNotEmpty() && failedTabs.isEmpty() && orderedTabs.all { it.items.isEmpty() }

    val mergedItems: List<MovieBoxCatalogItem>
        get() {
            val seen = HashSet<String>()
            val merged = ArrayList<MovieBoxCatalogItem>()
            for (tab in orderedTabs) {
                if (tab.error != null) continue
                for (item in tab.items) {
                    if (seen.add(item.subjectId)) {
                        merged.add(item)
                    }
                }
            }
            return merged
        }
}

object MovieBoxHomeErrorMapper {

    fun tabLabel(tabId: String): String = when (tabId) {
        "0" -> "Home Tab 0 (Featured)"
        "1" -> "Home Tab 1 (Catalog)"
        "2" -> "Home Tab 2 (More)"
        else -> "Home Tab $tabId"
    }

    fun mapHttpStatus(statusCode: Int): MovieBoxHomeError = when (statusCode) {
        401 -> MovieBoxHomeError("Authentication required.", "HTTP_401", 401)
        403 -> MovieBoxHomeError("Access forbidden.", "HTTP_403", 403)
        404 -> MovieBoxHomeError("Requested resource not found.", "HTTP_404", 404)
        429 -> MovieBoxHomeError("Too many requests. Try again later.", "HTTP_429", 429)
        in 500..599 -> MovieBoxHomeError("Content temporarily unavailable. Please try again.", "HTTP_$statusCode", statusCode)
        else -> MovieBoxHomeError("Unable to load content (HTTP $statusCode).", "HTTP_$statusCode", statusCode)
    }

    fun mapException(throwable: Throwable, hasInternet: Boolean = true): MovieBoxHomeError {
        if (throwable is MovieBoxScraperException.ApiStatus) {
            return mapHttpStatus(throwable.statusCode)
        }

        val chain = generateSequence(throwable) { it.cause }.take(6).toList()

        // 1. Offline / No Internet
        if (!hasInternet) {
            return MovieBoxHomeError("Check your internet connection.", "NO_INTERNET")
        }

        // 2. TLS / SSL failures
        if (chain.any {
                it is SSLHandshakeException ||
                    it is SSLException ||
                    it is CertPathValidatorException ||
                    it is CertificateException
            }
        ) {
            return MovieBoxHomeError("Secure connection failed.", "TLS_ERROR")
        }

        // 3. DNS failures
        if (chain.any { it is UnknownHostException }) {
            return MovieBoxHomeError("Unable to resolve server address.", "DNS_ERROR")
        }

        // 4. Connection / Read timeouts
        if (chain.any {
                it is SocketTimeoutException ||
                    it is TimeoutCancellationException ||
                    (it is InterruptedIOException && (it.message?.contains("timeout", ignoreCase = true) == true))
            }
        ) {
            return MovieBoxHomeError("Connection timed out.", "TIMEOUT")
        }

        // 5. Connect / Route failures
        if (chain.any { it is ConnectException || it is NoRouteToHostException }) {
            return MovieBoxHomeError("Check your internet connection.", "NO_INTERNET")
        }

        val combinedMsg = chain.mapNotNull { it.message }.joinToString(" | ")
        val lower = combinedMsg.lowercase()
        return when {
            "unable to resolve host" in lower || "unknownhost" in lower || "nxdomain" in lower || "dns" in lower ->
                MovieBoxHomeError("Unable to resolve server address.", "DNS_ERROR")
            "ssl" in lower || "tls" in lower || "handshake" in lower || "certificate" in lower ->
                MovieBoxHomeError("Secure connection failed.", "TLS_ERROR")
            "timed out" in lower || "timeout" in lower ->
                MovieBoxHomeError("Connection timed out.", "TIMEOUT")
            "401" in lower && "http" in lower -> mapHttpStatus(401)
            "403" in lower && "http" in lower -> mapHttpStatus(403)
            "404" in lower && "http" in lower -> mapHttpStatus(404)
            "429" in lower && "http" in lower -> mapHttpStatus(429)
            throwable is MovieBoxScraperException.MissingToken ->
                MovieBoxHomeError("Authentication required.", "MISSING_TOKEN", 401)
            throwable is MovieBoxScraperException.ParseError ->
                MovieBoxHomeError("Unable to load content details.", "PARSE_ERROR")
            throwable is MovieBoxScraperException.HostsExhausted ->
                MovieBoxHomeError("Content temporarily unavailable. Please try again.", "HOSTS_EXHAUSTED", 503)
            else -> {
                val safeClass = (throwable::class.simpleName ?: "ERROR")
                    .replace(Regex("[^A-Za-z0-9_]"), "_")
                    .uppercase()
                    .take(32)
                MovieBoxHomeError("Content temporarily unavailable. Please try again.", safeClass)
            }
        }
    }
}
