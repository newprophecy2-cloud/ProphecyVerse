package com.example.data.membership

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.download.DownloadDestination
import com.example.data.download.DownloadDestinationPolicy
import com.example.data.firebase.AuthManager
import com.example.data.firebase.AuthState
import com.example.data.firebase.DownloadEligibility
import com.example.data.firebase.InstallationManager
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class MembershipRepository private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val authManager: AuthManager by lazy { AuthManager.getInstance(context) }
    private val installationManager: InstallationManager by lazy { InstallationManager.getInstance(context) }
    private val uiPrefs: SharedPreferences =
        context.getSharedPreferences("pv_membership_ui_prefs", Context.MODE_PRIVATE)

    private val refreshMutex = Mutex()
    private val inFlightMutations = ConcurrentHashMap.newKeySet<String>()

    private val _dynamicConfig = MutableStateFlow(DynamicMembershipConfig())
    val dynamicConfig: StateFlow<DynamicMembershipConfig> = _dynamicConfig.asStateFlow()

    private val _entitlement = MutableStateFlow(
        MembershipEntitlement(tier = MembershipTier.NORMAL, status = MembershipStatus.GUEST, isAuthoritative = false)
    )
    val entitlement: StateFlow<MembershipEntitlement> = _entitlement.asStateFlow()

    private val _membershipHistory = MutableStateFlow<List<MembershipHistoryItem>>(emptyList())
    val membershipHistory: StateFlow<List<MembershipHistoryItem>> = _membershipHistory.asStateFlow()

    private val _wallet = MutableStateFlow(PvWalletSummary())
    val wallet: StateFlow<PvWalletSummary> = _wallet.asStateFlow()

    private val _transactions = MutableStateFlow<List<PvTransaction>>(emptyList())
    val transactions: StateFlow<List<PvTransaction>> = _transactions.asStateFlow()

    private val _dailyClaimState = MutableStateFlow(DailyClaimState(isBackendConfigured = true))
    val dailyClaimState: StateFlow<DailyClaimState> = _dailyClaimState.asStateFlow()

    private val _watchEarnStatus = MutableStateFlow(WatchEarnStatus(isBackendConfigured = true))
    val watchEarnStatus: StateFlow<WatchEarnStatus> = _watchEarnStatus.asStateFlow()

    private val _adRewardStatus = MutableStateFlow(AdRewardStatus(isBackendConfigured = true))
    val adRewardStatus: StateFlow<AdRewardStatus> = _adRewardStatus.asStateFlow()

    private val _redeemHistory = MutableStateFlow<List<RedeemHistoryItem>>(emptyList())
    val redeemHistory: StateFlow<List<RedeemHistoryItem>> = _redeemHistory.asStateFlow()

    private val _storeItems = MutableStateFlow<List<RedeemStoreItem>>(emptyList())
    val storeItems: StateFlow<List<RedeemStoreItem>> = _storeItems.asStateFlow()

    private val _storeHistory = MutableStateFlow<List<RedeemStoreHistoryItem>>(emptyList())
    val storeHistory: StateFlow<List<RedeemStoreHistoryItem>> = _storeHistory.asStateFlow()

    private val _deviceState = MutableStateFlow(DeviceManagementState())
    val deviceState: StateFlow<DeviceManagementState> = _deviceState.asStateFlow()

    private val _galleryItems = MutableStateFlow<List<GalleryItem>>(emptyList())
    val galleryItems: StateFlow<List<GalleryItem>> = _galleryItems.asStateFlow()

    private val _galleryDownloadHistory = MutableStateFlow<List<GalleryDownloadHistoryItem>>(emptyList())
    val galleryDownloadHistory: StateFlow<List<GalleryDownloadHistoryItem>> = _galleryDownloadHistory.asStateFlow()

    private val _goldenThemePreferred = MutableStateFlow(uiPrefs.getBoolean(KEY_GOLDEN_THEME_OPT_IN, false))
    val goldenThemePreferred: StateFlow<Boolean> = _goldenThemePreferred.asStateFlow()

    private val _goldenThemeActive = MutableStateFlow(false)
    val goldenThemeActive: StateFlow<Boolean> = _goldenThemeActive.asStateFlow()

    private val _selectedThemeMode = MutableStateFlow(
        AppThemeMode.fromWire(uiPrefs.getString("selected_theme_mode", null))
    )
    val selectedThemeMode: StateFlow<AppThemeMode> = _selectedThemeMode.asStateFlow()

    private val _backendStatusMessage = MutableStateFlow<String?>(null)
    val backendStatusMessage: StateFlow<String?> = _backendStatusMessage.asStateFlow()

    val watchEarnTracker = WatchEarnTracker()

    @Volatile
    private var lastBootstrapAtMs: Long = 0L

    init {
        val savedExpUtc = uiPrefs.getLong("ad_cd_expires_utc_ms", 0L)
        if (savedExpUtc > System.currentTimeMillis()) {
            val rem = ((savedExpUtc - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L)
            if (rem > 0L) {
                _adRewardStatus.value = _adRewardStatus.value.copy(
                    cooldownRemainingSeconds = rem,
                    cooldownExpiresAtElapsedMs = android.os.SystemClock.elapsedRealtime() + rem * 1000L,
                )
            }
        }
        scope.launch {
            authManager.authState.collect { state ->
                when (state) {
                    is AuthState.Authenticated, is AuthState.Guest -> {
                        refreshAll(forceConfigRefresh = false)
                    }
                    is AuthState.Suspended -> {
                        _entitlement.value = MembershipEntitlement(
                            uid = state.user.uid,
                            tier = MembershipTier.NORMAL,
                            status = MembershipStatus.REVOKED,
                            isAuthoritative = true
                        )
                        recomputeGoldenThemeActive()
                    }
                    else -> recomputeGoldenThemeActive()
                }
            }
        }
    }

    fun setGoldenThemePreferred(enabled: Boolean) {
        val allowed = _entitlement.value.canUseGoldenTheme()
        val effectivePref = enabled && allowed
        uiPrefs.edit().putBoolean(KEY_GOLDEN_THEME_OPT_IN, effectivePref).apply()
        _goldenThemePreferred.value = effectivePref
        if (effectivePref) {
            setThemeMode(AppThemeMode.GOLDEN_ROYAL)
        } else if (_selectedThemeMode.value == AppThemeMode.GOLDEN_ROYAL) {
            setThemeMode(AppThemeMode.DEFAULT_GREEN)
        } else {
            recomputeGoldenThemeActive()
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        val canPrem = _entitlement.value.canUsePremiumBenefits()
        val effective = if (mode.requiresPremium && !canPrem) AppThemeMode.DEFAULT_GREEN else mode
        val isGold = effective == AppThemeMode.GOLDEN_ROYAL
        uiPrefs.edit()
            .putString("selected_theme_mode", effective.wire)
            .putBoolean(KEY_GOLDEN_THEME_OPT_IN, isGold)
            .apply()
        _selectedThemeMode.value = effective
        _goldenThemePreferred.value = isGold
        recomputeGoldenThemeActive()
    }

    private fun recomputeGoldenThemeActive() {
        val canPrem = _entitlement.value.canUsePremiumBenefits()
        _goldenThemeActive.value =
            (_goldenThemePreferred.value || _selectedThemeMode.value == AppThemeMode.GOLDEN_ROYAL) && canPrem
        if (_selectedThemeMode.value.requiresPremium && !canPrem) {
            _selectedThemeMode.value = AppThemeMode.DEFAULT_GREEN
        }
    }

    suspend fun refreshAll(forceConfigRefresh: Boolean = true): MembershipEntitlement = refreshMutex.withLock {
        val now = System.currentTimeMillis()
        if (!forceConfigRefresh && (now - lastBootstrapAtMs) < 5_000L && _entitlement.value.isAuthoritative) {
            return@withLock _entitlement.value
        }

        val res = CloudflareApiClient.get(context, "/v1/bootstrap")
        if (!res.optBoolean("ok", false)) {
            _backendStatusMessage.value = res.optString("error").takeIf { it.isNotBlank() }
            return@withLock _entitlement.value
        }
        lastBootstrapAtMs = System.currentTimeMillis()
        _backendStatusMessage.value = null

        val configJson = res.optJSONObject("config")
        com.example.data.d1.D1CachePolicy.applyFromConfigJson(context, configJson)
        val config = parseConfig(configJson)
        _dynamicConfig.value = config

        val userObj = res.optJSONObject("user")
        val uid = userObj?.optString("uid")?.takeIf { it.isNotBlank() } ?: authManager.currentUid
        val tier = MembershipTier.fromWire(userObj?.optString("tier"))
        val mStatus = MembershipStatus.fromWire(userObj?.optString("membership_status"))
        val ent = MembershipEntitlement(
            uid = uid,
            tier = tier,
            status = mStatus,
            activatedAtMs = userObj?.optLong("activated_at_ms")?.takeIf { it > 0 },
            expiresAtMs = userObj?.optLong("expires_at_ms")?.takeIf { it > 0 },
            revokedAtMs = userObj?.optLong("revoked_at_ms")?.takeIf { it > 0 },
            activationSource = MembershipActivationSource.fromWire(userObj?.optString("activation_source")),
            sourceLabel = userObj?.optString("source_label").orEmpty(),
            serverVerifiedAtMs = System.currentTimeMillis(),
            isAuthoritative = true
        )
        _entitlement.value = ent
        recomputeGoldenThemeActive()

        if (userObj != null) {
            authManager.applyRemoteStatus(
                status = userObj.optString("status", "active"),
                suspensionReason = userObj.optString("suspension_reason", ""),
                downloadBlocked = userObj.optInt("download_blocked", 0) == 1
            )
        }

        val w = res.optJSONObject("wallet")
        _wallet.value = PvWalletSummary(
            uid = uid,
            currentBalance = w?.optLong("current_balance", 0L) ?: 0L,
            totalEarned = w?.optLong("total_earned", 0L) ?: 0L,
            totalSpent = w?.optLong("total_spent", 0L) ?: 0L,
            availableBalance = w?.optLong("available_balance", 0L) ?: 0L,
            pendingBalance = w?.optLong("pending_balance", 0L) ?: 0L,
            bonusPercent = if (ent.canUsePremiumBenefits()) (config.bonusPercent ?: 2.0) else 0.0,
            updatedAtMs = w?.optLong("updated_at_ms", now) ?: now,
            isBackendVerified = true
        )

        val streak = userObj?.optInt("daily_streak", 0) ?: 0
        val canClaim = userObj?.optBoolean("can_claim_today", false) ?: false
        val sched = config.dailyRewardConfig.schedule
        val nextIdx = if (sched.isNotEmpty()) streak % sched.size else 0
        val serverNow = res.optLong("serverNowMs", now).takeIf { it > 0L } ?: now
        val nextClaimAt = res.optLong("nextClaimAtMs", 0L)
        val offset = serverNow - System.currentTimeMillis()
        _dailyClaimState.value = config.dailyRewardConfig.copy(
            canClaimToday = canClaim,
            currentStreak = streak,
            todayReward = sched.getOrNull(nextIdx),
            nextReward = sched.getOrNull(if (sched.isNotEmpty()) (nextIdx + 1) % sched.size else 0),
            isBackendConfigured = true,
            serverNowMs = serverNow,
            nextClaimAtMs = nextClaimAt,
            serverClockOffsetMs = offset
        )

        _watchEarnStatus.value = WatchEarnStatus(
            enabled = config.watchEarnConfig.enabled,
            dailyEarnedPoints = userObj?.optLong("watch_daily_earned", 0L) ?: 0L,
            dailyLimitPoints = config.watchEarnConfig.dailyEarningLimit,
            qualifyingMinutesToday = userObj?.optInt("watch_minutes_today", 0) ?: 0,
            isBackendConfigured = true
        )

        val adsToday = userObj?.optInt("ads_daily_count", 0) ?: 0
        val adCdObj = res.optJSONObject("adCooldown")
        val serverNowMs = res.optLong("serverNowMs", System.currentTimeMillis())
        val serverRemSec = if (adCdObj != null) {
            adCdObj.optLong("remainingSeconds", 0L).coerceAtLeast(0L)
        } else {
            val lastAdMs = userObj?.optLong("last_ad_at_ms", 0L) ?: 0L
            val cdSec = config.adRewardConfig.cooldownSeconds ?: 0L
            if (lastAdMs > 0L && cdSec > 0L) {
                val exp = lastAdMs + cdSec * 1000L
                if (exp > serverNowMs) ((exp - serverNowMs + 999L) / 1000L) else 0L
            } else 0L
        }
        val elapsedDeadlineMs = if (serverRemSec > 0L) {
            android.os.SystemClock.elapsedRealtime() + serverRemSec * 1000L
        } else 0L
        if (serverRemSec > 0L) {
            uiPrefs.edit()
                .putLong("ad_cd_expires_utc_ms", serverNowMs + serverRemSec * 1000L)
                .putLong("ad_cd_saved_elapsed_ms", android.os.SystemClock.elapsedRealtime())
                .apply()
        } else {
            uiPrefs.edit().remove("ad_cd_expires_utc_ms").remove("ad_cd_saved_elapsed_ms").apply()
        }

        _adRewardStatus.value = AdRewardStatus(
            enabled = config.adRewardConfig.enabled,
            cooldownRemainingSeconds = serverRemSec,
            cooldownExpiresAtElapsedMs = elapsedDeadlineMs,
            dailyRemainingCount = config.adRewardConfig.dailyLimit?.let { (it - adsToday).coerceAtLeast(0) },
            perUserRemainingCount = config.adRewardConfig.perUserLimit,
            isSdkAvailable = true,
            isBackendConfigured = true
        )

        _storeItems.value = RedeemStorePolicy.filterAllowedStoreItems(parseStoreItems(res.optJSONArray("storeItems")))
        _galleryItems.value = if (ent.canUseNpVipGallery()) parseGalleryItems(res.optJSONArray("galleryItems")) else emptyList()
        _transactions.value = parseTransactions(res.optJSONArray("transactions"), uid)
        _membershipHistory.value = parseMembershipHistory(res.optJSONArray("membershipHistory"))
        _redeemHistory.value = parseRedeemHistory(res.optJSONArray("redeemHistory"))
        _storeHistory.value = parseStoreHistory(res.optJSONArray("storeHistory"))

        val devs = parseDevices(res.optJSONArray("devices"))
        _deviceState.value = DeviceManagementState(
            policy = config.deviceLimitPolicy,
            activeDevices = devs.filter { it.status == "ACTIVE" },
            loginHistory = emptyList(),
            isBackendEnforced = true
        )

        ent
    }

    suspend fun authorizeDownloadDestination(
        episodeId: String,
        mediaType: String?
    ): DownloadDestination {
        val currentUser = authManager.currentUser
        if (currentUser == null || currentUser.isAnonymous || authManager.isGuest) {
            throw SecurityException("Downloads require a Premium or NP-VIP account.")
        }
        if (authManager.checkDownloadEligibility() !is DownloadEligibility.Eligible) {
            throw SecurityException("Downloads are disabled for this account.")
        }
        val ent = refreshAll(forceConfigRefresh = false)
        val effTier = ent.effectiveTier()
        if (effTier != MembershipTier.PREMIUM && effTier != MembershipTier.NP_VIP) {
            throw SecurityException("Downloads are available for Premium and NP-VIP members only.")
        }
        val authRes = CloudflareApiClient.post(
            context,
            "/v1/downloads/authorize",
            JSONObject().apply {
                put("episodeId", episodeId)
                if (!mediaType.isNullOrBlank()) put("mediaType", mediaType)
            }
        )
        if (!authRes.optBoolean("ok", false) || !authRes.optBoolean("authorized", false)) {
            throw SecurityException(authRes.optString("error", "Downloads are available for Premium and NP-VIP members only."))
        }
        val serverDest = authRes.optString("destination", "")
        return if (serverDest == DownloadDestination.PUBLIC_MEDIA_STORAGE.name) {
            DownloadDestination.PUBLIC_MEDIA_STORAGE
        } else {
            DownloadDestinationPolicy.resolveDestination(ent)
        }
    }

    suspend fun claimDailyReward(): MembershipOpResult<DailyClaimResult> = runMutation("daily_claim") {
        val user = authManager.currentUser
        if (user == null || authManager.isGuest || user.isAnonymous) {
            return@runMutation MembershipOpResult.Error(
                code = "LOGIN_REQUIRED",
                message = "Please log in to claim Daily Bonus."
            )
        }
        val res = CloudflareApiClient.post(context, "/v1/rewards/daily/claim")
        if (res.optBoolean("ok", false)) {
            refreshAll(forceConfigRefresh = true)
            MembershipOpResult.Success(
                DailyClaimResult(
                    success = true,
                    code = res.optString("code", "CLAIMED"),
                    message = res.optString("message", "Reward claimed!"),
                    pointsAwarded = res.optLong("pointsAwarded", 0L),
                    bonusPoints = res.optLong("bonusPoints", 0L),
                    premiumDaysAwarded = res.optInt("premiumDaysAwarded", 0),
                    newStreak = res.optInt("newStreak", 1),
                    txId = res.optString("txId")
                )
            )
        } else {
            MembershipOpResult.Error(
                code = res.optString("code", "DAILY_CLAIM_FAILED"),
                message = res.optString("error", "Unable to claim daily reward.")
            )
        }
    }

    suspend fun submitWatchEarnHeartbeat(@Suppress("UNUSED_PARAMETER") event: WatchEarnTracker.QualifyingWatchEvent): MembershipOpResult<WatchEarnHeartbeatResponseDto> =
        MembershipOpResult.Success(
            WatchEarnHeartbeatResponseDto(
                accepted = false,
                pointsAwarded = 0L,
                dailyEarned = _watchEarnStatus.value.dailyEarnedPoints,
                dailyLimit = _watchEarnStatus.value.dailyLimitPoints,
                message = "Manual claim required in Watch to Earn Roadmap."
            )
        )

    fun syncAdCooldown(remainingSeconds: Long, serverNowMs: Long = System.currentTimeMillis()) {
        val rem = remainingSeconds.coerceAtLeast(0L)
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val deadlineElapsed = if (rem > 0L) nowElapsed + rem * 1000L else 0L
        if (rem > 0L) {
            uiPrefs.edit()
                .putLong("ad_cd_expires_utc_ms", serverNowMs + rem * 1000L)
                .putLong("ad_cd_saved_elapsed_ms", nowElapsed)
                .apply()
        } else {
            uiPrefs.edit().remove("ad_cd_expires_utc_ms").remove("ad_cd_saved_elapsed_ms").apply()
        }
        _adRewardStatus.value = _adRewardStatus.value.copy(
            cooldownRemainingSeconds = rem,
            cooldownExpiresAtElapsedMs = deadlineElapsed,
        )
    }

    suspend fun verifyAdReward(adSessionId: String, @Suppress("UNUSED_PARAMETER") verificationToken: String): MembershipOpResult<AdRewardVerifyResponseDto> =
        runMutation("ad_$adSessionId") {
            val res = CloudflareApiClient.post(context, "/v1/rewards/ads/verify", JSONObject().put("adSessionId", adSessionId))
            if (res.optBoolean("ok", false) && res.optBoolean("verified", false)) {
                refreshAll(forceConfigRefresh = true)
                MembershipOpResult.Success(
                    AdRewardVerifyResponseDto(
                        verified = true,
                        pointsAwarded = res.optLong("pointsAwarded", 0L),
                        bonusPoints = res.optLong("bonusPoints", 0L),
                        txId = res.optString("txId"),
                        message = res.optString("message", "Ad reward credited!")
                    )
                )
            } else {
                MembershipOpResult.Error(
                    code = res.optString("code", "AD_VERIFY_FAILED"),
                    message = res.optString("error", "Unable to verify ad reward.")
                )
            }
        }

    suspend fun submitRedeemCode(rawCode: String): MembershipOpResult<RedeemCodeResult> {
        val clean = rawCode.trim()
        if (clean.isEmpty()) return MembershipOpResult.Error("INVALID_CODE", "Enter a valid code.")
        return runMutation("redeem_${clean.hashCode()}") {
            val res = CloudflareApiClient.post(context, "/v1/redeem/code", JSONObject().put("code", clean))
            if (res.optBoolean("ok", false)) {
                refreshAll(forceConfigRefresh = true)
                val tier = res.optString("membershipTier").takeIf { it.isNotBlank() && it != "null" }?.let { MembershipTier.fromWire(it) }
                val days = res.optInt("membershipDays", 0)
                MembershipOpResult.Success(
                    RedeemCodeResult(
                        success = true,
                        message = res.optString("message", "Code redeemed!"),
                        codeMasked = res.optString("codeMasked", MembershipRedaction.maskRedeemCode(clean)),
                        rewardType = RedeemRewardType.fromWire(res.optString("rewardType")),
                        pointsAwarded = res.optLong("pointsAwarded", 0L),
                        bonusPoints = res.optLong("bonusPoints", 0L),
                        premiumDaysAwarded = if (tier == MembershipTier.PREMIUM) days else 0,
                        npVipDaysAwarded = if (tier == MembershipTier.NP_VIP) days else 0,
                        customRewardLabel = null,
                        referenceId = res.optString("txId").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            } else {
                MembershipOpResult.Error(
                    code = res.optString("code", "REDEEM_FAILED"),
                    message = res.optString("error", "Redeem failed.")
                )
            }
        }
    }

    suspend fun redeemStoreItem(item: RedeemStoreItem): MembershipOpResult<StoreRedeemResponseDto> =
        runMutation("store_${item.id}") {
            val res = CloudflareApiClient.post(context, "/v1/store/redeem", JSONObject().put("itemId", item.id))
            if (res.optBoolean("ok", false)) {
                refreshAll(forceConfigRefresh = true)
                MembershipOpResult.Success(
                    StoreRedeemResponseDto(
                        success = true,
                        message = res.optString("message", "Redeemed ${item.name}!"),
                        referenceId = res.optString("orderId").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            } else {
                MembershipOpResult.Error(
                    code = res.optString("code", "STORE_FAILED"),
                    message = res.optString("error", "Unable to redeem store item.")
                )
            }
        }

    suspend fun logoutDeviceSession(session: DeviceSessionInfo): MembershipOpResult<String> =
        runMutation("logout_${session.sessionId}") {
            val res = CloudflareApiClient.delete(context, "/v1/devices/${session.sessionId}")
            if (res.optBoolean("ok", false)) {
                refreshAll(forceConfigRefresh = true)
                MembershipOpResult.Success("Device session removed.")
            } else {
                MembershipOpResult.Error("SESSION_LOGOUT_FAILED", res.optString("error", "Failed to remove device."))
            }
        }

    suspend fun downloadPermittedGalleryImage(
        item: GalleryItem,
        httpClient: okhttp3.OkHttpClient = CloudflareApiClient.httpClient,
        imageWriter: suspend (title: String, mimeType: String, bytes: ByteArray) -> String = { title, mime, bytes ->
            com.example.data.download.AndroidMediaStoreVideoWriter.saveGalleryImageToPublicPictures(
                context = context,
                title = title,
                mimeType = mime,
                bytes = bytes
            ).getOrThrow()
        },
        onProgress: (Float) -> Unit = {}
    ): MembershipOpResult<String> {
        val ent = refreshAll(forceConfigRefresh = false)
        if (!ent.canUseNpVipGallery()) {
            return MembershipOpResult.Error("NP_VIP_REQUIRED", "NP-VIP membership required.")
        }
        return try {
            onProgress(0.3f)
            val req = Request.Builder().url(item.imageUrl).get().build()
            val bytes = kotlinx.coroutines.withContext(Dispatchers.IO) {
                httpClient.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                    r.body?.bytes() ?: throw IllegalStateException("Empty image")
                }
            }
            val savedPath = imageWriter(item.title, "image/jpeg", bytes)
            onProgress(1f)
            MembershipOpResult.Success("Saved to Gallery ($savedPath)")
        } catch (e: Exception) {
            Log.e(TAG, "Gallery download failed", e)
            MembershipOpResult.Error("GALLERY_DOWNLOAD_FAILED", e.message ?: "Download failed.")
        }
    }

    private suspend fun <T> runMutation(key: String, block: suspend () -> MembershipOpResult<T>): MembershipOpResult<T> {
        if (!inFlightMutations.add(key)) {
            return MembershipOpResult.Error("REQUEST_IN_FLIGHT", "Please wait, request already in progress.")
        }
        return try {
            block()
        } finally {
            inFlightMutations.remove(key)
        }
    }

    private fun parseConfig(obj: JSONObject?): DynamicMembershipConfig {
        if (obj == null) return DynamicMembershipConfig()
        val pt = obj.optJSONObject("pointConfig")
        val daily = obj.optJSONObject("dailyRewardConfig")
        val watch = obj.optJSONObject("watchEarnConfig")
        val ad = obj.optJSONObject("adRewardConfig")
        val dev = obj.optJSONObject("deviceLimitPolicy")

        val schedArr = daily?.optJSONArray("schedule")
        val sched = mutableListOf<DailyRewardItem>()
        if (schedArr != null) {
            for (i in 0 until schedArr.length()) {
                val s = schedArr.optJSONObject(i) ?: continue
                sched.add(
                    DailyRewardItem(
                        dayIndex = s.optInt("dayIndex", i + 1),
                        rewardType = DailyRewardType.fromWire(s.optString("rewardType")),
                        points = s.optLong("points", 0L),
                        premiumDays = s.optInt("premiumDays", 0),
                        label = s.optString("label")
                    )
                )
            }
        }

        val featArr = obj.optJSONArray("membershipFeatures")
        val features = mutableListOf<MembershipFeatureSpec>()
        if (featArr != null) {
            for (i in 0 until featArr.length()) {
                val f = featArr.optJSONObject(i) ?: continue
                features.add(
                    MembershipFeatureSpec(
                        tier = MembershipTier.fromWire(f.optString("tier")),
                        title = f.optString("title"),
                        description = f.optString("description"),
                        enabled = f.optBoolean("enabled", true)
                    )
                )
            }
        }

        return DynamicMembershipConfig(
            configVersion = obj.optLong("configVersion", 1L),
            updatedAtMs = obj.optLong("updatedAtMs", 0L),
            enforceHdQualityGate = obj.optBoolean("enforceHdQualityGate", true),
            bonusPercent = pt?.optDouble("premiumBonusPercent", 2.0) ?: 2.0,
            dailyRewardConfig = DailyClaimState(
                enabled = daily?.optBoolean("enabled", true) ?: true,
                timezone = daily?.optString("timezone", "Asia/Dhaka") ?: "Asia/Dhaka",
                streakResetPolicy = daily?.optString("streakResetPolicy", "RESET_ON_MISSED_DAY").orEmpty(),
                schedule = sched,
                isBackendConfigured = true
            ),
            watchEarnConfig = WatchEarnConfig(
                enabled = watch?.optBoolean("enabled", true) ?: true,
                rewardDurationSeconds = watch?.optLong("rewardDurationSeconds", 60L) ?: 60L,
                pointAmount = watch?.optLong("pointAmount", 10L) ?: 10L,
                minimumQualifyingSeconds = watch?.optLong("minimumQualifyingSeconds", 60L) ?: 60L,
                dailyEarningLimit = watch?.optLong("dailyEarningLimit", 300L) ?: 300L,
                rewardMode = watch?.optString("rewardMode", "PER_INTERVAL").orEmpty(),
                eligibleTiers = setOf(MembershipTier.NORMAL, MembershipTier.PREMIUM, MembershipTier.NP_VIP)
            ),
            adRewardConfig = AdRewardConfig(
                enabled = ad?.optBoolean("enabled", true) ?: true,
                adProvider = ad?.optString("adProvider", "admob").orEmpty(),
                adUnitId = ad?.optString("adUnitId").orEmpty(),
                optionalAdUrl = ad?.optString("optionalAdUrl")?.takeIf { it.isNotBlank() && it != "null" },
                rewardPoints = ad?.optLong("rewardPoints", 25L) ?: 25L,
                dailyLimit = ad?.optInt("dailyLimit", 5),
                perUserLimit = ad?.optInt("perUserLimit", 100),
                cooldownSeconds = ad?.optLong("cooldownSeconds", 120L) ?: 120L,
                requiresServerSideVerification = true
            ),
            deviceLimitPolicy = DeviceLimitPolicy(
                restrictionsEnabled = dev?.optBoolean("restrictionsEnabled", true) ?: true,
                maxDevicesNormal = dev?.optInt("maxDevicesNormal", 2),
                maxDevicesPremium = dev?.optInt("maxDevicesPremium", 3),
                maxDevicesNpVip = dev?.optInt("maxDevicesNpVip", 5)
            ),
            saveInPhoneStorageConfig = (obj.optJSONObject("saveInPhoneStorageConfig")
                ?: obj.optJSONObject("saveInPhoneStorage")).let { sc ->
                SaveInPhoneStorageConfig(
                    globalEnabled = sc?.optBoolean("globalEnabled", sc.optBoolean("enabled", true)) ?: true,
                    premiumEnabled = sc?.optBoolean("premiumEnabled", true) ?: true,
                    npVipEnabled = sc?.optBoolean("npVipEnabled", true) ?: true
                )
            },
            featureSpecs = features,
            npVipInfoSummary = obj.optString("npVipInfoSummary")
        )
    }

    fun canUseSaveInPhoneStorage(nowMs: Long = System.currentTimeMillis()): Boolean {
        val ent = _entitlement.value
        if (!ent.isAuthoritative || ent.effectiveStatus(nowMs) != MembershipStatus.ACTIVE) {
            return false
        }
        val tier = ent.effectiveTier(nowMs)
        return _dynamicConfig.value.saveInPhoneStorageConfig.isTierEligible(tier)
    }

    suspend fun verifySaveInPhoneStorageEligibility(): Result<Unit> {
        refreshAll(forceConfigRefresh = true)
        val ent = _entitlement.value
        val cfg = _dynamicConfig.value.saveInPhoneStorageConfig
        if (!cfg.globalEnabled) {
            return Result.failure(IllegalStateException("Save in Phone Storage is currently disabled by Admin."))
        }
        if (!ent.isAuthoritative || ent.effectiveStatus() != MembershipStatus.ACTIVE) {
            return Result.failure(IllegalStateException("Premium or NP-VIP membership is required."))
        }
        val tier = ent.effectiveTier()
        if (!cfg.isTierEligible(tier)) {
            val msg = when (tier) {
                MembershipTier.NORMAL -> "Upgrade to Premium or NP-VIP to save videos in phone storage."
                MembershipTier.PREMIUM -> "Save in Phone Storage is currently disabled for Premium users."
                MembershipTier.NP_VIP -> "Save in Phone Storage is currently disabled for NP users."
            }
            return Result.failure(IllegalStateException(msg))
        }
        return Result.success(Unit)
    }

    private fun parseStoreItems(arr: org.json.JSONArray?): List<RedeemStoreItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<RedeemStoreItem>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            list.add(
                RedeemStoreItem(
                    id = s.optString("id"),
                    name = s.optString("name"),
                    description = s.optString("description"),
                    imageUrl = s.optString("image_url").takeIf { it.isNotBlank() && it != "null" },
                    category = StoreCategory.fromWire(s.optString("category")),
                    rewardType = s.optString("reward_type", "PREMIUM"),
                    pvCoinPrice = s.optLong("pv_coin_price", 100L),
                    durationDays = s.optInt("duration_days", 0).takeIf { it > 0 },
                    stockRemaining = s.optInt("stock_remaining", 100),
                    perUserLimit = s.optInt("per_user_limit", 5),
                    status = s.optString("status", "ACTIVE")
                )
            )
        }
        return list
    }

    private fun parseGalleryItems(arr: org.json.JSONArray?): List<GalleryItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<GalleryItem>()
        for (i in 0 until arr.length()) {
            val g = arr.optJSONObject(i) ?: continue
            list.add(
                GalleryItem(
                    id = g.optString("id"),
                    title = g.optString("title"),
                    description = g.optString("description"),
                    category = g.optString("category", "Wallpapers"),
                    imageUrl = g.optString("image_url"),
                    thumbnailUrl = g.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" },
                    downloadable = g.optInt("downloadable", 1) == 1,
                    enabled = g.optInt("enabled", 1) == 1,
                    requiredTier = MembershipTier.fromWire(g.optString("required_tier"))
                )
            )
        }
        return list
    }

    private fun parseTransactions(arr: org.json.JSONArray?, uid: String): List<PvTransaction> {
        if (arr == null) return emptyList()
        val list = mutableListOf<PvTransaction>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            list.add(
                PvTransaction(
                    txId = d.optString("tx_id"),
                    userId = d.optString("user_id", uid),
                    type = PvTransactionType.fromWire(d.optString("tx_type")),
                    source = PvTransactionSource.fromWire(d.optString("source")),
                    baseAmount = d.optLong("base_amount", 0L),
                    bonusAmount = d.optLong("bonus_amount", 0L),
                    finalAmount = d.optLong("final_amount", 0L),
                    timestampMs = d.optLong("timestamp_ms", 0L),
                    status = d.optString("status", "COMPLETED"),
                    referenceId = d.optString("reference_id"),
                    note = d.optString("note").takeIf { it.isNotBlank() && it != "null" }
                )
            )
        }
        return list
    }

    private fun parseMembershipHistory(arr: org.json.JSONArray?): List<MembershipHistoryItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<MembershipHistoryItem>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            list.add(
                MembershipHistoryItem(
                    id = d.optString("id"),
                    tier = MembershipTier.fromWire(d.optString("tier")),
                    action = d.optString("action"),
                    status = d.optString("status"),
                    source = d.optString("source"),
                    sourceLabel = d.optString("source_label"),
                    startedAtMs = d.optLong("started_at_ms", 0L).takeIf { it > 0 },
                    expiresAtMs = d.optLong("expires_at_ms", 0L).takeIf { it > 0 },
                    createdAtMs = d.optLong("created_at_ms", 0L),
                    actorNote = d.optString("actor_note").takeIf { it.isNotBlank() && it != "null" }
                )
            )
        }
        return list
    }

    private fun parseRedeemHistory(arr: org.json.JSONArray?): List<RedeemHistoryItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<RedeemHistoryItem>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            list.add(
                RedeemHistoryItem(
                    id = d.optString("id"),
                    codeMasked = d.optString("code_masked"),
                    rewardType = RedeemRewardType.fromWire(d.optString("reward_type")),
                    rewardSummary = d.optString("reward_summary"),
                    pointsAwarded = d.optLong("points_awarded", 0L),
                    membershipDays = d.optInt("membership_days", 0),
                    redeemedAtMs = d.optLong("redeemed_at_ms", 0L),
                    status = d.optString("status", "COMPLETED"),
                    referenceId = d.optString("reference_id")
                )
            )
        }
        return list
    }

    private fun parseStoreHistory(arr: org.json.JSONArray?): List<RedeemStoreHistoryItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<RedeemStoreHistoryItem>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            list.add(
                RedeemStoreHistoryItem(
                    id = d.optString("id"),
                    itemId = d.optString("item_id"),
                    itemName = d.optString("item_name"),
                    pvCoinSpent = d.optLong("pv_coin_spent", 0L),
                    rewardSummary = d.optString("reward_summary"),
                    status = d.optString("status", "COMPLETED"),
                    redeemedAtMs = d.optLong("redeemed_at_ms", 0L),
                    referenceId = d.optString("reference_id")
                )
            )
        }
        return list
    }

    private fun parseDevices(arr: org.json.JSONArray?): List<DeviceSessionInfo> {
        if (arr == null) return emptyList()
        val list = mutableListOf<DeviceSessionInfo>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val brand = d.optString("device_brand")
            val model = d.optString("device_model")
            val name = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android Device" }
            val androidVer = d.optString("android_version")
            list.add(
                DeviceSessionInfo(
                    sessionId = d.optString("session_id"),
                    installationId = d.optString("installation_id"),
                    deviceName = name,
                    platform = if (androidVer.isNotBlank()) "Android $androidVer" else "Android",
                    appVersion = d.optString("app_version_name").takeIf { it.isNotBlank() && it != "null" },
                    lastActiveAtMs = d.optLong("last_active_at", 0L),
                    isCurrentDevice = d.optString("installation_id") == com.example.data.firebase.InstallationManager.getInstance(context).installationId,
                    status = d.optString("activity_status", "ACTIVE")
                )
            )
        }
        return list
    }

    companion object {
        private const val TAG = "MembershipRepository"
        private const val KEY_GOLDEN_THEME_OPT_IN = "golden_theme_opt_in"

        @Volatile
        private var instance: MembershipRepository? = null

        fun getInstance(context: Context): MembershipRepository {
            return instance ?: synchronized(this) {
                instance ?: MembershipRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
