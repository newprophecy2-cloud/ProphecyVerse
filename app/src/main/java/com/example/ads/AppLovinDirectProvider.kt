package com.example.ads

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import com.applovin.mediation.MaxAd
import com.applovin.mediation.MaxAdViewAdListener
import com.applovin.mediation.MaxError
import com.applovin.mediation.MaxReward
import com.applovin.mediation.MaxRewardedAdListener
import com.applovin.mediation.ads.MaxAdView
import com.applovin.mediation.ads.MaxRewardedAd
import com.applovin.sdk.AppLovinSdk
import com.applovin.sdk.AppLovinSdkInitializationConfiguration
import java.util.concurrent.atomic.AtomicBoolean

class AppLovinDirectProvider(
    context: Context,
    private val onEvent: (placementId: String, format: AdFormat, adUnitId: String, event: AdEventType, errCode: String?, errMsg: String?) -> Unit,
) : IndependentAdProvider {
    private val appContext = context.applicationContext
    private val initialized = AtomicBoolean(false)
    private val initializing = AtomicBoolean(false)

    override val providerId: String = "applovin"
    override val displayName: String = "AppLovin Direct"
    override val sdkVersion: String = "13.0.1"
    override val supportedFormats: Set<AdFormat> = setOf(
        AdFormat.BANNER,
        AdFormat.INTERSTITIAL,
        AdFormat.REWARDED,
        AdFormat.NATIVE,
    )

    override fun isSdkAvailable(): Boolean = true
    override fun isInitialized(): Boolean = initialized.get()
    override fun initialize() = initialize(null, false)

    override fun initialize(appIdOrKey: String?, testMode: Boolean, onReady: (Boolean, String?) -> Unit) {
        if (initialized.get()) {
            onReady(true, null)
            return
        }
        val sdkKey = appIdOrKey?.trim().orEmpty()
        if (sdkKey.isBlank()) {
            onReady(false, "AppLovin SDK Key not configured.")
            return
        }
        if (!initializing.compareAndSet(false, true)) return

        runCatching {
            val initConfig = AppLovinSdkInitializationConfiguration.builder(sdkKey, appContext)
                .build()
            AppLovinSdk.getInstance(appContext).initialize(initConfig) {
                initialized.set(true)
                initializing.set(false)
                onReady(true, null)
            }
        }.onFailure {
            initializing.set(false)
            onReady(false, it.message)
        }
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
        if (!initialized.get() || unitId.isBlank()) {
            onFailed("AppLovin not initialized or Ad Unit missing.")
            return null
        }
        onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.REQUEST, null, null)
        return MaxAdView(unitId, appContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (50 * appContext.resources.displayMetrics.density).toInt(),
            )
            setListener(object : MaxAdViewAdListener {
                override fun onAdLoaded(ad: MaxAd) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.LOADED, null, null)
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.IMPRESSION, null, null)
                    onLoaded()
                    onImpression()
                }
                override fun onAdLoadFailed(adUnitId: String, error: MaxError) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.FAILED, error.code.toString(), error.message)
                    onFailed("${error.code}: ${error.message}")
                }
                override fun onAdDisplayed(ad: MaxAd) {}
                override fun onAdHidden(ad: MaxAd) {}
                override fun onAdClicked(ad: MaxAd) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.CLICK, null, null)
                    onClicked()
                }
                override fun onAdDisplayFailed(ad: MaxAd, error: MaxError) {
                    onEvent(placementId, AdFormat.BANNER, unitId, AdEventType.FAILED, error.code.toString(), error.message)
                }
                override fun onAdExpanded(ad: MaxAd) {}
                override fun onAdCollapsed(ad: MaxAd) {}
            })
            loadAd()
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
        if (!initialized.get() || unitId.isBlank()) {
            onFailed("AppLovin not initialized or Ad Unit missing.")
            return
        }
        onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.REQUEST, null, null)
        val rewarded = MaxRewardedAd.getInstance(unitId, activity)
        var earned = false
        var rewardAmt = 1
        rewarded.setListener(object : MaxRewardedAdListener {
            override fun onAdLoaded(ad: MaxAd) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.LOADED, null, null)
                rewarded.showAd(activity)
            }
            override fun onAdLoadFailed(adUnitId: String, error: MaxError) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.FAILED, error.code.toString(), error.message)
                onFailed("AppLovin load failed (${error.code}): ${error.message}")
            }
            override fun onAdDisplayed(ad: MaxAd) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.IMPRESSION, null, null)
                onShowing()
            }
            override fun onAdHidden(ad: MaxAd) {
                if (earned) {
                    onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.REWARD_EARNED, null, null)
                    onRewardEarned(rewardAmt)
                } else {
                    onDismissWithoutReward()
                }
            }
            override fun onAdClicked(ad: MaxAd) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.CLICK, null, null)
            }
            override fun onAdDisplayFailed(ad: MaxAd, error: MaxError) {
                onEvent(placementId, AdFormat.REWARDED, unitId, AdEventType.FAILED, error.code.toString(), error.message)
                onFailed("AppLovin display failed (${error.code}): ${error.message}")
            }
            override fun onUserRewarded(ad: MaxAd, reward: MaxReward) {
                earned = true
                rewardAmt = reward.amount.coerceAtLeast(1)
            }
        })
        rewarded.loadAd()
    }
}
