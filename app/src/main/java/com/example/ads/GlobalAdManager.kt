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

    private val eventReporter: (String, AdFormat, String, AdEventType, String?, String?) -> Unit =
        { placementId, format, unitId, event, errCode, errMsg ->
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

    val adMobManager = AdMobManager(appContext, eventReporter)
    val appLovinProvider = AppLovinDirectProvider(appContext, eventReporter)
    val unityAdsProvider = UnityAdsDirectProvider(appContext, eventReporter)
    val halalAdzProvider = HalalAdzConditionalProvider()
    val petalAdsProvider = PetalAdsConditionalProvider()
    val adMobProvider = AdMobProviderAdapter(adMobManager)

    val providers: Map<String, IndependentAdProvider> = mapOf(
        "admob" to adMobProvider,
        "applovin" to appLovinProvider,
        "unity_ads" to unityAdsProvider,
        "halaladz" to halalAdzProvider,
        "petal_ads" to petalAdsProvider,
    )

    val routingEngine: AdRoutingEngine = AdRoutingEngine(providers)

    fun initialize(activity: Activity) {
        adMobManager.registerActivity(activity)
        scope.launch {
            val snap = configRepository.refresh(force = true)
            initializeEnabledProviders(snap)
            consentManager.gatherConsent(activity, snap.config.consentRequired) {
                if (snap.config.preloadEnabled) {
                    preloadCriticalAds(snap)
                }
            }
        }
    }

    private fun initializeEnabledProviders(snap: RemoteAdConfigSnapshot) {
        for (ep in snap.enabledProviders) {
            if (!ep.enabled || ep.integrationStatus == "NOT_INTEGRATED") continue
            val provider = providers[ep.platformId] ?: continue
            if (!provider.isSdkAvailable()) continue
            provider.initialize(ep.appId, ep.testMode)
        }
    }

    fun refreshConfig(force: Boolean = true) {
        scope.launch {
            val snap = configRepository.refresh(force = force)
            initializeEnabledProviders(snap)
            if (snap.config.preloadEnabled) {
                preloadCriticalAds(snap)
            }
        }
    }

    fun resolveActiveProvider(format: AdFormat): IndependentAdProvider? {
        val snap = snapshot.value
        val chain = routingEngine.resolveProviderChain(format, snap)
        return chain.filterIsInstance<IndependentAdProvider>().firstOrNull { it.isInitialized() }
            ?: chain.filterIsInstance<IndependentAdProvider>().firstOrNull()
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
