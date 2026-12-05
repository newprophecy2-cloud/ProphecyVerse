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
            globalAdManager.configRepository.refresh(force = false)
            val resolved = globalAdManager.resolveForPlacement(AdPlacementRegistry.ADS_EARN)
            if (resolved == null) {
                _state.value = AdLifecycleState.Failed("Rewarded ads are currently disabled or capped for your account.")
                return@launch
            }

            val sessionId = "ad_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val uid = context.getSharedPreferences("pv_cf_auth_prefs", Context.MODE_PRIVATE)
                .getString("uid", null)?.takeIf { it.isNotBlank() }

            globalAdManager.adMobManager.loadAndShowRewarded(
                placementId = resolved.placementId,
                adUnitId = resolved.adUnitId,
                userId = uid,
                adSessionId = sessionId,
                timeoutMs = globalAdManager.snapshot.value.config.requestTimeoutMs.coerceAtLeast(10_000L),
                onShowing = {
                    _state.value = AdLifecycleState.Showing(0)
                },
                onRewardEarned = { rewardAmount ->
                    if (!creditedSessions.add(sessionId)) {
                        _state.value = AdLifecycleState.Failed("Duplicate ad session blocked.")
                        return@loadAndShowRewarded
                    }
                    scope.launch {
                        _state.value = AdLifecycleState.Verifying
                        val verifyJson = runCatching {
                            globalAdManager.configRepository.verifyRewardCompletion(
                                adSessionId = sessionId,
                                placementId = resolved.placementId,
                                adUnitId = resolved.adUnitId,
                                rewardAmount = rewardAmount,
                            )
                        }.getOrNull()

                        if (verifyJson != null && verifyJson.optBoolean("ok", false)) {
                            val pts = verifyJson.optLong("pointsAwarded", 0L)
                            val msg = verifyJson.optString("message", "Earned +$pts PV Coins!")
                            runCatching { membershipRepo.refreshAll(forceConfigRefresh = false) }
                            _state.value = AdLifecycleState.Success(message = msg, pointsAwarded = pts)
                        } else {
                            creditedSessions.remove(sessionId)
                            val errMsg = verifyJson?.optString("error")
                                ?: "Failed to verify ad reward with server."
                            _state.value = AdLifecycleState.Failed(errMsg)
                        }
                    }
                },
                onDismissWithoutReward = {
                    _state.value = AdLifecycleState.Failed("Ad was closed before earning the reward.")
                },
                onFailed = { errMsg ->
                    _state.value = AdLifecycleState.Failed(errMsg)
                },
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
