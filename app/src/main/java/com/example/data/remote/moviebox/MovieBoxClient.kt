package com.example.data.remote.moviebox

import com.example.core.network.BackendConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class MovieBoxScraperException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause) {
    class Network(message: String, cause: Throwable? = null) : MovieBoxScraperException(message, cause)
    class ApiStatus(val statusCode: Int) : MovieBoxScraperException("API error status: $statusCode")
    class HostsExhausted : MovieBoxScraperException("All streaming hosts exhausted")
    class ParseError(message: String, cause: Throwable? = null) : MovieBoxScraperException(message, cause)
    class MissingToken : MovieBoxScraperException("Missing expected streaming session token")
}

/**
 * Worker-First MovieBox BFF client.
 * Routes all catalog, search, detail, season, resource, playback, and caption requests
 * exclusively through the Prophecy Verse Cloudflare Worker gateway (`/v1/mb/...`).
 * Upstream MovieBox hosts, visitor sessions, and signing secrets reside strictly server-side.
 */
class MovieBoxClient(
    private val httpClient: OkHttpClient,
    @Suppress("UNUSED_PARAMETER")
    private val sessionStore: MovieBoxSessionStore = MovieBoxSessionStore(),
    private val hostPool: List<String> = BackendConfig.HOST_POOL
) {
    val userAgent: String = "ProphecyVerse/${com.example.BuildConfig.VERSION_NAME} (Android)"

    private val moshi: Moshi = Moshi.Builder().build()
    private val anyAdapter = moshi.adapter(Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    suspend fun get(pathAndQuery: String): Map<String, Any?> =
        request("GET", pathAndQuery, null)

    suspend fun post(pathAndQuery: String, bodyMap: Map<String, Any?>): Map<String, Any?> {
        val bodyStr = mapAdapter.toJson(bodyMap)
        return request("POST", pathAndQuery, bodyStr)
    }

    private suspend fun request(
        method: String,
        pathAndQuery: String,
        body: String?
    ): Map<String, Any?> {
        if (hostPool.isEmpty()) throw MovieBoxScraperException.HostsExhausted()
        val isGet = method.equals("GET", ignoreCase = true)
        var lastStatus: Int? = null
        var lastError: Exception? = null

        for (rawBase in hostPool) {
            val base = rawBase.trimEnd('/')
            val url = "$base$pathAndQuery"
            val shortPath = pathAndQuery.substringBefore('?')
            val maxAttempts = 2

            for (attempt in 1..maxAttempts) {
                if (attempt > 1) delay(250L * (1 shl (attempt - 2)))

                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")

                if (!isGet) {
                    val payloadBytes = (body ?: "{}").toByteArray(StandardCharsets.UTF_8)
                    reqBuilder.post(payloadBytes.toRequestBody(JSON_MEDIA_TYPE))
                } else {
                    reqBuilder.get()
                }

                val t0 = android.os.SystemClock.elapsedRealtime()
                try {
                    val respResult = executeCall(httpClient.newCall(reqBuilder.build()))
                    val elapsedMs = android.os.SystemClock.elapsedRealtime() - t0
                    val status = respResult.code

                    if (status in RETRY_STATUS_CODES) {
                        lastStatus = status
                        safeLogW("mb_http host=$base path=$shortPath status=$status attempt=$attempt elapsedMs=$elapsedMs")
                        if (attempt < maxAttempts) continue
                        break
                    }

                    if (status == 403 && !isWorkerAuthRejection(respResult)) {
                        lastStatus = status
                        safeLogW("mb_edge host=$base path=$shortPath status=403 attempt=$attempt elapsedMs=$elapsedMs")
                        break
                    }

                    if (status !in 200..299) {
                        safeLogW("mb_http host=$base path=$shortPath status=$status attempt=$attempt elapsedMs=$elapsedMs")
                        throw MovieBoxScraperException.ApiStatus(status)
                    }

                    return parsePayload(respResult.bodyText)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (apiErr: MovieBoxScraperException.ApiStatus) {
                    throw apiErr
                } catch (e: Exception) {
                    val elapsedMs = android.os.SystemClock.elapsedRealtime() - t0
                    lastError = e
                    safeLogW("mb_net host=$base path=$shortPath err=${e::class.simpleName}:${e.message} attempt=$attempt elapsedMs=$elapsedMs")
                    if (attempt < maxAttempts) continue
                }
            }
        }

        if (lastStatus != null) {
            throw MovieBoxScraperException.ApiStatus(lastStatus)
        }
        val detail = lastError?.let { "${it::class.simpleName}: ${it.message}" } ?: "Worker gateway unreachable"
        throw MovieBoxScraperException.Network(detail, lastError)
    }

    private fun isWorkerAuthRejection(resp: RawHttpResponse): Boolean {
        val ct = resp.headers["Content-Type"].orEmpty()
        if (!ct.contains("application/json", ignoreCase = true)) return false
        val body = resp.bodyText
        return body.contains("ATTESTATION_FAILED", ignoreCase = true) ||
            body.contains("INVALID_TOKEN", ignoreCase = true) ||
            body.contains("AUTH_REQUIRED", ignoreCase = true) ||
            body.contains("SCOPE_FORBIDDEN", ignoreCase = true) ||
            body.contains("TOKEN_REVOKED", ignoreCase = true)
    }

    private data class RawHttpResponse(
        val code: Int,
        val headers: Headers,
        val bodyText: String
    )

    private suspend fun executeCall(call: Call): RawHttpResponse =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(MovieBoxScraperException.Network(e.message ?: "Network failure", e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        if (cont.isActive) {
                            cont.resume(RawHttpResponse(resp.code, resp.headers, text))
                        }
                    }
                }
            })
        }

    @Suppress("UNCHECKED_CAST")
    private fun parsePayload(rawText: String): Map<String, Any?> {
        val parsed = try {
            anyAdapter.fromJson(rawText)
        } catch (e: Exception) {
            throw MovieBoxScraperException.ParseError("Invalid JSON from Worker gateway", e)
        } ?: throw MovieBoxScraperException.ParseError("Empty JSON from Worker gateway")

        if (parsed is Map<*, *>) {
            val root = parsed as Map<String, Any?>
            val codeVal = (root["code"] as? Number)?.toInt()
            if (codeVal != null && codeVal != 0) {
                val msg = root["message"]?.toString().orEmpty()
                safeLogW("API code=$codeVal msg=$msg")
            }
            val data = root["data"]
            if (data is Map<*, *>) {
                return data as Map<String, Any?>
            }
            return root
        }
        throw MovieBoxScraperException.ParseError("Unexpected JSON root type")
    }

    suspend fun getHomeTabOperating(tabId: Int = 0, page: Int = 1, perPage: Int = 12): Map<String, Any?> {
        val path = "/wefeed-mobile-bff/tab-operating?tabId=$tabId&page=$page&perPage=$perPage&version=1"
        return get(path)
    }

    suspend fun getHomepage(tabId: String = "0", page: Int = 1, perPage: Int = 12): Map<String, Any?> {
        val path = "/wefeed-mobile-bff/tab-operating?tabId=${encodeQuery(tabId)}&page=$page&perPage=$perPage&version=1"
        return get(path)
    }

    suspend fun search(keyword: String, page: Int = 1, perPage: Int = 20, subjectType: Int = 0): Map<String, Any?> {
        return post(
            "/wefeed-mobile-bff/subject-api/search/v2",
            mapOf(
                "keyword" to keyword,
                "page" to page,
                "perPage" to perPage,
                "subjectType" to subjectType
            )
        )
    }

    suspend fun getSubjectDetails(subjectId: String): Map<String, Any?> {
        val path = "/wefeed-mobile-bff/subject-api/get?subjectId=${encodeQuery(subjectId)}"
        return get(path)
    }

    suspend fun getDetails(subjectId: String): Map<String, Any?> {
        val details = getSubjectDetails(subjectId)
        val seasons = if (!details.containsKey("seasons")) {
            runCatching { getSeasons(subjectId) }.getOrNull()
        } else {
            null
        }
        return if (seasons != null) {
            val merged = LinkedHashMap<String, Any?>(details.size + 1)
            merged.putAll(details)
            merged["seasons"] = seasons
            merged
        } else {
            details
        }
    }

    suspend fun getSeasons(subjectId: String): Map<String, Any?> {
        val path = "/wefeed-mobile-bff/subject-api/season-info?subjectId=${encodeQuery(subjectId)}"
        return get(path)
    }

    suspend fun getPlayInfo(subjectId: String, season: Int, episode: Int): Map<String, Any?> {
        val encodedId = encodeQuery(subjectId)
        val path = if (season == 0 && episode == 0) {
            "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$encodedId&se=0&ep=0&all=1&startPosition=1&endPosition=1&pagerMode=2&epFrom=0&epTo=0&isVip=true"
        } else {
            "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId=$encodedId&se=$season&ep=$episode&all=1&startPosition=1&endPosition=1&pagerMode=2&epFrom=$episode&epTo=$episode&isVip=true"
        }
        return get(path)
    }

    suspend fun getPlayInfoV1(subjectId: String, season: Int, episode: Int): Map<String, Any?> {
        val encodedId = encodeQuery(subjectId)
        val path = if (season == 0 && episode == 0) {
            "/wefeed-mobile-bff/subject-api/play-info?subjectId=$encodedId&se=0&ep=0"
        } else {
            "/wefeed-mobile-bff/subject-api/play-info?subjectId=$encodedId&se=$season&ep=$episode"
        }
        return get(path)
    }

    suspend fun getEpisodeResources(
        subjectId: String,
        season: Int,
        episode: Int,
        resolution: Int = 0
    ): Map<String, Any?> = getResources(subjectId, season, episode, resolution = resolution)

    suspend fun getResources(
        subjectId: String,
        season: Int,
        episode: Int,
        resolution: Int = 0,
        all: Boolean = true
    ): Map<String, Any?> {
        val encodedId = encodeQuery(subjectId)
        val allParam = if (all) 1 else 0
        val path = if (season == 0 && episode == 0) {
            "/wefeed-mobile-bff/subject-api/resource/v2?subjectId=$encodedId&se=0&ep=0&all=$allParam&startPosition=1&endPosition=1&pagerMode=2&resolution=$resolution&epFrom=0&epTo=0&isVip=true"
        } else {
            "/wefeed-mobile-bff/subject-api/resource/v2?subjectId=$encodedId&se=$season&ep=$episode&all=0&startPosition=1&endPosition=1&pagerMode=2&resolution=$resolution&se=$season&epFrom=$episode&epTo=$episode&isVip=true"
        }
        return get(path)
    }

    suspend fun getResourcesV1(
        subjectId: String,
        season: Int,
        episode: Int,
        resolution: Int = 0,
        page: Int = 1
    ): Map<String, Any?> {
        val encodedId = encodeQuery(subjectId)
        val resParam = if (resolution > 0) "&resolution=$resolution" else ""
        val path = if (season == 0 && episode == 0) {
            "/wefeed-mobile-bff/subject-api/resource?subjectId=$encodedId&page=$page&perPage=20$resParam"
        } else {
            "/wefeed-mobile-bff/subject-api/resource?subjectId=$encodedId&se=$season&ep=$episode&page=$page&perPage=20$resParam"
        }
        return get(path)
    }

    suspend fun getResourcesFallback(
        subjectId: String,
        season: Int,
        episode: Int,
        resolution: Int = 0,
        page: Int = 1
    ): Map<String, Any?> = getResourcesV1(subjectId, season, episode, resolution, page)

    suspend fun getResourcePosition(
        subjectId: String,
        resourceId: String,
        originUrl: String
    ): Map<String, Any?> {
        val path = buildString {
            append("/wefeed-mobile-bff/subject-api/resource-position/v2?")
            append("subjectId=").append(encodeQuery(subjectId))
            append("&resourceId=").append(encodeQuery(resourceId))
            append("&origin=").append(encodeQuery(originUrl))
        }
        return get(path)
    }

    suspend fun getResourcePosition(
        subjectId: String,
        season: Int,
        episode: Int,
        failedUrl: String
    ): Map<String, Any?> {
        val path = buildString {
            append("/wefeed-mobile-bff/subject-api/resource-position/v2?")
            append("subjectId=").append(encodeQuery(subjectId))
            append("&se=").append(season)
            append("&ep=").append(episode)
            append("&failUrl=").append(encodeQuery(failedUrl))
            append("&failCode=404&resourceNum=0&isVip=true")
        }
        return get(path)
    }

    suspend fun getExtCaptions(subjectId: String, resourceId: String): Map<String, Any?> {
        val path = "/wefeed-mobile-bff/subject-api/get-ext-captions?subjectId=${encodeQuery(subjectId)}&resourceId=${encodeQuery(resourceId)}"
        return get(path)
    }

    companion object {
        const val STREAM_REFERER: String = BackendConfig.STREAM_REFERER
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val RETRY_STATUS_CODES = setOf(429, 500, 502, 503, 504)

        private fun safeLogW(msg: String) {
            runCatching { android.util.Log.w("MovieBoxClient", msg) }
        }

        fun encodeQuery(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())

        fun extractStringId(raw: Any?): String? = when (raw) {
            is String -> raw.trim().takeIf { it.isNotEmpty() }
            is Number -> raw.toLong().toString()
            else -> null
        }
    }
}
