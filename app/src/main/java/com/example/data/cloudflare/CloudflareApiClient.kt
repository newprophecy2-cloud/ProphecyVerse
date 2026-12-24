package com.example.data.cloudflare

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object CloudflareApiClient {
    const val BASE_URL = "https://apiv1.prophecyverse.tech"
    private val FALLBACK_BASE_URLS = listOf(
        "https://prophecy-verse-cloud-api.newprophecy4.workers.dev"
    )
    private const val PREFS_NAME = "pv_cf_auth_prefs"
    private const val KEY_TOKEN = "jwt_token"
    private const val KEY_UID = "uid"
    private const val KEY_EMAIL = "email"
    private const val KEY_IS_GUEST = "is_guest"
    private const val KEY_GUEST_UID = "guest_uid"
    private const val KEY_ATTESTED_TOKEN = "attested_access_token"
    private const val KEY_ATTESTED_REFRESH = "attested_refresh_token"
    private const val KEY_ATTESTED_EXP_MS = "attested_expires_at_ms"
    private const val KEY_ATTESTED_UID = "attested_uid"

    private val authMutex = Mutex()
    private val attestMutex = Mutex()
    @Volatile
    var onUnauthorizedListener: (() -> Unit)? = null

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(com.example.data.remote.NetworkModule.ipv4FirstDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun hasInternetCapability(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val net = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    suspend fun getPublic(path: String, context: Context? = null): JSONObject = withContext(Dispatchers.IO) {
        if (context != null && !hasInternetCapability(context)) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("offline", true)
                put("error", "No internet connection")
            }
        }
        val req = Request.Builder()
            .url("$BASE_URL$path")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        executeJson(req)
    }

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val JPEG_MEDIA = "image/jpeg".toMediaType()

    fun getToken(context: Context): String? = SecureTokenStore.readToken(context)

    fun getUid(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_UID, null)

    fun currentOwnerId(context: Context): String =
        getUid(context)?.takeIf { it.isNotBlank() } ?: "guest"

    fun getEmail(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_EMAIL, null)

    fun isGuest(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_IS_GUEST, true)

    fun saveSession(context: Context, uid: String, email: String?, isGuest: Boolean, token: String) {
        val prevUid = getUid(context)
        SecureTokenStore.saveToken(context, token)
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_UID, uid)
            .putBoolean(KEY_IS_GUEST, isGuest)
        if (!email.isNullOrBlank()) editor.putString(KEY_EMAIL, email) else editor.remove(KEY_EMAIL)
        if (isGuest) editor.putString(KEY_GUEST_UID, uid)
        editor.apply()
        if (prevUid != uid) {
            runCatching { com.example.data.membership.WatchTimeTracker.getInstance(context).onAccountChanged() }
        }
    }

    fun clearSession(context: Context) {
        SecureTokenStore.clearToken(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_UID)
            .remove(KEY_EMAIL)
            .remove(KEY_ATTESTED_TOKEN)
            .remove(KEY_ATTESTED_REFRESH)
            .remove(KEY_ATTESTED_EXP_MS)
            .remove(KEY_ATTESTED_UID)
            .putBoolean(KEY_IS_GUEST, true)
            .apply()
        runCatching { com.example.data.membership.WatchTimeTracker.getInstance(context).onAccountChanged() }
    }

    fun clearAttestedSession(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_ATTESTED_TOKEN)
            .remove(KEY_ATTESTED_EXP_MS)
            .apply()
    }

    suspend fun ensureAttestedSession(context: Context, forceRefresh: Boolean = false): String? {
        val uid = getUid(context) ?: run {
            ensureSession(context)
            getUid(context)
        }
        return attestMutex.withLock {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedToken = prefs.getString(KEY_ATTESTED_TOKEN, null)
            val cachedExp = prefs.getLong(KEY_ATTESTED_EXP_MS, 0L)
            val cachedUid = prefs.getString(KEY_ATTESTED_UID, null)
            val now = System.currentTimeMillis()
            if (!forceRefresh && !cachedToken.isNullOrBlank() && cachedUid == uid && now + 60_000L < cachedExp) {
                return@withLock cachedToken
            }

            // Try refresh token rotation first if UID matches
            val refreshTok = prefs.getString(KEY_ATTESTED_REFRESH, null)
            if (!refreshTok.isNullOrBlank() && cachedUid == uid) {
                val refRes = postRaw("/v1/auth/refresh", JSONObject().put("refreshToken", refreshTok), token = null)
                val nextAccess = refRes.optString("accessToken")
                val nextRefresh = refRes.optString("refreshToken")
                val expSec = refRes.optLong("expiresInSec", 21600L)
                if (refRes.optBoolean("ok", false) && nextAccess.isNotBlank()) {
                    prefs.edit()
                        .putString(KEY_ATTESTED_TOKEN, nextAccess)
                        .putString(KEY_ATTESTED_REFRESH, nextRefresh.ifBlank { refreshTok })
                        .putLong(KEY_ATTESTED_EXP_MS, now + expSec * 1000L)
                        .putString(KEY_ATTESTED_UID, uid)
                        .apply()
                    return@withLock nextAccess
                }
            }

            // Perform fresh challenge-response APK attestation
            val attRes = attestOfficialApkSession(context)
            val accessToken = attRes.optString("accessToken")
            val newRefresh = attRes.optString("refreshToken")
            val expSec = attRes.optLong("expiresInSec", 21600L)
            if (attRes.optBoolean("ok", false) && accessToken.isNotBlank()) {
                prefs.edit()
                    .putString(KEY_ATTESTED_TOKEN, accessToken)
                    .putString(KEY_ATTESTED_REFRESH, newRefresh)
                    .putLong(KEY_ATTESTED_EXP_MS, now + expSec * 1000L)
                    .putString(KEY_ATTESTED_UID, uid)
                    .apply()
                return@withLock accessToken
            }
            android.util.Log.w("PV_ATTEST", "ensureAttestedSession failed uid=$uid ok=${attRes.optBoolean("ok")} code=${attRes.optString("code")} err=${attRes.optString("error")} http=${attRes.optInt("_httpCode")}")
            null
        }
    }

    suspend fun ensureSession(context: Context): String? = authMutex.withLock {
        val existing = getToken(context)
        if (!existing.isNullOrBlank()) return@withLock existing

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevGuestUid = prefs.getString(KEY_GUEST_UID, null)
        val body = JSONObject().apply {
            if (!prevGuestUid.isNullOrBlank()) put("guestUid", prevGuestUid)
        }
        val res = postRaw("/v1/auth/guest", body, token = null)
        if (res.optBoolean("ok", false)) {
            val uid = res.optString("uid")
            val token = res.optString("token")
            if (uid.isNotBlank() && token.isNotBlank()) {
                saveSession(context, uid, null, true, token)
                return@withLock token
            }
        }
        null
    }

    suspend fun get(context: Context, path: String, authenticated: Boolean = true): JSONObject =
        withContext(Dispatchers.IO) {
            val token = if (authenticated) ensureSession(context) else getToken(context)
            val req = Request.Builder()
                .url("$BASE_URL$path")
                .apply {
                    if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                }
                .get()
                .build()
            executeJson(req)
        }

    suspend fun post(
        context: Context,
        path: String,
        body: JSONObject = JSONObject(),
        authenticated: Boolean = true
    ): JSONObject = withContext(Dispatchers.IO) {
        val token = if (authenticated) ensureSession(context) else getToken(context)
        postRaw(path, body, token)
    }

    suspend fun delete(context: Context, path: String): JSONObject = withContext(Dispatchers.IO) {
        val token = ensureSession(context)
        val req = Request.Builder()
            .url("$BASE_URL$path")
            .apply {
                if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
            }
            .delete()
            .build()
        executeJson(req)
    }

    suspend fun uploadProfilePhoto(context: Context, jpegBytes: ByteArray): JSONObject =
        withContext(Dispatchers.IO) {
            val token = ensureSession(context)
            val req = Request.Builder()
                .url("$BASE_URL/v1/profile/photo")
                .apply {
                    if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                }
                .post(jpegBytes.toRequestBody(JPEG_MEDIA))
                .build()
            executeJson(req)
        }

    private suspend fun postRaw(path: String, body: JSONObject, token: String?): JSONObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$BASE_URL$path")
                .apply {
                    if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
                }
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            executeJson(req)
        }

    suspend fun postBinary(
        context: Context,
        path: String,
        bytes: ByteArray,
        contentType: String
    ): JSONObject = withContext(Dispatchers.IO) {
        val token = ensureSession(context)
        val mediaType = contentType.toMediaType()
        val req = Request.Builder()
            .url("$BASE_URL$path")
            .apply {
                if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
            }
            .post(bytes.toRequestBody(mediaType))
            .build()
        executeJson(req)
    }

    private fun executeJson(req: Request): JSONObject {
        val isIdempotentGet = req.method.equals("GET", ignoreCase = true)
        val origUrl = req.url.toString()
        val candidateUrls = listOf(origUrl) + if (origUrl.startsWith(BASE_URL)) {
            FALLBACK_BASE_URLS.map { origUrl.replaceFirst(BASE_URL, it) }
        } else {
            emptyList()
        }
        var lastError: Throwable? = null

        for (targetUrl in candidateUrls) {
            val targetReq = if (targetUrl == req.url.toString()) req else req.newBuilder().url(targetUrl).build()
            val maxAttempts = if (isIdempotentGet) 3 else 1

            for (attempt in 0 until maxAttempts) {
                try {
                    httpClient.newCall(targetReq).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                        if (!obj.has("ok")) obj.put("ok", resp.isSuccessful)
                        obj.put("_httpCode", resp.code)
                        if (!resp.isSuccessful) {
                            if (resp.code == 401) {
                                onUnauthorizedListener?.invoke()
                            }
                            val safeErr = UserFacingErrorMapper.mapHttpError(resp.code, obj.optString("error"))
                            obj.put("error", safeErr)
                            if (isIdempotentGet && (resp.code in 500..599 || resp.code == 429)) {
                                if (attempt < maxAttempts - 1) {
                                    val backoffMs = (350L * (1 shl attempt)).coerceAtMost(2_000L)
                                    runCatching { Thread.sleep(backoffMs) }
                                    return@use
                                }
                                // Try fallback host on 5xx/429
                                break
                            }
                        }
                        return obj
                    }
                } catch (e: Throwable) {
                    lastError = e
                    if (isIdempotentGet && attempt < maxAttempts - 1) {
                        val backoffMs = (350L * (1 shl attempt)).coerceAtMost(2_000L)
                        runCatching { Thread.sleep(backoffMs) }
                        continue
                    }
                }
            }
        }

        return JSONObject().apply {
            put("ok", false)
            put("error", UserFacingErrorMapper.mapException(lastError))
        }
    }

    @Suppress("DEPRECATION")
    private fun getAppSigningCertSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
            }
            val sigBytes = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(sigBytes)
            digest.joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    suspend fun attestOfficialApkSession(context: Context, deviceId: String = ""): JSONObject = withContext(Dispatchers.IO) {
        val chReq = Request.Builder()
            .url("$BASE_URL/v1/auth/attest/challenge")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        val chRes = executeJson(chReq)
        val nonce = chRes.optString("nonce")
        if (nonce.isBlank()) return@withContext chRes

        val verifyBody = JSONObject().apply {
            put("nonce", nonce)
            put("packageName", context.packageName)
            put("signingCertSha256", getAppSigningCertSha256(context))
            if (deviceId.isNotBlank()) put("deviceId", deviceId)
            getUid(context)?.let { put("uid", it) }
        }
        val token = getToken(context)
        val verReq = Request.Builder()
            .url("$BASE_URL/v1/auth/attest/verify")
            .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }
            .post(verifyBody.toString().toRequestBody("application/json".toMediaType()))
            .build()
        executeJson(verReq)
    }

    suspend fun revokeServerSession(context: Context): Boolean = withContext(Dispatchers.IO) {
        com.example.data.notice.FcmTokenManager.unregisterOnLogout(context)
        val token = getToken(context) ?: return@withContext false
        val req = Request.Builder()
            .url("$BASE_URL/v1/auth/logout")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        executeJson(req).optBoolean("ok", false)
    }
}
