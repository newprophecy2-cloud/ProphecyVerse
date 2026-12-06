package com.example.ads

import android.app.Activity
import android.content.Context
import android.view.View
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsLoadOptions
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

class UnityAdsDirectProvider(
    context: Context,
    private val onEvent: (placementId: String, format: AdFormat, adUnitId: String, event: AdEventType, errCode: String?, errMsg: String?) -> Unit,
) : IndependentAdProvider {
    private val appContext = context.applicationContext

    override val providerId: String = "unity_ads"
    override val displayName: String = "Unity Ads Direct"
    override val sdkVersion: String = "4.12.5"
    override val supportedFormats: Set<AdFormat> = setOf(
        AdFormat.BANNER,
        AdFormat.INTERSTITIAL,
        AdFormat.REWARDED,
    )

    override fun isSdkAvailable(): Boolean = true
    override fun isInitialized(): Boolean = UnityAds.isInitialized
    override fun initialize() = initialize(null, true)

    override fun initialize(appIdOrKey: String?, testMode: Boolean, onReady: (Boolean, String?) -> Unit) {
        if (UnityAds.isInitialized) {
            onReady(true, null)
            return
        }
        val gameId = appIdOrKey?.trim().orEmpty()
        if (gameId.isBlank()) {
            onReady(false, "Unity Game ID not configured.")
            return
        }
        UnityAds.initialize(appContext, gameId, testMode, object : IUnityAdsInitializationListener {
            override fun onInitializationComplete() = onReady(true, null)
            override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError, message: String) {
                onReady(false, "${error.name}: $message")
            }
        })
    }

    override fun createBannerView(
        activity: Activity,
        placementId: String,
        unitId: String,
        onLoaded: () -> Unit,
        onImpression: () -> Unit,
        onClicked: () -> Unit,
        onFailed: (String) -> Unit,
    ): View? {
        if (!UnityAds.isInitialized || unitId.isBlank()) {
            onFailed("Unity Ads not initialized or Placement ID missing.")
            return null
        }
        onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.REQUEST, null, null)
        return BannerView(activity, unitId, UnityBannerSize(320, 50)).apply {
            listener = object : BannerView.Listener() {
                override fun onBannerLoaded(bannerAdView: BannerView) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.LOADED, null, null)
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.IMPRESSION, null, null)
                    onLoaded()
                    onImpression()
                }
                override fun onBannerClick(bannerAdView: BannerView) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.CLICK, null, null)
                    onClicked()
                }
                override fun onBannerFailedToLoad(bannerAdView: BannerView, errorInfo: BannerErrorInfo) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.FAILED, errorInfo.errorCode.name, errorInfo.errorMessage)
                    onFailed("${errorInfo.errorCode.name}: ${errorInfo.errorMessage}")
                }
            }
            load()
        }
    }

    override fun loadAndShowRewarded(
        activity: Activity,
        placementId: String,
        unitId: String,
        userId: String?,
        sessionId: String,
        timeoutMs: Long,
        onShowing: () -> Unit,
        onRewardEarned: (Int) -> Unit,
        onDismissWithoutReward: () -> Unit,
        onFailed: (String) -> Unit,
    ) {
        if (!UnityAds.isInitialized || unitId.isBlank()) {
            onFailed("Unity Ads not initialized or Placement ID missing.")
            return
        }
        onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.REQUEST, null, null)
        UnityAds.load(unitId, UnityAdsLoadOptions(), object : IUnityAdsLoadListener {
            override fun onUnityAdsAdLoaded(loadedPlacementId: String) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.LOADED, null, null)
                UnityAds.show(activity, loadedPlacementId, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                    override fun onUnityAdsShowFailure(pId: String, error: UnityAds.UnityAdsShowError, message: String) {
                        onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.FAILED, error.name, message)
                        onFailed("Unity show failed (${error.name}): $message")
                    }
                    override fun onUnityAdsShowStart(pId: String) {
                        onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.IMPRESSION, null, null)
                        onShowing()
                    }
                    override fun onUnityAdsShowClick(pId: String) {
                        onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.CLICK, null, null)
                    }
                    override fun onUnityAdsShowComplete(pId: String, state: UnityAds.UnityAdsShowCompletionState) {
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                            onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.REWARD_EARNED, null, null)
                            onRewardEarned(1)
                        } else {
                            onDismissWithoutReward()
                        }
                    }
                })
            }

            override fun onUnityAdsFailedToLoad(pId: String, error: UnityAds.UnityAdsLoadError, message: String) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.FAILED, error.name, message)
                onFailed("Unity load failed (${error.name}): $message")
            }
        })
    }
}
