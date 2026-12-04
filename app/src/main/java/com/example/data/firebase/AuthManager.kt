package com.example.data.firebase

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.data.cache.MemoryCacheManager
import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class AppUser(
    val uid: String,
    val email: String?,
    val isAnonymous: Boolean
)

enum class SessionStatus {
    GUEST,
    AUTHENTICATED,
    SESSION_EXPIRED,
    SESSION_REFRESHING,
    LOGGED_OUT
}

sealed class AuthState {
    data object Loading : AuthState()
    data class Guest(val guestId: String) : AuthState()
    data class Authenticated(val user: AppUser, val email: String, val profile: UserProfile) : AuthState()
    data class Suspended(val user: AppUser, val reason: String) : AuthState()
    data class Error(val message: String) : AuthState()
}

data class UserProfile(
    val uid: String = "",
    val email: String? = null,
    val isAnonymous: Boolean = true,
    val status: String = "active",
    val suspensionReason: String = "",
    val downloadBlocked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastLoginAt: Long = System.currentTimeMillis(),
    val installationId: String = "",
    val totalWatchTimeSeconds: Long = 0L
)

sealed class DownloadEligibility {
    data object Eligible : DownloadEligibility()
    data object RequiresLogin : DownloadEligibility()
    data class Suspended(val reason: String) : DownloadEligibility()
}

data class PendingDownload(
    val animeId: String,
    val episodeId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String?,
    val animeTitle: String,
    val posterUrl: String?,
    val mediaType: String? = "anime",
    val preferredQuality: String? = null,
    val preferredLanguage: String? = null,
    val preferredSourceId: String? = null
)

class AuthManager private constructor(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.IO)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _sessionStatus = MutableStateFlow(SessionStatus.GUEST)
    val sessionStatus: StateFlow<SessionStatus> = _sessionStatus.asStateFlow()

    private val _ownerIdFlow = MutableStateFlow(CloudflareApiClient.currentOwnerId(context))
    val ownerIdFlow: StateFlow<String> = _ownerIdFlow.asStateFlow()

    private val _userProfile = MutableStateFlow(UserProfile())
    val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

    private val _pendingDownload = MutableStateFlow<PendingDownload?>(null)
    val pendingDownload: StateFlow<PendingDownload?> = _pendingDownload.asStateFlow()

    val currentUser: AppUser?
        get() {
            val uid = CloudflareApiClient.getUid(context) ?: return null
            return AppUser(
                uid = uid,
                email = CloudflareApiClient.getEmail(context),
                isAnonymous = CloudflareApiClient.isGuest(context)
            )
        }

    val isGuest: Boolean
        get() = CloudflareApiClient.isGuest(context) || CloudflareApiClient.getToken(context).isNullOrBlank()

    val isSuspended: Boolean
        get() = _userProfile.value.status.equals("suspended", ignoreCase = true)

    val currentUid: String
        get() = CloudflareApiClient.getUid(context) ?: "guest_${InstallationManager.getInstance(context).installationId}"

    init {
        CloudflareApiClient.onUnauthorizedListener = {
            if (!isGuest) {
                _sessionStatus.value = SessionStatus.SESSION_EXPIRED
            }
        }
        restoreLocalSession()
    }

    private fun restoreLocalSession() {
        val uid = CloudflareApiClient.getUid(context)
        val email = CloudflareApiClient.getEmail(context)
        val guest = CloudflareApiClient.isGuest(context)
        val token = CloudflareApiClient.getToken(context)
        if (!token.isNullOrBlank() && !uid.isNullOrBlank() && !guest && !email.isNullOrBlank()) {
            val user = AppUser(uid = uid, email = email, isAnonymous = false)
            val profile = UserProfile(uid = uid, email = email, isAnonymous = false)
            _userProfile.value = profile
            _authState.value = AuthState.Authenticated(user, email, profile)
            _sessionStatus.value = SessionStatus.AUTHENTICATED
            _ownerIdFlow.value = uid
        } else {
            val guestId = uid ?: currentUid
            _userProfile.value = UserProfile(uid = guestId, isAnonymous = true)
            _authState.value = AuthState.Guest(guestId)
            _sessionStatus.value = SessionStatus.GUEST
            _ownerIdFlow.value = uid?.takeIf { it.isNotBlank() } ?: "guest"
        }
    }

    private suspend fun migrateGuestDataSafely(fromGuestUid: String?, targetUid: String) {
        if (targetUid.isBlank() || targetUid == "guest") return
        val sources = listOfNotNull(fromGuestUid?.takeIf { it.isNotBlank() && it != targetUid }, "guest").distinct()
        runCatching {
            val db = AppDatabase.getInstance(context)
            db.withTransaction {
                for (src in sources) {
                    db.playbackHistoryDao().migrateHistoryOwner(src, targetUid)
                    db.watchlistDao().migrateWatchlistOwner(src, targetUid)
                }
            }
        }
    }

    fun stopListening() {
        // No persistent Firestore listeners in Cloudflare mode
    }

    fun checkDownloadEligibility(): DownloadEligibility =
        evaluateDownloadEligibility(currentUser, _userProfile.value)

    fun setPendingDownload(pending: PendingDownload?) {
        _pendingDownload.value = pending
    }

    fun clearPendingDownload() {
        _pendingDownload.value = null
    }

    suspend fun ensureGuestSignIn(): Result<Unit> {
        return try {
            val token = CloudflareApiClient.ensureSession(context)
            if (token.isNullOrBlank()) {
                _authState.value = AuthState.Guest(currentUid)
                return Result.failure(IllegalStateException("Cloudflare guest session unavailable"))
            }
            restoreLocalSession()
            InstallationManager.getInstance(context).initializeAndSyncSuspend()
            Result.success(Unit)
        } catch (e: Exception) {
            _authState.value = AuthState.Guest(currentUid)
            Log.w(TAG, "Cloudflare guest sign-in error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun registerWithEmail(email: String, pass: String, displayName: String? = null): Result<AppUser> {
        return try {
            val normalizedEmail = email.trim().lowercase()
            val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
            val guestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
            val body = JSONObject().apply {
                put("email", normalizedEmail)
                put("password", pass)
                if (cleanName != null) put("displayName", cleanName)
                if (!guestUid.isNullOrBlank()) put("guestUid", guestUid)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/register", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Registration failed")))
            }
            val uid = res.optString("uid")
            val token = res.optString("token")
            val resolvedName = cleanName ?: normalizedEmail.substringBefore('@')
            val prevGuestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
            CloudflareApiClient.saveSession(context, uid, normalizedEmail, false, token)
            MemoryCacheManager.getInstance().invalidateProfile()
            migrateGuestDataSafely(prevGuestUid, uid)
            if (cleanName != null) {
                runCatching {
                    CloudflareApiClient.post(
                        context,
                        "/v1/profile",
                        JSONObject().put("displayName", cleanName)
                    )
                }
            }
            val user = AppUser(uid = uid, email = normalizedEmail, isAnonymous = false)
            val profile = UserProfile(uid = uid, email = normalizedEmail, isAnonymous = false)
            _userProfile.value = profile
            _authState.value = AuthState.Authenticated(user, normalizedEmail, profile)
            _sessionStatus.value = SessionStatus.AUTHENTICATED
            _ownerIdFlow.value = uid
            InstallationManager.getInstance(context).initializeAndSyncSuspend()
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginWithEmail(email: String, pass: String): Result<AppUser> {
        return try {
            val normalizedEmail = email.trim().lowercase()
            val body = JSONObject().apply {
                put("email", normalizedEmail)
                put("password", pass)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/login", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Login failed")))
            }
            val uid = res.optString("uid")
            val token = res.optString("token")
            val photoUrl = res.optString("photoUrl").takeIf { it.isNotBlank() && it != "null" }
            if (!photoUrl.isNullOrBlank()) {
                context.getSharedPreferences("pv_profile_photo_prefs", Context.MODE_PRIVATE)
                    .edit().putString("photo_url", photoUrl).apply()
            }
            val prevGuestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
            CloudflareApiClient.saveSession(context, uid, normalizedEmail, false, token)
            MemoryCacheManager.getInstance().invalidateProfile()
            migrateGuestDataSafely(prevGuestUid, uid)
            val user = AppUser(uid = uid, email = normalizedEmail, isAnonymous = false)
            val profile = UserProfile(uid = uid, email = normalizedEmail, isAnonymous = false)
            _userProfile.value = profile
            _authState.value = AuthState.Authenticated(user, normalizedEmail, profile)
            _sessionStatus.value = SessionStatus.AUTHENTICATED
            _ownerIdFlow.value = uid
            InstallationManager.getInstance(context).initializeAndSyncSuspend()
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        return Result.failure(IllegalStateException("Contact Admin to reset password for ${email.trim()}."))
    }

    fun signOut() {
        scope.launch {
            _sessionStatus.value = SessionStatus.LOGGED_OUT
            CloudflareApiClient.clearSession(context)
            MemoryCacheManager.getInstance().invalidateProfile()
            context.getSharedPreferences("pv_profile_photo_prefs", Context.MODE_PRIVATE)
                .edit().remove("photo_url").apply()
            CloudflareApiClient.ensureSession(context)
            restoreLocalSession()
            InstallationManager.getInstance(context).initializeAndSyncSuspend()
        }
    }

    fun applyRemoteStatus(status: String, suspensionReason: String, downloadBlocked: Boolean) {
        val cur = _userProfile.value
        val updated = cur.copy(
            status = status,
            suspensionReason = suspensionReason,
            downloadBlocked = downloadBlocked
        )
        _userProfile.value = updated
        val user = currentUser
        if (user != null && !user.isAnonymous && status.equals("suspended", ignoreCase = true)) {
            _authState.value = AuthState.Suspended(user, suspensionReason.ifBlank { "Account suspended." })
        }
    }

    companion object {
        private const val TAG = "AuthManager"

        @Volatile
        private var instance: AuthManager? = null

        fun getInstance(context: Context): AuthManager {
            return instance ?: synchronized(this) {
                instance ?: AuthManager(context.applicationContext).also { instance = it }
            }
        }

        fun evaluateDownloadEligibility(user: Any?, profile: UserProfile?): DownloadEligibility {
            if (user == null || profile?.isAnonymous == true) {
                return DownloadEligibility.RequiresLogin
            }
            if (profile?.status?.equals("suspended", ignoreCase = true) == true || profile?.downloadBlocked == true) {
                return DownloadEligibility.Suspended(
                    profile.suspensionReason.ifBlank { "Account download permissions are restricted." }
                )
            }
            return DownloadEligibility.Eligible
        }
    }
}
