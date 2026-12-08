package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.unity3d.mediation.LevelPlay
import com.unity3d.mediation.LevelPlayAdError
import com.unity3d.mediation.LevelPlayAdInfo
import com.unity3d.mediation.LevelPlayAdSize
import com.unity3d.mediation.LevelPlayConfiguration
import com.unity3d.mediation.LevelPlayInitError
import com.unity3d.mediation.LevelPlayInitListener
import com.unity3d.mediation.LevelPlayInitRequest
import com.unity3d.mediation.banner.LevelPlayBannerAdView
import com.unity3d.mediation.banner.LevelPlayBannerAdViewListener
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAd
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAdListener
import com.unity3d.mediation.rewarded.LevelPlayReward
import com.unity3d.mediation.rewarded.LevelPlayRewardedAd
import com.unity3d.mediation.rewarded.LevelPlayRewardedAdListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

enum class LevelPlaySdkStatus(val label: String) {
    NOT_CONFIGURED("NOT CONFIGURED"),
    CONFIGURED("CONFIGURED"),
    INITIALIZING("INITIALIZING"),
    READY("READY"),
    LOADING("LOADING"),
    LOADED("LOADED"),
    DISPLAYED("DISPLAYED"),
    COMPLETED("COMPLETED"),
    VERIFIED("VERIFIED"),
    FAILED("FAILED"),
    NO_FILL("NO FILL"),
    TEST_MODE("TEST MODE"),
}

/**
 * Dynamic Unity LevelPlay SDK manager.
 * Zero hardcoded App Keys, Ad Unit IDs, or Placement IDs: every identifier comes from
 * RemoteAdConfigRepository (Cloudflare Worker + D1).
 */
class LevelPlayAdManager(
    private val appContext: Context,
    private val onEvent: (
        placementId: String,
        format: AdFormat,
        adUnitId: String,
        event: AdEventType,
        errorCode: String?,
        errorMessage: String?,
    ) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var initializedAppKey: String? = null

    @Volatile
    private var isSdkInitialized: Boolean = false

    @Volatile
    private var isSdkInitializing: Boolean = false

    @Volatile
    var isTestMode: Boolean = false
        private set

    private val _sdkStatus = MutableStateFlow(LevelPlaySdkStatus.NOT_CONFIGURED)
    val sdkStatus: StateFlow<LevelPlaySdkStatus> = _sdkStatus.asStateFlow()

    private val pendingInitCallbacks = mutableListOf<(Boolean, String?) -> Unit>()
    private val interstitialAds = mutableMapOf<String, LevelPlayInterstitialAd>()

    fun registerActivity(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    fun unregisterActivity(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    fun updateStatus(status: LevelPlaySdkStatus) {
        _sdkStatus.value = status
    }

    fun initializeSdk(
        appKey: String,
        userId: String? = null,
        testMode: Boolean = false,
        onComplete: ((Boolean, String?) -> Unit)? = null,
    ) {
        val cleanKey = appKey.trim()
        if (!AdConfigurationValidator.isValidAppId(cleanKey)) {
            Log.w(TAG, "LevelPlay init skipped: remote App Key missing or invalid")
            _sdkStatus.value = LevelPlaySdkStatus.NOT_CONFIGURED
            onComplete?.invoke(false, "Unity LevelPlay App Key is not configured.")
            return
        }

        isTestMode = testMode

        if (isSdkInitialized && initializedAppKey == cleanKey) {
            _sdkStatus.value = if (testMode) LevelPlaySdkStatus.TEST_MODE else LevelPlaySdkStatus.READY
            onComplete?.invoke(true, null)
            return
        }

        mainHandler.post {
            if (isSdkInitialized && initializedAppKey == cleanKey) {
                onComplete?.invoke(true, null)
                return@post
            }

            if (onComplete != null) {
                pendingInitCallbacks.add(onComplete)
            }

            if (isSdkInitializing) {
                return@post
            }

            isSdkInitializing = true
            _sdkStatus.value = LevelPlaySdkStatus.INITIALIZING
            Log.i(TAG, "Initializing Unity LevelPlay SDK v${LevelPlay.getSdkVersion()} with remote App Key (len=${cleanKey.length}, testMode=$testMode)")

            LevelPlay.setAdaptersDebug(testMode)
            LevelPlay.setConsent(true)
            if (testMode) {
                LevelPlay.setMetaData("is_test_suite", "enable")
            }

            val builder = LevelPlayInitRequest.Builder(cleanKey)
            if (!userId.isNullOrBlank()) {
                builder.withUserId(userId)
            }
            val initRequest = builder.build()

            LevelPlay.init(appContext, initRequest, object : LevelPlayInitListener {
                override fun onInitSuccess(configuration: LevelPlayConfiguration) {
                    mainHandler.post {
                        isSdkInitializing = false
                        isSdkInitialized = true
                        initializedAppKey = cleanKey
                        _sdkStatus.value = if (isTestMode) LevelPlaySdkStatus.TEST_MODE else LevelPlaySdkStatus.READY
                        Log.i(TAG, "Unity LevelPlay SDK initialized successfully (isAdQualityEnabled=${configuration.isAdQualityEnabled})")
                        currentActivityRef?.get()?.let { act ->
                            runCatching { LevelPlay.validateIntegration(act) }
                        }
                        val callbacks = pendingInitCallbacks.toList()
                        pendingInitCallbacks.clear()
                        callbacks.forEach { it(true, null) }
                    }
                }

                override fun onInitFailed(error: LevelPlayInitError) {
                    mainHandler.post {
                        isSdkInitializing = false
                        isSdkInitialized = false
                        _sdkStatus.value = LevelPlaySdkStatus.FAILED
                        Log.e(TAG, "Unity LevelPlay init failed [${error.errorCode}]: ${error.errorMessage}")
                        val callbacks = pendingInitCallbacks.toList()
                        pendingInitCallbacks.clear()
                        callbacks.forEach { it(false, "${error.errorMessage} (${error.errorCode})") }
                    }
                }
            })
        }
    }

    fun loadAndShowRewarded(
        appKey: String,
        placementId: String,
        adUnitId: String,
        userId: String?,
        adSessionId: String,
        testMode: Boolean = false,
        timeoutMs: Long = 15_000L,
        onShowing: () -> Unit,
        onRewardEarned: (Int) -> Unit,
        onDismissWithoutReward: () -> Unit,
        onFailed: (String) -> Unit,
    ) {
        val cleanUnit = adUnitId.trim()
        if (!AdConfigurationValidator.isValidAdUnitId(cleanUnit)) {
            _sdkStatus.value = LevelPlaySdkStatus.NOT_CONFIGURED
            onFailed("Rewarded Ad Unit ID is not configured.")
            return
        }

        val activity = currentActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            _sdkStatus.value = LevelPlaySdkStatus.FAILED
            onFailed("No active screen available to display rewarded ad.")
            return
        }

        initializeSdk(appKey, userId, testMode) { initOk, initErr ->
            if (!initOk) {
                onFailed(initErr ?: "Unity LevelPlay SDK failed to initialize.")
                return@initializeSdk
            }

            mainHandler.post {
                val finished = AtomicBoolean(false)
                val rewardedEarned = AtomicBoolean(false)
                var timeoutRunnable: Runnable? = null

                fun cancelTimeout() {
                    timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    timeoutRunnable = null
                }

                val rewardedAd = LevelPlayRewardedAd(cleanUnit)

                timeoutRunnable = Runnable {
                    if (finished.compareAndSet(false, true)) {
                        _sdkStatus.value = LevelPlaySdkStatus.FAILED
                        onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.FAILED, "TIMEOUT", "Rewarded ad load timed out")
                        onFailed("Ad timed out while loading. Please try again.")
                    }
                }
                mainHandler.postDelayed(timeoutRunnable!!, timeoutMs.coerceIn(5_000L, 25_000L))

                _sdkStatus.value = LevelPlaySdkStatus.LOADING
                onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.REQUEST, null, null)

                rewardedAd.setListener(object : LevelPlayRewardedAdListener {
                    override fun onAdLoaded(adInfo: LevelPlayAdInfo) {
                        cancelTimeout()
                        if (finished.get()) return
                        Log.i(TAG, "Rewarded ad loaded unit=$cleanUnit network=${adInfo.adNetwork} instance=${adInfo.adUnitId}")
                        _sdkStatus.value = LevelPlaySdkStatus.LOADED
                        onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.LOADED, null, adInfo.adNetwork)

                        val active = currentActivityRef?.get()
                        if (active == null || active.isFinishing || active.isDestroyed) {
                            if (finished.compareAndSet(false, true)) {
                                _sdkStatus.value = LevelPlaySdkStatus.FAILED
                                onFailed("Screen closed before ad could be displayed.")
                            }
                            return
                        }

                        if (!rewardedAd.isAdReady) {
                            if (finished.compareAndSet(false, true)) {
                                _sdkStatus.value = LevelPlaySdkStatus.NO_FILL
                                onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.FAILED, "NOT_READY", "Rewarded ad not ready")
                                onFailed("Ad is not ready yet. Please try again.")
                            }
                            return
                        }

                        Log.i(TAG, "Showing LevelPlay Rewarded Ad unit=$cleanUnit session=$adSessionId")
                        rewardedAd.showAd(active, placementId)
                    }

                    override fun onAdLoadFailed(error: LevelPlayAdError) {
                        cancelTimeout()
                        Log.e(TAG, "Rewarded ad load failed unit=$cleanUnit code=${error.errorCode} msg=${error.errorMessage}")
                        if (finished.compareAndSet(false, true)) {
                            val isNoFill = error.errorMessage.contains("no fill", ignoreCase = true) ||
                                error.errorCode == 509
                            _sdkStatus.value = if (isNoFill) LevelPlaySdkStatus.NO_FILL else LevelPlaySdkStatus.FAILED
                            onEvent(
                                placementId,
                                AdFormat.REWARDED,
                                cleanUnit,
                                AdEventType.FAILED,
                                error.errorCode.toString(),
                                error.errorMessage,
                            )
                            onFailed("No ad available right now: ${error.errorMessage} (${error.errorCode})")
                        }
                    }

                    override fun onAdDisplayed(adInfo: LevelPlayAdInfo) {
                        Log.i(TAG, "Rewarded ad displayed unit=$cleanUnit network=${adInfo.adNetwork}")
                        _sdkStatus.value = LevelPlaySdkStatus.DISPLAYED
                        onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.IMPRESSION, null, adInfo.adNetwork)
                        onShowing()
                    }

                    override fun onAdDisplayFailed(error: LevelPlayAdError, adInfo: LevelPlayAdInfo) {
                        if (finished.compareAndSet(false, true)) {
                            _sdkStatus.value = LevelPlaySdkStatus.FAILED
                            onEvent(
                                placementId,
                                AdFormat.REWARDED,
                                cleanUnit,
                                AdEventType.FAILED,
                                error.errorCode.toString(),
                                error.errorMessage,
                            )
                            onFailed("Failed to display ad: ${error.errorMessage}")
                        }
                    }

                    override fun onAdClicked(adInfo: LevelPlayAdInfo) {
                        onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.CLICK, null, adInfo.adNetwork)
                    }

                    override fun onAdRewarded(reward: LevelPlayReward, adInfo: LevelPlayAdInfo) {
                        Log.i(TAG, "Rewarded ad completed unit=$cleanUnit reward=${reward.name}:${reward.amount}")
                        rewardedEarned.set(true)
                        _sdkStatus.value = LevelPlaySdkStatus.COMPLETED
                        val amt = reward.amount.coerceAtLeast(1)
                        onEvent(placementId, AdFormat.REWARDED, cleanUnit, AdEventType.REWARD_EARNED, null, "${reward.name}:$amt")
                    }

                    override fun onAdClosed(adInfo: LevelPlayAdInfo) {
                        if (finished.compareAndSet(false, true)) {
                            if (rewardedEarned.get()) {
                                onRewardEarned(1)
                            } else {
                                _sdkStatus.value = LevelPlaySdkStatus.READY
                                onDismissWithoutReward()
                            }
                        }
                    }
                })

                rewardedAd.loadAd()
            }
        }
    }

    fun loadAndShowInterstitial(
        appKey: String,
        placementId: String,
        adUnitId: String,
        onClosed: (() -> Unit)? = null,
        onFailed: ((String) -> Unit)? = null,
    ) {
        val cleanUnit = adUnitId.trim()
        if (!AdConfigurationValidator.isValidAdUnitId(cleanUnit)) {
            onFailed?.invoke("Interstitial Ad Unit ID is not configured.")
            return
        }
        val activity = currentActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onFailed?.invoke("No active screen.")
            return
        }
        initializeSdk(appKey) { ok, err ->
            if (!ok) {
                onFailed?.invoke(err ?: "LevelPlay SDK init failed")
                return@initializeSdk
            }
            mainHandler.post {
                val interstitial = interstitialAds.getOrPut(cleanUnit) { LevelPlayInterstitialAd(cleanUnit) }
                onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.REQUEST, null, null)
                interstitial.setListener(object : LevelPlayInterstitialAdListener {
                    override fun onAdLoaded(adInfo: LevelPlayAdInfo) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.LOADED, null, adInfo.adNetwork)
                        val active = currentActivityRef?.get()
                        if (active != null && !active.isFinishing && interstitial.isAdReady) {
                            interstitial.showAd(active, placementId)
                        }
                    }

                    override fun onAdLoadFailed(error: LevelPlayAdError) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.FAILED, error.errorCode.toString(), error.errorMessage)
                        onFailed?.invoke(error.errorMessage)
                    }

                    override fun onAdDisplayed(adInfo: LevelPlayAdInfo) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.IMPRESSION, null, adInfo.adNetwork)
                    }

                    override fun onAdDisplayFailed(error: LevelPlayAdError, adInfo: LevelPlayAdInfo) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.FAILED, error.errorCode.toString(), error.errorMessage)
                        onFailed?.invoke(error.errorMessage)
                    }

                    override fun onAdClicked(adInfo: LevelPlayAdInfo) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanUnit, AdEventType.CLICK, null, adInfo.adNetwork)
                    }

                    override fun onAdClosed(adInfo: LevelPlayAdInfo) {
                        onClosed?.invoke()
                    }
                })
                interstitial.loadAd()
            }
        }
    }

    fun createBannerAdView(
        context: Context,
        appKey: String,
        placementId: String,
        adUnitId: String,
        onLoaded: () -> Unit,
        onFailed: () -> Unit,
    ): LevelPlayBannerAdView {
        val cleanUnit = adUnitId.trim()
        val bannerConfig = LevelPlayBannerAdView.Config.Builder()
            .setAdSize(LevelPlayAdSize.BANNER)
            .setPlacementName(placementId)
            .build()
        val bannerView = LevelPlayBannerAdView(context, cleanUnit, bannerConfig)
        bannerView.bannerListener = object : LevelPlayBannerAdViewListener {
            override fun onAdLoaded(adInfo: LevelPlayAdInfo) {
                onEvent(placementId, AdFormat.BANNER, cleanUnit, AdEventType.LOADED, null, adInfo.adNetwork)
                onEvent(placementId, AdFormat.BANNER, cleanUnit, AdEventType.IMPRESSION, null, adInfo.adNetwork)
                onLoaded()
            }

            override fun onAdLoadFailed(error: LevelPlayAdError) {
                onEvent(placementId, AdFormat.BANNER, cleanUnit, AdEventType.FAILED, error.errorCode.toString(), error.errorMessage)
                onFailed()
            }

            override fun onAdClicked(adInfo: LevelPlayAdInfo) {
                onEvent(placementId, AdFormat.BANNER, cleanUnit, AdEventType.CLICK, null, adInfo.adNetwork)
            }
        }
        onEvent(placementId, AdFormat.BANNER, cleanUnit, AdEventType.REQUEST, null, null)
        initializeSdk(appKey) { ok, _ ->
            if (ok) {
                mainHandler.post { bannerView.loadAd() }
            } else {
                mainHandler.post { onFailed() }
            }
        }
        return bannerView
    }

    companion object {
        private const val TAG = "LevelPlayAdManager"
    }
}
