package com.example.data.membership

import android.content.Context
import com.example.ads.AdPlacementRegistry
import com.example.ads.GlobalAdManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AdLifecycleState {
    data object Idle : AdLifecycleState
    data object Loading : AdLifecycleState
    data class Showing(val secondsRemaining: Int) : AdLifecycleState
    data object Verifying : AdLifecycleState
    data class Success(val message: String, val pointsAwarded: Long) : AdLifecycleState
    data class Failed(val message: String) : AdLifecycleState
}

/**
 * Manages Rewarded Ad lifecycle with 15s load timeout, non-blocking loading UI,
 * duplicate-credit protection, and verified completion before backend SSV crediting.
 */
class AdRewardManager private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val membershipRepo by lazy { MembershipRepository.getInstance(context) }

    private val _state = MutableStateFlow<AdLifecycleState>(AdLifecycleState.Idle)
    val state: StateFlow<AdLifecycleState> = _state.asStateFlow()

    private val creditedSessions = LinkedHashSet<String>()

    fun startRewardedAdFlow() {
        val current = _state.value
        if (current is AdLifecycleState.Loading ||
            current is AdLifecycleState.Showing ||
            current is AdLifecycleState.Verifying
        ) {
            return
        }

        val adConfig = membershipRepo.dynamicConfig.value.adRewardConfig
        val adStatus = membershipRepo.adRewardStatus.value
        if (!adConfig.enabled || !adStatus.isBackendConfigured) {
            _state.value = AdLifecycleState.Failed("Rewarded ads are currently unavailable.")
            return
        }
        if (adStatus.cooldownRemainingSeconds > 0) {
            _state.value = AdLifecycleState.Failed("Please wait ${adStatus.cooldownRemainingSeconds}s before the next ad.")
            return
        }
        if (adStatus.dailyRemainingCount != null && adStatus.dailyRemainingCount <= 0) {
            _state.value = AdLifecycleState.Failed("Daily ad limit reached. Try again tomorrow.")
            return
        }

        scope.launch {
            _state.value = AdLifecycleState.Loading
            val globalAdManager = GlobalAdManager.getInstance(context)
            val snap = globalAdManager.configRepository.refresh(force = true)
            // Update server cooldown if returned by /v1/ads/config
            snap.cooldown?.let { cd ->
                membershipRepo.syncAdCooldown(cd.remainingSeconds.toLong(), snap.serverNowMs.takeIf { it > 0L } ?: System.currentTimeMillis())
                if (cd.remainingSeconds > 0) {
                    _state.value = AdLifecycleState.Failed("Cooldown active: please wait ${cd.remainingSeconds}s.")
                    return@launch
                }
            }
            val resolved = globalAdManager.resolveForPlacement(AdPlacementRegistry.ADS_EARN)
            if (resolved == null) {
                _state.value = AdLifecycleState.Failed("Watch-to-Earn ads are currently disabled or capped for your account.")
                return@launch
            }

            val gameId = snap.config.appId.trim().ifBlank { snap.unityAds.gameId.trim() }
            if (!com.example.ads.AdConfigurationValidator.isValidAppId(gameId)) {
                _state.value = AdLifecycleState.Failed("Unity Game ID is not configured.")
                return@launch
            }

            val sessionId = globalAdManager.configRepository.createRewardSession(
                placementId = resolved.placementId,
                adUnitId = resolved.adUnitId,
            )
            if (sessionId.isNullOrBlank()) {
                _state.value = AdLifecycleState.Failed("Could not create server reward session.")
                return@launch
            }
            val uid = context.getSharedPreferences("pv_cf_auth_prefs", Context.MODE_PRIVATE)
                .getString("uid", null)?.takeIf { it.isNotBlank() }
            val isTest = snap.config.environment.equals("TEST", ignoreCase = true)

            val onShowingCb: () -> Unit = { _state.value = AdLifecycleState.Showing(0) }
            val onRewardEarnedCb: (Int) -> Unit = { rewardAmount ->
                if (!creditedSessions.add(sessionId)) {
                    _state.value = AdLifecycleState.Failed("Duplicate ad session blocked.")
                } else {
                    scope.launch {
                        _state.value = AdLifecycleState.Verifying
                        if (isTest) {
                            globalAdManager.unityAdsManager.updateStatus(com.example.ads.UnityAdsSdkStatus.TEST_MODE)
                            _state.value = AdLifecycleState.Failed("Test ad completed (TEST mode never credits real PV Coins).")
                            return@launch
                        }
                        var verifyJson: org.json.JSONObject? = null
                        for (attempt in 1..3) {
                            verifyJson = runCatching {
                                globalAdManager.configRepository.verifyRewardCompletion(
                                    adSessionId = sessionId,
                                    placementId = resolved.placementId,
                                    adUnitId = resolved.adUnitId,
                                    rewardAmount = rewardAmount,
                                )
                            }.getOrNull()
                            if (verifyJson != null && verifyJson.optBoolean("ok", false)) break
                            if (verifyJson?.optBoolean("pendingS2S", false) == true && attempt < 3) {
                                kotlinx.coroutines.delay(2000L)
                            } else {
                                break
                            }
                        }

                        if (verifyJson != null && verifyJson.optBoolean("ok", false)) {
                            globalAdManager.unityAdsManager.updateStatus(com.example.ads.UnityAdsSdkStatus.VERIFIED)
                            val pts = verifyJson.optLong("pointsAwarded", 0L)
                            val msg = verifyJson.optString("message", "Earned +$pts PV Coins!")
                            val cdObj = verifyJson.optJSONObject("cooldown")
                            val srvNow = verifyJson.optLong("serverNowMs", System.currentTimeMillis())
                            if (cdObj != null) {
                                membershipRepo.syncAdCooldown(cdObj.optLong("remainingSeconds", 0L), srvNow)
                            }
                            runCatching { membershipRepo.refreshAll(forceConfigRefresh = false) }
                            _state.value = AdLifecycleState.Success(message = msg, pointsAwarded = pts)
                        } else {
                            creditedSessions.remove(sessionId)
                            globalAdManager.unityAdsManager.updateStatus(com.example.ads.UnityAdsSdkStatus.FAILED)
                            val cdObj = verifyJson?.optJSONObject("cooldown")
                            if (cdObj != null) {
                                membershipRepo.syncAdCooldown(
                                    cdObj.optLong("remainingSeconds", 0L),
                                    verifyJson.optLong("serverNowMs", System.currentTimeMillis())
                                )
                            }
                            val errMsg = verifyJson?.optString("error")
                                ?: "Failed to verify ad reward with server."
                            _state.value = AdLifecycleState.Failed(errMsg)
                        }
                    }
                }
            }
            val onDismissWithoutRewardCb: () -> Unit = {
                _state.value = AdLifecycleState.Failed("Ad was closed before earning the reward.")
            }
            val onFailedCb: (String) -> Unit = { errMsg ->
                _state.value = AdLifecycleState.Failed(errMsg)
            }
            val timeoutMs = snap.config.requestTimeoutMs.coerceAtLeast(10_000L)

            globalAdManager.unityAdsManager.loadAndShowRewarded(
                gameId = gameId,
                placementId = resolved.placementId,
                unityPlacementId = resolved.adUnitId,
                userId = uid,
                adSessionId = sessionId,
                testMode = isTest,
                timeoutMs = timeoutMs,
                onShowing = onShowingCb,
                onRewardEarned = onRewardEarnedCb,
                onDismissWithoutReward = onDismissWithoutRewardCb,
                onFailed = onFailedCb,
            )
        }
    }

    fun dismissOrReset() {
        _state.value = AdLifecycleState.Idle
    }

    companion object {
        @Volatile
        private var instance: AdRewardManager? = null

        fun getInstance(context: Context): AdRewardManager =
            instance ?: synchronized(this) {
                instance ?: AdRewardManager(context.applicationContext).also { instance = it }
            }
    }
}
