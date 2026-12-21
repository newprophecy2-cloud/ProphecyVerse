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

    private val _freePremiumRewardPopup = MutableStateFlow<String?>(null)
    val freePremiumRewardPopup: StateFlow<String?> = _freePremiumRewardPopup.asStateFlow()

    fun clearFreePremiumRewardPopup() {
        _freePremiumRewardPopup.value = null
    }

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
        val res = startForgotPassword(email)
        return if (res.isSuccess) Result.success(Unit) else Result.failure(res.exceptionOrNull() ?: IllegalStateException("Password reset failed"))
    }

    data class OtpChallengeInfo(
        val challengeId: String,
        val email: String,
        val expiresInSec: Int = 600,
        val resendCooldownSec: Int = 60,
        val message: String? = null
    )

    sealed class LoginOutcome {
        data class Authenticated(val user: AppUser) : LoginOutcome()
        data class Requires2fa(val challenge: OtpChallengeInfo) : LoginOutcome()
    }

    sealed class GoogleAuthStep {
        data class RequirePvPassword(
            val googleToken: String,
            val email: String,
            val displayName: String,
            val photoUrl: String?,
            val twoFactorEnabled: Boolean,
            val isLinkingExistingEmail: Boolean
        ) : GoogleAuthStep()

        data class RequireRegistrationPassword(
            val googleToken: String,
            val email: String,
            val displayName: String,
            val photoUrl: String?
        ) : GoogleAuthStep()
    }

    data class AuthMeInfo(
        val uid: String,
        val accountCode: String,
        val email: String?,
        val displayName: String,
        val authProvider: String,
        val emailVerified: Boolean,
        val twoFactorEnabled: Boolean
    )

    data class UserSessionItem(
        val sessionId: String,
        val deviceId: String?,
        val authKind: String,
        val ip: String?,
        val lastSeenMs: Long,
        val isCurrent: Boolean
    )

    private suspend fun applyAuthenticatedResponse(res: JSONObject, fallbackEmail: String): Result<AppUser> {
        val uid = res.optString("uid")
        val token = res.optString("token")
        val resolvedEmail = res.optString("email").ifBlank { fallbackEmail }.trim().lowercase()
        if (uid.isBlank() || token.isBlank()) {
            return Result.failure(IllegalStateException("Invalid authentication response from server."))
        }
        val photoUrl = res.optString("photoUrl").takeIf { it.isNotBlank() && it != "null" }
        if (!photoUrl.isNullOrBlank()) {
            context.getSharedPreferences("pv_profile_photo_prefs", Context.MODE_PRIVATE)
                .edit().putString("photo_url", photoUrl).apply()
        }
        val prevGuestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
        CloudflareApiClient.saveSession(context, uid, resolvedEmail, false, token)
        MemoryCacheManager.getInstance().invalidateProfile()
        migrateGuestDataSafely(prevGuestUid, uid)
        val user = AppUser(uid = uid, email = resolvedEmail, isAnonymous = false)
        val profile = UserProfile(uid = uid, email = resolvedEmail, isAnonymous = false)
        _userProfile.value = profile
        _authState.value = AuthState.Authenticated(user, resolvedEmail, profile)
        _sessionStatus.value = SessionStatus.AUTHENTICATED
        _ownerIdFlow.value = uid
        val rewardObj = res.optJSONObject("freePremiumReward")
        if (rewardObj != null && rewardObj.optBoolean("granted", false)) {
            val msg = rewardObj.optString("message").ifBlank {
                "You have received 15 days of FREE Premium on ProphecyVerse!"
            }
            _freePremiumRewardPopup.value = msg
        }
        InstallationManager.getInstance(context).initializeAndSyncSuspend()
        return Result.success(user)
    }

    suspend fun startManualRegistration(
        email: String,
        password: String,
        confirmPassword: String,
        displayName: String? = null
    ): Result<OtpChallengeInfo> {
        return try {
            val normalizedEmail = email.trim().lowercase()
            val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
            val guestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
            val body = JSONObject().apply {
                put("email", normalizedEmail)
                put("password", password)
                put("confirmPassword", confirmPassword)
                if (cleanName != null) put("displayName", cleanName)
                if (!guestUid.isNullOrBlank()) put("guestUid", guestUid)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/register/start", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Unable to send verification code.")))
            }
            Result.success(
                OtpChallengeInfo(
                    challengeId = res.optString("challengeId"),
                    email = res.optString("email", normalizedEmail),
                    expiresInSec = res.optInt("expiresInSec", 600),
                    resendCooldownSec = res.optInt("resendCooldownSec", 60)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyManualRegistration(challengeId: String, otp: String): Result<AppUser> {
        return try {
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("otp", otp.trim())
                put("deviceId", InstallationManager.getInstance(context).installationId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/register/verify", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Verification failed.")))
            }
            applyAuthenticatedResponse(res, res.optString("email"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resendOtp(challengeId: String): Result<OtpChallengeInfo> {
        return try {
            val res = CloudflareApiClient.post(
                context,
                "/v1/auth/resend-otp",
                JSONObject().put("challengeId", challengeId.trim()),
                authenticated = false
            )
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Failed to resend code.")))
            }
            Result.success(
                OtpChallengeInfo(
                    challengeId = res.optString("challengeId", challengeId),
                    email = "",
                    expiresInSec = res.optInt("expiresInSec", 600),
                    resendCooldownSec = res.optInt("resendCooldownSec", 60)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginWithEmailOutcome(email: String, pass: String): Result<LoginOutcome> {
        return try {
            val normalizedEmail = email.trim().lowercase()
            val body = JSONObject().apply {
                put("email", normalizedEmail)
                put("password", pass)
                put("deviceId", InstallationManager.getInstance(context).installationId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/login", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Login failed")))
            }
            if (res.optBoolean("requires2fa", false)) {
                return Result.success(
                    LoginOutcome.Requires2fa(
                        OtpChallengeInfo(
                            challengeId = res.optString("challengeId"),
                            email = res.optString("email", normalizedEmail),
                            expiresInSec = res.optInt("expiresInSec", 600),
                            resendCooldownSec = res.optInt("resendCooldownSec", 60)
                        )
                    )
                )
            }
            val userRes = applyAuthenticatedResponse(res, normalizedEmail)
            userRes.map { LoginOutcome.Authenticated(it) }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verify2faLogin(challengeId: String, otp: String): Result<AppUser> {
        return try {
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("otp", otp.trim())
                put("deviceId", InstallationManager.getInstance(context).installationId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/verify-2fa", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "2FA verification failed.")))
            }
            applyAuthenticatedResponse(res, res.optString("email"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchGoogleWebClientId(): Result<String> {
        return try {
            val res = CloudflareApiClient.get(context, "/v1/auth/config", authenticated = false)
            val webId = res.optString("googleWebClientId").trim()
            if (webId.isBlank()) {
                Result.failure(IllegalStateException("Google Web OAuth Client ID is not configured on the server yet."))
            } else {
                Result.success(webId)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyGoogleIdToken(idToken: String): Result<GoogleAuthStep> {
        return try {
            val res = CloudflareApiClient.post(
                context,
                "/v1/auth/google",
                JSONObject().put("idToken", idToken),
                authenticated = false
            )
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Google verification failed.")))
            }
            val status = res.optString("status")
            val gToken = res.optString("googleToken")
            val email = res.optString("email")
            val name = res.optString("displayName")
            val photo = res.optString("photoUrl").takeIf { it.isNotBlank() && it != "null" }
            when (status) {
                "REQUIRE_PV_PASSWORD" -> Result.success(
                    GoogleAuthStep.RequirePvPassword(
                        googleToken = gToken,
                        email = email,
                        displayName = name,
                        photoUrl = photo,
                        twoFactorEnabled = res.optBoolean("twoFactorEnabled", false),
                        isLinkingExistingEmail = false
                    )
                )
                "REQUIRE_LINK_PASSWORD" -> Result.success(
                    GoogleAuthStep.RequirePvPassword(
                        googleToken = gToken,
                        email = email,
                        displayName = name,
                        photoUrl = photo,
                        twoFactorEnabled = res.optBoolean("twoFactorEnabled", false),
                        isLinkingExistingEmail = true
                    )
                )
                "REQUIRE_REGISTRATION_PASSWORD" -> Result.success(
                    GoogleAuthStep.RequireRegistrationPassword(
                        googleToken = gToken,
                        email = email,
                        displayName = name,
                        photoUrl = photo
                    )
                )
                else -> Result.failure(IllegalStateException("Unexpected Google auth status: $status"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    sealed class GoogleRegisterOutcome {
        data class Authenticated(val user: AppUser) : GoogleRegisterOutcome()
        data class OtpRequired(val challenge: OtpChallengeInfo) : GoogleRegisterOutcome()
    }

    suspend fun completeGoogleRegistration(
        googleToken: String,
        password: String,
        confirmPassword: String,
        displayName: String? = null
    ): Result<GoogleRegisterOutcome> {
        return try {
            val guestUid = CloudflareApiClient.getUid(context)?.takeIf { it.startsWith("guest_") }
            val body = JSONObject().apply {
                put("googleToken", googleToken)
                put("password", password)
                put("confirmPassword", confirmPassword)
                put("deviceId", InstallationManager.getInstance(context).installationId)
                if (!displayName.isNullOrBlank()) put("displayName", displayName.trim())
                if (!guestUid.isNullOrBlank()) put("guestUid", guestUid)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/google/register/start", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Unable to complete Google sign-up.")))
            }
            if (res.optString("status") == "AUTHENTICATED" && res.optString("token").isNotBlank()) {
                val userRes = applyAuthenticatedResponse(res, res.optString("email"))
                return userRes.map { GoogleRegisterOutcome.Authenticated(it) }
            }
            Result.success(
                GoogleRegisterOutcome.OtpRequired(
                    OtpChallengeInfo(
                        challengeId = res.optString("challengeId"),
                        email = res.optString("email"),
                        expiresInSec = res.optInt("expiresInSec", 600),
                        resendCooldownSec = res.optInt("resendCooldownSec", 60)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startGoogleRegistration(
        googleToken: String,
        password: String,
        confirmPassword: String,
        displayName: String? = null
    ): Result<OtpChallengeInfo> {
        return when (val out = completeGoogleRegistration(googleToken, password, confirmPassword, displayName).getOrElse {
            return Result.failure(it)
        }) {
            is GoogleRegisterOutcome.OtpRequired -> Result.success(out.challenge)
            is GoogleRegisterOutcome.Authenticated -> Result.failure(IllegalStateException("Google account created without OTP."))
        }
    }

    suspend fun verifyGoogleRegistration(challengeId: String, otp: String): Result<AppUser> {
        return try {
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("otp", otp.trim())
                put("deviceId", InstallationManager.getInstance(context).installationId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/google/register/verify", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Verification failed.")))
            }
            applyAuthenticatedResponse(res, res.optString("email"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginWithGoogleAndPassword(googleToken: String, password: String): Result<LoginOutcome> {
        return try {
            val body = JSONObject().apply {
                put("googleToken", googleToken)
                put("password", password)
                put("deviceId", InstallationManager.getInstance(context).installationId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/google/login", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Login failed.")))
            }
            if (res.optBoolean("requires2fa", false)) {
                return Result.success(
                    LoginOutcome.Requires2fa(
                        OtpChallengeInfo(
                            challengeId = res.optString("challengeId"),
                            email = res.optString("email"),
                            expiresInSec = res.optInt("expiresInSec", 600),
                            resendCooldownSec = res.optInt("resendCooldownSec", 60)
                        )
                    )
                )
            }
            applyAuthenticatedResponse(res, res.optString("email")).map { LoginOutcome.Authenticated(it) }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startForgotPassword(email: String): Result<OtpChallengeInfo> {
        return try {
            val normalizedEmail = email.trim().lowercase()
            val res = CloudflareApiClient.post(
                context,
                "/v1/auth/forgot-password",
                JSONObject().put("email", normalizedEmail),
                authenticated = false
            )
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Password reset request failed.")))
            }
            Result.success(
                OtpChallengeInfo(
                    challengeId = res.optString("challengeId"),
                    email = normalizedEmail,
                    expiresInSec = res.optInt("expiresInSec", 600),
                    resendCooldownSec = res.optInt("resendCooldownSec", 60),
                    message = res.optString("message").takeIf { it.isNotBlank() }
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyForgotPasswordOtp(challengeId: String, otp: String): Result<String> {
        return try {
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("otp", otp.trim())
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/forgot-password/verify", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Invalid or expired code.")))
            }
            val resetToken = res.optString("resetToken")
            if (resetToken.isBlank()) {
                Result.failure(IllegalStateException("Missing reset token."))
            } else {
                Result.success(resetToken)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resetPassword(
        challengeId: String,
        resetToken: String,
        newPassword: String,
        confirmPassword: String
    ): Result<String> {
        return try {
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("resetToken", resetToken.trim())
                put("newPassword", newPassword)
                put("confirmPassword", confirmPassword)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/reset-password", body, authenticated = false)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Password reset failed.")))
            }
            Result.success(res.optString("message", "Password updated successfully."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAuthMe(): Result<AuthMeInfo> {
        return try {
            val res = CloudflareApiClient.get(context, "/v1/auth/me", authenticated = true)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Failed to load account security info.")))
            }
            Result.success(
                AuthMeInfo(
                    uid = res.optString("uid"),
                    accountCode = res.optString("accountCode"),
                    email = res.optString("email").takeIf { it.isNotBlank() && it != "null" },
                    displayName = res.optString("displayName", "Viewer"),
                    authProvider = res.optString("authProvider", "email"),
                    emailVerified = res.optBoolean("emailVerified", false),
                    twoFactorEnabled = res.optBoolean("twoFactorEnabled", false)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startToggle2fa(enable: Boolean, currentPassword: String): Result<OtpChallengeInfo> {
        return try {
            val path = if (enable) "/v1/auth/2fa/enable" else "/v1/auth/2fa/disable"
            val res = CloudflareApiClient.post(
                context,
                path,
                JSONObject().put("currentPassword", currentPassword),
                authenticated = true
            )
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Unable to start 2FA update.")))
            }
            Result.success(
                OtpChallengeInfo(
                    challengeId = res.optString("challengeId"),
                    email = res.optString("email"),
                    expiresInSec = res.optInt("expiresInSec", 600),
                    resendCooldownSec = res.optInt("resendCooldownSec", 60)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun confirmToggle2fa(enable: Boolean, challengeId: String, otp: String): Result<Boolean> {
        return try {
            val path = if (enable) "/v1/auth/2fa/enable" else "/v1/auth/2fa/disable"
            val body = JSONObject().apply {
                put("challengeId", challengeId.trim())
                put("otp", otp.trim())
            }
            val res = CloudflareApiClient.post(context, path, body, authenticated = true)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Failed to update 2FA.")))
            }
            Result.success(res.optBoolean("twoFactorEnabled", enable))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchActiveSessions(): Result<List<UserSessionItem>> {
        return try {
            val res = CloudflareApiClient.get(context, "/v1/auth/sessions", authenticated = true)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Failed to fetch sessions.")))
            }
            val currentSid = res.optString("currentSessionId")
            val arr = res.optJSONArray("sessions")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val sid = o.optString("session_id")
                        add(
                            UserSessionItem(
                                sessionId = sid,
                                deviceId = o.optString("device_id").takeIf { it.isNotBlank() && it != "null" },
                                authKind = o.optString("auth_kind", "APK"),
                                ip = o.optString("ip").takeIf { it.isNotBlank() && it != "null" },
                                lastSeenMs = o.optLong("last_seen_ms", 0L),
                                isCurrent = sid == currentSid
                            )
                        )
                    }
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeSession(sessionId: String?, revokeAll: Boolean = false): Result<Unit> {
        return try {
            val body = JSONObject().apply {
                if (revokeAll) put("revokeAll", true)
                if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            }
            val res = CloudflareApiClient.post(context, "/v1/auth/sessions/revoke", body, authenticated = true)
            if (!res.optBoolean("ok", false)) {
                return Result.failure(IllegalStateException(res.optString("error", "Failed to revoke session.")))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signOut() {
        scope.launch {
            runCatching {
                CloudflareApiClient.post(context, "/v1/auth/logout", JSONObject(), authenticated = true)
            }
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
