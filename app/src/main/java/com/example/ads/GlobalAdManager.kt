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

    val levelPlayManager = LevelPlayAdManager(appContext) { placementId, format, unitId, event, errCode, errMsg ->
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

    val sdkStatus: StateFlow<LevelPlaySdkStatus> = levelPlayManager.sdkStatus

    fun initialize(activity: Activity) {
        levelPlayManager.registerActivity(activity)
        val userId = appContext.getSharedPreferences("pv_cf_auth_prefs", Context.MODE_PRIVATE)
            .getString("uid", null)?.takeIf { it.isNotBlank() }

        scope.launch {
            val snap = configRepository.refresh(force = true)
            consentManager.gatherConsent(activity, snap.config.consentRequired) {
                val appKey = snap.config.appId.trim()
                val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
                if (snap.config.globalEnabled && !snap.config.emergencyKillSwitch && AdConfigurationValidator.isValidAppId(appKey)) {
                    levelPlayManager.initializeSdk(appKey = appKey, userId = userId, testMode = isTest)
                } else {
                    levelPlayManager.updateStatus(LevelPlaySdkStatus.NOT_CONFIGURED)
                }
            }
        }
    }

    fun refreshConfig(force: Boolean = true) {
        val userId = appContext.getSharedPreferences("pv_cf_auth_prefs", Context.MODE_PRIVATE)
            .getString("uid", null)?.takeIf { it.isNotBlank() }
        scope.launch {
            val snap = configRepository.refresh(force = force)
            val appKey = snap.config.appId.trim()
            val isTest = snap.config.environment.equals("TEST", ignoreCase = true)
            if (snap.config.globalEnabled && !snap.config.emergencyKillSwitch && AdConfigurationValidator.isValidAppId(appKey)) {
                levelPlayManager.initializeSdk(appKey = appKey, userId = userId, testMode = isTest)
            }
        }
    }

    fun onActivityResumed(activity: Activity, isPlayerActive: Boolean) {
        levelPlayManager.registerActivity(activity)
    }

    fun onActivityDestroyed(activity: Activity) {
        levelPlayManager.unregisterActivity(activity)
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
