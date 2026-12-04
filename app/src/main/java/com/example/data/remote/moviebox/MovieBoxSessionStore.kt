package com.example.data.remote.moviebox

import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import okio.ByteString.Companion.decodeBase64
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference

data class MovieBoxSession(
    val token: String,
    val userId: String? = null,
    val expiresAtSec: Long? = null,
    val createdAtSec: Long = System.currentTimeMillis() / 1000L
) {
    fun isValid(nowSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        if (token.isBlank()) return false
        return if (expiresAtSec != null) {
            nowSec + 60L < expiresAtSec
        } else {
            nowSec < createdAtSec + 7L * 24L * 3600L
        }
    }

    companion object {
        fun fromTokenAndPayload(token: String, explicitUid: String?): MovieBoxSession {
            val (jwtUid, jwtExp) = parseJwtClaims(token)
            val uid = explicitUid?.takeIf { it.isNotBlank() } ?: jwtUid
            return MovieBoxSession(token = token, userId = uid, expiresAtSec = jwtExp)
        }
    }
}

/**
 * Port of MovieBox-Tui's `providers/moviebox/session.rs`.
 * Parses JWT claims (`userId`/`uid`/`sub` and `exp`) and stores visitor sessions
 * in memory plus optional SharedPreferences persistence.
 */
class MovieBoxSessionStore {
    private val current = AtomicReference<MovieBoxSession?>(null)

    @Volatile
    private var prefs: SharedPreferences? = null

    fun attachContext(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun getValidSession(nowSec: Long = System.currentTimeMillis() / 1000L): MovieBoxSession? {
        current.get()?.let { session ->
            if (session.isValid(nowSec)) return session
        }
        val persisted = loadPersisted()
        if (persisted != null && persisted.isValid(nowSec)) {
            current.set(persisted)
            return persisted
        }
        return null
    }

    fun saveSession(session: MovieBoxSession) {
        current.set(session)
        prefs?.edit()
            ?.putString(KEY_TOKEN, session.token)
            ?.putString(KEY_USER_ID, session.userId)
            ?.putLong(KEY_EXPIRES_AT, session.expiresAtSec ?: -1L)
            ?.putLong(KEY_CREATED_AT, session.createdAtSec)
            ?.apply()
    }

    fun clearSession() {
        current.set(null)
        prefs?.edit()?.clear()?.apply()
    }

    private fun loadPersisted(): MovieBoxSession? {
        val sp = prefs ?: return null
        val token = sp.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val uid = sp.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() }
        val expRaw = sp.getLong(KEY_EXPIRES_AT, -1L)
        val exp = expRaw.takeIf { it > 0L }
        val created = sp.getLong(KEY_CREATED_AT, 0L)
        if (created <= 0L) return null
        return MovieBoxSession(
            token = token,
            userId = uid,
            expiresAtSec = exp,
            createdAtSec = created
        )
    }

    companion object {
        private const val PREFS_NAME = "moviebox_session_store"
        private const val KEY_TOKEN = "token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_CREATED_AT = "created_at"
    }
}

private val sessionMoshi: Moshi = Moshi.Builder().build()
private val sessionMapAdapter = sessionMoshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
)

fun decodeBase64Flexible(raw: String): ByteArray? {
    val cleaned = raw.trim()
        .replace('-', '+')
        .replace('_', '/')
    val padLen = (4 - (cleaned.length % 4)) % 4
    val padded = if (padLen > 0) cleaned + "=".repeat(padLen) else cleaned
    return padded.decodeBase64()?.toByteArray()
}

fun parseJwtClaims(token: String): Pair<String?, Long?> {
    val parts = token.split('.')
    val payloadB64 = parts.getOrNull(1) ?: return null to null
    val bytes = decodeBase64Flexible(payloadB64) ?: return null to null
    val jsonStr = String(bytes, StandardCharsets.UTF_8)
    val parsed = runCatching { sessionMapAdapter.fromJson(jsonStr) }.getOrNull() ?: return null to null

    val uid = (parsed["userId"] ?: parsed["uid"] ?: parsed["sub"])?.let { raw ->
        when (raw) {
            is String -> raw.takeIf { it.isNotBlank() }
            is Number -> raw.toLong().toString()
            else -> null
        }
    }

    val exp = parsed["exp"]?.let { raw ->
        when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        }
    }

    return uid to exp
}
