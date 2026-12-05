package com.example.core.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object BackendConfig {
    val HOST_POOL: List<String> = listOf(
        "https://apiv1.prophecyverse.tech/v1/mb",
        "https://prophecyverse.tech/v1/mb",
        "https://prophecy-verse-cloud-api.newprophecy4.workers.dev/v1/mb"
    )
    const val BASE_URL: String = "https://apiv1.prophecyverse.tech/v1/mb/"
    const val HOST: String = "apiv1.prophecyverse.tech"
    const val STREAM_REFERER: String = "https://sportslive.wine"
}

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>

    data class Failure(
        val code: String?,
        val message: String,
        val retryable: Boolean,
        val httpStatus: Int?
    ) : ApiResult<Nothing>
}

@JsonClass(generateAdapter = true)
data class V3ErrorBody(
    @Json(name = "status") val status: String? = null,
    @Json(name = "error") val error: String? = null,
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String? = null
)

object V3ErrorMapper {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(V3ErrorBody::class.java)

    fun parseFailure(httpStatus: Int?, rawErrorBody: String?, fallbackMessage: String): ApiResult.Failure {
        val parsed = rawErrorBody?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { adapter.fromJson(raw) }.getOrNull()
        }
        val code = parsed?.code ?: parsed?.error
        val message = parsed?.message?.takeIf { it.isNotBlank() } ?: fallbackMessage
        val retryable = when (httpStatus) {
            408, 429, 500, 502, 503, 504 -> true
            400, 401, 403, 404 -> false
            null -> true
            else -> httpStatus >= 500
        }
        return ApiResult.Failure(
            code = code,
            message = message,
            retryable = retryable,
            httpStatus = httpStatus
        )
    }

    fun userFriendlyMessage(failure: ApiResult.Failure): String = when {
        failure.code == "SESSION_REQUIRED" || failure.code == "SESSION_INVALID" || failure.code == "SESSION_EXPIRED" ->
            "Your browsing session expired. Refreshing results..."
        failure.httpStatus == 403 || failure.code == "ACCESS_DENIED" ->
            "Source access was denied by the upstream provider (HTTP 403)."
        failure.httpStatus == 404 || failure.code == "NOT_FOUND" || failure.code == "EPISODE_NOT_FOUND" ->
            "This title or episode is not available on MovieBox."
        failure.httpStatus == 429 ->
            "Too many requests right now. Please try again in a moment."
        failure.httpStatus != null && failure.httpStatus >= 500 ->
            "MovieBox provider is temporarily unavailable (HTTP ${failure.httpStatus})."
        failure.httpStatus == null ->
            "Network unavailable. Check your connection and retry."
        else -> failure.message
    }
}
