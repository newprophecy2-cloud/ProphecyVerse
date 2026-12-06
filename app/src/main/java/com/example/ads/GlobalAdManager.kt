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

    val adMobManager = AdMobManager(appContext) { placementId, format, unitId, event, errCode, errMsg ->
        if (event == AdEventType.IMPRESSION) {
            frequencyController.recordShown(placementId, format)
        }
        if (event == AdEventType.LOADED || event == AdEventType.IMPRESSION) {
            fallbackManager.recordSuccess(placementId)
            routingEngine.recordSuccess("admob")
        } else if (event == AdEventType.FAILED) {
            fallbackManager.recordFailure(placementId)
            routingEngine.recordFailure("admob", errCode == "3", snapshot.value.routing)
        }
        scope.launch {
            configRepository.reportEvent(placementId, format, unitId, event, errCode, errMsg)
        }
    }

    val routingEngine: AdRoutingEngine = AdRoutingEngine(
        mapOf(
            "admob" to AdMobProviderAdapter(adMobManager),
            "applovin" to MediationAdapterDescriptor(
                providerId = "applovin",
                displayName = "AppLovin (AdMob Mediation)",
                supportedFormats = setOf(AdFormat.BANNER, AdFormat.NATIVE, AdFormat.INTERSTITIAL, AdFormat.REWARDED),
                adapterClassName = "com.google.ads.mediation.applovin.AppLovinMediationAdapter",
            ),
            "unity_ads" to MediationAdapterDescriptor(
                providerId = "unity_ads",
                displayName = "Unity Ads (AdMob Mediation)",
                supportedFormats = setOf(AdFormat.BANNER, AdFormat.INTERSTITIAL, AdFormat.REWARDED),
                adapterClassName = "com.google.ads.mediation.unity.UnityMediationAdapter",
            ),
        )
    )

    fun initialize(activity: Activity) {
        adMobManager.registerActivity(activity)
        adMobManager.initializeSdk()
        scope.launch {
            val snap = configRepository.refresh(force = true)
            consentManager.gatherConsent(activity, snap.config.consentRequired) {
                if (snap.config.preloadEnabled) {
                    preloadCriticalAds(snap)
                }
            }
        }
    }

    fun refreshConfig(force: Boolean = true) {
        scope.launch {
            val snap = configRepository.refresh(force = force)
            if (snap.config.preloadEnabled) {
                preloadCriticalAds(snap)
            }
        }
    }

    fun onActivityResumed(activity: Activity, isPlayerActive: Boolean) {
        adMobManager.registerActivity(activity)
        if (!isPlayerActive) {
            maybeShowAppOpen()
        }
    }

    fun onActivityDestroyed(activity: Activity) {
        adMobManager.unregisterActivity(activity)
    }

    fun resolveForPlacement(placementId: String, overrideTier: AdAccountTier? = null): ResolvedAdRequest? {
        val snap = snapshot.value
        val resolved = resolver.resolve(placementId, snap, overrideTier) ?: return null
        val rule = snap.userRules[overrideTier ?: snap.effectiveTier]
            ?: snap.userRules[AdAccountTier.GUEST]
            ?: AdUserRule(AdAccountTier.GUEST)
        if (!frequencyController.canShow(resolved, snap.config, rule)) return null
        if (!fallbackManager.shouldAllowRetry(placementId, snap.config.retryMaxAttempts)) return null
        if (routingEngine.resolveProviderChain(resolved.format, snap).isEmpty()) return null
        return resolved
    }

    private fun preloadCriticalAds(snap: RemoteAdConfigSnapshot) {
        resolver.resolve(AdPlacementRegistry.APP_OPENING, snap)?.let {
            adMobManager.loadAppOpen(it.placementId, it.adUnitId)
        }
    }

    fun maybeShowAppOpen(): Boolean {
        val resolved = resolveForPlacement(AdPlacementRegistry.APP_OPENING) ?: return false
        return adMobManager.showAppOpenIfReady(resolved.placementId, resolved.adUnitId)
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
