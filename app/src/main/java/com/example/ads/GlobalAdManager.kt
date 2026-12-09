package com.example.ads

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class GlobalAdManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val configRepository = RemoteAdConfigRepository(appContext)
    val snapshot: StateFlow<RemoteAdConfigSnapshot> = configRepository.snapshot

    private val resolver = AdUnitResolver()
    private val frequencyController = AdFrequencyController(appContext)
    private val consentManager = AdConsentManager()
    private val fallbackManager = AdFallbackManager()

    val unityAdsManager = UnityAdsManager(appContext) { placementId, format, unitId, event, errCode, errMsg ->
        if (event == AdEventType.IMPRESSION) {
            frequencyController.recordShown(placementId, format)
        }
        if (event == AdEventType.LOADED || event == AdEventType.IMPRESSION) {
            fallbackManager.recordSuccess(placementId)
        } else if (event == AdEventType.FAILED) {
            fallbackManager.recordFailure(placementId)
        }
        scope.launch {
            configRepository.reportEvent(placementId, format, unitId, event, errCode, errMsg)
        }
    }

    val sdkStatus: StateFlow<UnityAdsSdkStatus> = unityAdsManager.sdkStatus

    fun initialize(activity: Activity) {
        unityAdsManager.registerActivity(activity)
        scope.launch {
            val snap = configRepository.refresh(force = true)
            consentManager.gatherConsent(activity, snap.config.consentRequired) {
                val gameId = snap.config.appId.trim().ifBlank { snap.unityAds.gameId.trim() }
                val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
                if (snap.config.globalEnabled && !snap.config.emergencyKillSwitch && AdConfigurationValidator.isValidAppId(gameId)) {
                    unityAdsManager.initializeSdk(gameId = gameId, testMode = isTest)
                    if (snap.config.preloadEnabled) {
                        preloadInterstitialIfAllowed(snap, gameId, isTest)
                    }
                } else {
                    unityAdsManager.updateStatus(UnityAdsSdkStatus.NOT_CONFIGURED)
                }
            }
        }
    }

    fun refreshConfig(force: Boolean = true) {
        scope.launch {
            val snap = configRepository.refresh(force = force)
            val gameId = snap.config.appId.trim().ifBlank { snap.unityAds.gameId.trim() }
            val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
            if (snap.config.globalEnabled && !snap.config.emergencyKillSwitch && AdConfigurationValidator.isValidAppId(gameId)) {
                unityAdsManager.initializeSdk(gameId = gameId, testMode = isTest)
                if (snap.config.preloadEnabled) {
                    preloadInterstitialIfAllowed(snap, gameId, isTest)
                }
            }
        }
    }

    fun onActivityResumed(activity: Activity, isPlayerActive: Boolean) {
        unityAdsManager.registerActivity(activity)
    }

    fun onActivityDestroyed(activity: Activity) {
        unityAdsManager.unregisterActivity(activity)
    }

    fun resolveForPlacement(placementId: String, overrideTier: AdAccountTier? = null): ResolvedAdRequest? {
        val snap = snapshot.value
        val resolved = resolver.resolve(placementId, snap, overrideTier) ?: return null
        val rule = snap.userRules[overrideTier ?: snap.effectiveTier]
            ?: snap.userRules[AdAccountTier.GUEST]
            ?: AdUserRule(AdAccountTier.GUEST)
        if (!frequencyController.canShow(resolved, snap.config, rule)) return null
        if (!fallbackManager.shouldAllowRetry(placementId, snap.config.retryMaxAttempts)) return null
        return resolved
    }

    private fun preloadInterstitialIfAllowed(
        snap: RemoteAdConfigSnapshot,
        gameId: String,
        isTest: Boolean,
        placementId: String = AdPlacementRegistry.INTERSTITIAL_PLAYER,
    ) {
        val resolved = resolveForPlacement(placementId) ?: return
        if (resolved.format != AdFormat.INTERSTITIAL) return
        unityAdsManager.preloadInterstitial(
            gameId = gameId,
            placementId = resolved.placementId,
            unityPlacementId = resolved.adUnitId,
            testMode = isTest,
        )
    }

    fun showInterstitialIfReady(
        placementId: String = AdPlacementRegistry.INTERSTITIAL_PLAYER,
        onContinue: () -> Unit,
    ) {
        val snap = snapshot.value
        val gameId = snap.config.appId.trim().ifBlank { snap.unityAds.gameId.trim() }
        val resolved = resolveForPlacement(placementId)
        if (resolved == null ||
            resolved.format != AdFormat.INTERSTITIAL ||
            !snap.config.globalEnabled ||
            snap.config.emergencyKillSwitch ||
            !AdConfigurationValidator.isValidAppId(gameId)
        ) {
            onContinue()
            return
        }
        val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
        unityAdsManager.showPreloadedInterstitialIfReady(
            gameId = gameId,
            placementId = resolved.placementId,
            unityPlacementId = resolved.adUnitId,
            testMode = isTest,
            onShown = {
                frequencyController.recordShown(resolved.placementId, AdFormat.INTERSTITIAL)
            },
            onContinue = onContinue,
        )
    }

    companion object {
        @Volatile
        private var INSTANCE: GlobalAdManager? = null

        fun getInstance(context: Context): GlobalAdManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: GlobalAdManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
