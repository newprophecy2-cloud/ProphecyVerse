package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

class AdMobManager(
    context: Context,
    private val onEvent: (placementId: String, format: AdFormat, adUnitId: String, event: AdEventType, errCode: String?, errMsg: String?) -> Unit,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val initialized = AtomicBoolean(false)

    @Volatile
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var cachedInterstitial: InterstitialAd? = null
    @Volatile
    private var isInterstitialLoading = false

    @Volatile
    private var cachedRewarded: RewardedAd? = null
    @Volatile
    private var isRewardedLoading = false

    @Volatile
    private var cachedRewardedInterstitial: RewardedInterstitialAd? = null
    @Volatile
    private var isRewardedInterstitialLoading = false

    @Volatile
    private var cachedAppOpen: AppOpenAd? = null
    @Volatile
    private var appOpenLoadedAtMs: Long = 0L
    @Volatile
    private var isAppOpenLoading = false

    fun initializeSdk() {
        if (!initialized.compareAndSet(false, true)) return
        runCatching {
            MobileAds.initialize(appContext) { status ->
                Log.d(TAG, "AdMob MobileAds initialized: ${status.adapterStatusMap.keys}")
            }
        }.onFailure {
            initialized.set(false)
            Log.e(TAG, "AdMob init error: ${it.message}")
        }
    }

    fun registerActivity(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    fun unregisterActivity(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    fun currentActivity(): Activity? {
        val act = currentActivityRef?.get() ?: return null
        return if (act.isFinishing || act.isDestroyed) null else act
    }

    fun createBannerAdView(
        context: Context,
        placementId: String,
        adUnitId: String,
        onLoaded: () -> Unit,
        onFailed: (String) -> Unit,
    ): AdView {
        initializeSdk()
        onEvent(placementId, AdFormat.BANNER, adUnitId, AdEventType.REQUEST, null, null)
        return AdView(context).apply {
            setAdSize(AdSize.BANNER)
            this.adUnitId = adUnitId
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    onEvent(placementId, AdFormat.BANNER, adUnitId, AdEventType.LOADED, null, null)
                    onLoaded()
                }

                override fun onAdImpression() {
                    onEvent(placementId, AdFormat.BANNER, adUnitId, AdEventType.IMPRESSION, null, null)
                }

                override fun onAdClicked() {
                    onEvent(placementId, AdFormat.BANNER, adUnitId, AdEventType.CLICK, null, null)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    onEvent(placementId, AdFormat.BANNER, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                    onFailed("${error.code}: ${error.message}")
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }

    fun loadNativeAd(
        placementId: String,
        adUnitId: String,
        onLoaded: (NativeAd) -> Unit,
        onFailed: (String) -> Unit,
    ) {
        initializeSdk()
        onEvent(placementId, AdFormat.NATIVE, adUnitId, AdEventType.REQUEST, null, null)
        val loader = AdLoader.Builder(appContext, adUnitId)
            .forNativeAd { nativeAd ->
                onEvent(placementId, AdFormat.NATIVE, adUnitId, AdEventType.LOADED, null, null)
                onLoaded(nativeAd)
            }
            .withAdListener(object : AdListener() {
                override fun onAdImpression() {
                    onEvent(placementId, AdFormat.NATIVE, adUnitId, AdEventType.IMPRESSION, null, null)
                }

                override fun onAdClicked() {
                    onEvent(placementId, AdFormat.NATIVE, adUnitId, AdEventType.CLICK, null, null)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    onEvent(placementId, AdFormat.NATIVE, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                    onFailed("${error.code}: ${error.message}")
                }
            })
            .withNativeAdOptions(NativeAdOptions.Builder().build())
            .build()
        loader.loadAd(AdRequest.Builder().build())
    }

    fun preloadInterstitial(placementId: String, adUnitId: String, timeoutMs: Long = 8000L) {
        if (cachedInterstitial != null || isInterstitialLoading) return
        initializeSdk()
        isInterstitialLoading = true
        onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.REQUEST, null, null)

        val timeoutJob = scope.launch {
            delay(timeoutMs)
            if (isInterstitialLoading) isInterstitialLoading = false
        }

        InterstitialAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    timeoutJob.cancel()
                    isInterstitialLoading = false
                    cachedInterstitial = ad
                    onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.LOADED, null, null)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    timeoutJob.cancel()
                    isInterstitialLoading = false
                    cachedInterstitial = null
                    onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                }
            }
        )
    }

    fun showInterstitial(placementId: String, adUnitId: String, onDismissed: () -> Unit = {}): Boolean {
        val activity = currentActivity() ?: return false
        val ad = cachedInterstitial ?: run {
            preloadInterstitial(placementId, adUnitId)
            return false
        }
        cachedInterstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.IMPRESSION, null, null)
            }

            override fun onAdClicked() {
                onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.CLICK, null, null)
            }

            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(placementId, adUnitId)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                onEvent(placementId, AdFormat.INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                onDismissed()
            }
        }
        ad.show(activity)
        return true
    }

    fun loadAndShowRewarded(
        placementId: String,
        adUnitId: String,
        userId: String?,
        adSessionId: String,
        timeoutMs: Long = 10_000L,
        onShowing: () -> Unit,
        onRewardEarned: (Int) -> Unit,
        onDismissWithoutReward: () -> Unit,
        onFailed: (String) -> Unit,
    ) {
        val activity = currentActivity()
        if (activity == null) {
            onFailed("No active screen available to display ad.")
            return
        }
        initializeSdk()

        fun showAd(ad: RewardedAd) {
            if (!userId.isNullOrBlank()) {
                val ssv = ServerSideVerificationOptions.Builder()
                    .setUserId(userId)
                    .setCustomData(adSessionId)
                    .build()
                ad.setServerSideVerificationOptions(ssv)
            }
            var earned = false
            var rewardAmount = 1
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.IMPRESSION, null, null)
                    onShowing()
                }

                override fun onAdClicked() {
                    onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.CLICK, null, null)
                }

                override fun onAdDismissedFullScreenContent() {
                    if (earned) {
                        onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.REWARD_EARNED, null, null)
                        onRewardEarned(rewardAmount)
                    } else {
                        onDismissWithoutReward()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                    onFailed("Ad failed to display: ${error.message}")
                }
            }
            ad.show(activity) { rewardItem ->
                earned = true
                rewardAmount = rewardItem.amount
            }
        }

        val ready = cachedRewarded
        if (ready != null) {
            cachedRewarded = null
            showAd(ready)
            return
        }

        if (isRewardedLoading) {
            onFailed("Rewarded ad is already loading, please wait.")
            return
        }
        isRewardedLoading = true
        onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.REQUEST, null, null)

        var timedOut = false
        val timeoutJob = scope.launch {
            delay(timeoutMs)
            if (isRewardedLoading) {
                timedOut = true
                isRewardedLoading = false
                onFailed("Ad request timed out. Please try again.")
            }
        }

        RewardedAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    timeoutJob.cancel()
                    isRewardedLoading = false
                    if (timedOut) {
                        cachedRewarded = ad
                        return
                    }
                    onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.LOADED, null, null)
                    showAd(ad)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    timeoutJob.cancel()
                    isRewardedLoading = false
                    if (!timedOut) {
                        onEvent(placementId, AdFormat.REWARDED, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                        onFailed("No ad available right now (${error.code}).")
                    }
                }
            }
        )
    }

    fun preloadRewardedInterstitial(placementId: String, adUnitId: String) {
        if (cachedRewardedInterstitial != null || isRewardedInterstitialLoading) return
        initializeSdk()
        isRewardedInterstitialLoading = true
        onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.REQUEST, null, null)
        RewardedInterstitialAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) {
                    isRewardedInterstitialLoading = false
                    cachedRewardedInterstitial = ad
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.LOADED, null, null)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isRewardedInterstitialLoading = false
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                }
            }
        )
    }

    fun showRewardedInterstitial(
        placementId: String,
        adUnitId: String,
        onEarned: (Int) -> Unit,
        onDismiss: () -> Unit = {},
    ): Boolean {
        val activity = currentActivity() ?: return false
        val ad = cachedRewardedInterstitial ?: run {
            preloadRewardedInterstitial(placementId, adUnitId)
            return false
        }
        cachedRewardedInterstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.IMPRESSION, null, null)
            }

            override fun onAdDismissedFullScreenContent() {
                onDismiss()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                onDismiss()
            }
        }
        ad.show(activity) { item ->
            onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.REWARD_EARNED, null, null)
            onEarned(item.amount)
        }
        return true
    }

    fun loadAndShowRewardedInterstitial(
        placementId: String,
        adUnitId: String,
        userId: String?,
        adSessionId: String,
        timeoutMs: Long = 10_000L,
        onShowing: () -> Unit,
        onRewardEarned: (Int) -> Unit,
        onDismissWithoutReward: () -> Unit,
        onFailed: (String) -> Unit,
    ) {
        val activity = currentActivity()
        if (activity == null) {
            onFailed("No active screen available to display ad.")
            return
        }
        initializeSdk()

        fun showAd(ad: RewardedInterstitialAd) {
            if (!userId.isNullOrBlank()) {
                val ssv = ServerSideVerificationOptions.Builder()
                    .setUserId(userId)
                    .setCustomData(adSessionId)
                    .build()
                ad.setServerSideVerificationOptions(ssv)
            }
            var earned = false
            var rewardAmount = 1
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.IMPRESSION, null, null)
                    onShowing()
                }

                override fun onAdClicked() {
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.CLICK, null, null)
                }

                override fun onAdDismissedFullScreenContent() {
                    if (earned) {
                        onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.REWARD_EARNED, null, null)
                        onRewardEarned(rewardAmount)
                    } else {
                        onDismissWithoutReward()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                    onFailed("Ad failed to display: ${error.message}")
                }
            }
            ad.show(activity) { rewardItem ->
                earned = true
                rewardAmount = rewardItem.amount
            }
        }

        val ready = cachedRewardedInterstitial
        if (ready != null) {
            cachedRewardedInterstitial = null
            showAd(ready)
            return
        }

        if (isRewardedInterstitialLoading) {
            onFailed("Rewarded interstitial ad is already loading, please wait.")
            return
        }
        isRewardedInterstitialLoading = true
        onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.REQUEST, null, null)

        var timedOut = false
        val timeoutJob = scope.launch {
            delay(timeoutMs)
            if (isRewardedInterstitialLoading) {
                timedOut = true
                isRewardedInterstitialLoading = false
                onFailed("Ad request timed out. Please try again.")
            }
        }

        RewardedInterstitialAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) {
                    timeoutJob.cancel()
                    isRewardedInterstitialLoading = false
                    if (timedOut) {
                        cachedRewardedInterstitial = ad
                        return
                    }
                    onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.LOADED, null, null)
                    showAd(ad)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    timeoutJob.cancel()
                    isRewardedInterstitialLoading = false
                    if (!timedOut) {
                        onEvent(placementId, AdFormat.REWARDED_INTERSTITIAL, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                        onFailed("No ad available right now (${error.code}).")
                    }
                }
            }
        )
    }

    fun loadAppOpen(placementId: String, adUnitId: String) {
        val ageMs = System.currentTimeMillis() - appOpenLoadedAtMs
        if (cachedAppOpen != null && ageMs < 4 * 3600_000L) return
        if (isAppOpenLoading) return
        initializeSdk()
        isAppOpenLoading = true
        onEvent(placementId, AdFormat.APP_OPEN, adUnitId, AdEventType.REQUEST, null, null)
        AppOpenAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    isAppOpenLoading = false
                    cachedAppOpen = ad
                    appOpenLoadedAtMs = System.currentTimeMillis()
                    onEvent(placementId, AdFormat.APP_OPEN, adUnitId, AdEventType.LOADED, null, null)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isAppOpenLoading = false
                    onEvent(placementId, AdFormat.APP_OPEN, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                }
            }
        )
    }

    fun showAppOpenIfReady(placementId: String, adUnitId: String, onDismissed: () -> Unit = {}): Boolean {
        val activity = currentActivity() ?: return false
        val ad = cachedAppOpen ?: run {
            loadAppOpen(placementId, adUnitId)
            return false
        }
        if (System.currentTimeMillis() - appOpenLoadedAtMs >= 4 * 3600_000L) {
            cachedAppOpen = null
            loadAppOpen(placementId, adUnitId)
            return false
        }
        cachedAppOpen = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                onEvent(placementId, AdFormat.APP_OPEN, adUnitId, AdEventType.IMPRESSION, null, null)
            }

            override fun onAdDismissedFullScreenContent() {
                loadAppOpen(placementId, adUnitId)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                onEvent(placementId, AdFormat.APP_OPEN, adUnitId, AdEventType.FAILED, error.code.toString(), error.message)
                onDismissed()
            }
        }
        ad.show(activity)
        return true
    }

    fun release() {
        cachedInterstitial = null
        cachedRewarded = null
        cachedRewardedInterstitial = null
        cachedAppOpen = null
        currentActivityRef = null
    }

    companion object {
        private const val TAG = "AdMobManager"
    }
}
