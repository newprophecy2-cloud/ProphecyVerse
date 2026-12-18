package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsLoadOptions
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.ads.metadata.PlayerMetaData
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

enum class UnityAdsSdkStatus(val label: String) {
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
 * Standalone Unity Ads SDK manager (com.unity3d.ads:unity-ads).
 * Zero hardcoded Game IDs or Placement IDs: all identifiers are fetched dynamically from
 * RemoteAdConfigRepository (Cloudflare Worker + D1).
 */
class UnityAdsManager(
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
    private var initializedGameId: String? = null

    @Volatile
    private var isSdkInitialized: Boolean = false

    @Volatile
    private var isSdkInitializing: Boolean = false

    @Volatile
    var isTestMode: Boolean = false
        private set

    @Volatile
    private var preloadedInterstitialPlacement: String? = null

    @Volatile
    private var isInterstitialLoading: Boolean = false

    private val _sdkStatus = MutableStateFlow(UnityAdsSdkStatus.NOT_CONFIGURED)
    val sdkStatus: StateFlow<UnityAdsSdkStatus> = _sdkStatus.asStateFlow()

    private val pendingInitCallbacks = mutableListOf<(Boolean, String?) -> Unit>()

    fun registerActivity(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    fun currentActivity(): Activity? = currentActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

    fun unregisterActivity(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    fun updateStatus(status: UnityAdsSdkStatus) {
        _sdkStatus.value = status
    }

    fun initializeSdk(
        gameId: String,
        testMode: Boolean = false,
        onComplete: ((Boolean, String?) -> Unit)? = null,
    ) {
        val cleanGameId = gameId.trim()
        if (!AdConfigurationValidator.isValidAppId(cleanGameId)) {
            Log.w(TAG, "Unity Ads init skipped: remote Game ID missing or invalid")
            _sdkStatus.value = UnityAdsSdkStatus.NOT_CONFIGURED
            onComplete?.invoke(false, "Unity Game ID is not configured.")
            return
        }

        isTestMode = testMode

        if ((isSdkInitialized || UnityAds.isInitialized) && initializedGameId == cleanGameId) {
            isSdkInitialized = true
            _sdkStatus.value = if (testMode) UnityAdsSdkStatus.TEST_MODE else UnityAdsSdkStatus.READY
            onComplete?.invoke(true, null)
            return
        }

        mainHandler.post {
            if ((isSdkInitialized || UnityAds.isInitialized) && initializedGameId == cleanGameId) {
                isSdkInitialized = true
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
            _sdkStatus.value = UnityAdsSdkStatus.INITIALIZING
            Log.i(TAG, "Initializing Standalone Unity Ads SDK v${UnityAds.version} (gameIdLen=${cleanGameId.length}, testMode=$testMode)")
            UnityAds.debugMode = testMode

            UnityAds.initialize(appContext, cleanGameId, testMode, object : IUnityAdsInitializationListener {
                override fun onInitializationComplete() {
                    mainHandler.post {
                        isSdkInitializing = false
                        isSdkInitialized = true
                        initializedGameId = cleanGameId
                        _sdkStatus.value = if (isTestMode) UnityAdsSdkStatus.TEST_MODE else UnityAdsSdkStatus.READY
                        Log.i(TAG, "Unity Ads SDK initialized successfully (version=${UnityAds.version})")
                        val callbacks = pendingInitCallbacks.toList()
                        pendingInitCallbacks.clear()
                        callbacks.forEach { it(true, null) }
                    }
                }

                override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError, message: String) {
                    mainHandler.post {
                        isSdkInitializing = false
                        isSdkInitialized = false
                        _sdkStatus.value = UnityAdsSdkStatus.FAILED
                        Log.e(TAG, "Unity Ads init failed [$error]: $message")
                        val callbacks = pendingInitCallbacks.toList()
                        pendingInitCallbacks.clear()
                        callbacks.forEach { it(false, "$message ($error)") }
                    }
                }
            })
        }
    }

    fun loadAndShowRewarded(
        gameId: String,
        placementId: String,
        unityPlacementId: String,
        userId: String?,
        adSessionId: String,
        testMode: Boolean = false,
        timeoutMs: Long = 15_000L,
        onShowing: () -> Unit,
        onRewardEarned: (Int) -> Unit,
        onDismissWithoutReward: () -> Unit,
        onFailed: (String) -> Unit,
    ) {
        val cleanPlacement = unityPlacementId.trim()
        if (!AdConfigurationValidator.isValidAdUnitId(cleanPlacement)) {
            _sdkStatus.value = UnityAdsSdkStatus.NOT_CONFIGURED
            onFailed("Unity Rewarded Placement ID is not configured.")
            return
        }

        val activity = currentActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            _sdkStatus.value = UnityAdsSdkStatus.FAILED
            onFailed("No active screen available to display rewarded ad.")
            return
        }

        initializeSdk(gameId, testMode) { initOk, initErr ->
            if (!initOk) {
                onFailed(initErr ?: "Unity Ads SDK failed to initialize.")
                return@initializeSdk
            }

            mainHandler.post {
                val finished = AtomicBoolean(false)
                var timeoutRunnable: Runnable? = null

                fun cancelTimeout() {
                    timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    timeoutRunnable = null
                }

                // Set PlayerMetaData serverId so official Unity Ads S2S callback receives "uid:adSessionId"
                if (!userId.isNullOrBlank()) {
                    runCatching {
                        val playerMetaData = PlayerMetaData(appContext)
                        playerMetaData.setServerId("$userId:$adSessionId")
                        playerMetaData.commit()
                    }
                }

                timeoutRunnable = Runnable {
                    if (finished.compareAndSet(false, true)) {
                        _sdkStatus.value = UnityAdsSdkStatus.FAILED
                        onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.FAILED, "TIMEOUT", "Unity Rewarded ad load timed out")
                        onFailed("Ad timed out while loading. Please try again.")
                    }
                }
                mainHandler.postDelayed(timeoutRunnable!!, timeoutMs.coerceIn(5_000L, 25_000L))

                _sdkStatus.value = UnityAdsSdkStatus.LOADING
                Log.i(TAG, "Loading Unity Rewarded placement=$cleanPlacement session=$adSessionId")
                onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.REQUEST, null, null)

                UnityAds.load(cleanPlacement, object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(loadedPlacement: String) {
                        cancelTimeout()
                        if (finished.get()) return
                        Log.i(TAG, "Unity Rewarded ad loaded placement=$loadedPlacement")
                        _sdkStatus.value = UnityAdsSdkStatus.LOADED
                        onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.LOADED, null, "UnityAds")

                        val active = currentActivityRef?.get()
                        if (active == null || active.isFinishing || active.isDestroyed) {
                            if (finished.compareAndSet(false, true)) {
                                _sdkStatus.value = UnityAdsSdkStatus.FAILED
                                onFailed("Screen closed before ad could be displayed.")
                            }
                            return
                        }
                        if (com.example.core.device.DeviceTypeClassifier.isTv(active)) {
                            if (finished.compareAndSet(false, true)) {
                                onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.FAILED, "TV_UNSUPPORTED", "Mobile rewarded ad skipped on Android TV")
                                onFailed("Rewarded video ads are not available on Android TV.")
                            }
                            return
                        }

                        UnityAds.show(active, cleanPlacement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                            override fun onUnityAdsShowFailure(
                                showPlacement: String,
                                error: UnityAds.UnityAdsShowError,
                                message: String,
                            ) {
                                Log.e(TAG, "Unity Rewarded show failed placement=$showPlacement error=$error msg=$message")
                                if (finished.compareAndSet(false, true)) {
                                    _sdkStatus.value = UnityAdsSdkStatus.FAILED
                                    onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.FAILED, error.name, message)
                                    onFailed("Failed to display ad: $message ($error)")
                                }
                            }

                            override fun onUnityAdsShowStart(showPlacement: String) {
                                Log.i(TAG, "Unity Rewarded ad displayed placement=$showPlacement")
                                _sdkStatus.value = UnityAdsSdkStatus.DISPLAYED
                                onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.IMPRESSION, null, "UnityAds")
                                onShowing()
                            }

                            override fun onUnityAdsShowClick(showPlacement: String) {
                                onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.CLICK, null, "UnityAds")
                            }

                            override fun onUnityAdsShowComplete(
                                showPlacement: String,
                                state: UnityAds.UnityAdsShowCompletionState,
                            ) {
                                Log.i(TAG, "Unity Rewarded ad complete placement=$showPlacement state=$state")
                                if (finished.compareAndSet(false, true)) {
                                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                                        _sdkStatus.value = UnityAdsSdkStatus.COMPLETED
                                        onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.REWARD_EARNED, null, "COMPLETED")
                                        onRewardEarned(1)
                                    } else {
                                        _sdkStatus.value = if (isTestMode) UnityAdsSdkStatus.TEST_MODE else UnityAdsSdkStatus.READY
                                        onDismissWithoutReward()
                                    }
                                }
                            }
                        })
                    }

                    override fun onUnityAdsFailedToLoad(
                        failedPlacement: String,
                        error: UnityAds.UnityAdsLoadError,
                        message: String,
                    ) {
                        cancelTimeout()
                        Log.e(TAG, "Unity Rewarded load failed placement=$failedPlacement error=$error msg=$message")
                        if (finished.compareAndSet(false, true)) {
                            val isNoFill = error == UnityAds.UnityAdsLoadError.NO_FILL ||
                                message.contains("no fill", ignoreCase = true)
                            _sdkStatus.value = if (isNoFill) UnityAdsSdkStatus.NO_FILL else UnityAdsSdkStatus.FAILED
                            onEvent(placementId, AdFormat.REWARDED, cleanPlacement, AdEventType.FAILED, error.name, message)
                            onFailed("No ad available right now: $message ($error)")
                        }
                    }
                })
            }
        }
    }

    fun preloadInterstitial(
        gameId: String,
        placementId: String,
        unityPlacementId: String,
        testMode: Boolean = false,
    ) {
        val cleanPlacement = unityPlacementId.trim()
        if (!AdConfigurationValidator.isValidAdUnitId(cleanPlacement)) return
        if (preloadedInterstitialPlacement == cleanPlacement || isInterstitialLoading) return
        initializeSdk(gameId, testMode) { ok, _ ->
            if (!ok) return@initializeSdk
            mainHandler.post {
                if (preloadedInterstitialPlacement == cleanPlacement || isInterstitialLoading) return@post
                isInterstitialLoading = true
                onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.REQUEST, null, null)
                UnityAds.load(cleanPlacement, UnityAdsLoadOptions(), object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(loadedPlacement: String) {
                        isInterstitialLoading = false
                        preloadedInterstitialPlacement = loadedPlacement
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.LOADED, null, "UnityAds")
                    }

                    override fun onUnityAdsFailedToLoad(p: String, e: UnityAds.UnityAdsLoadError, m: String) {
                        isInterstitialLoading = false
                        if (preloadedInterstitialPlacement == p) preloadedInterstitialPlacement = null
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.FAILED, e.name, m)
                    }
                })
            }
        }
    }

    fun showPreloadedInterstitialIfReady(
        gameId: String,
        placementId: String,
        unityPlacementId: String,
        testMode: Boolean = false,
        onShown: (() -> Unit)? = null,
        onContinue: () -> Unit,
    ) {
        val cleanPlacement = unityPlacementId.trim()
        val activity = currentActivityRef?.get()
        if (activity != null && com.example.core.device.DeviceTypeClassifier.isTv(activity)) {
            onContinue()
            return
        }
        if (preloadedInterstitialPlacement != cleanPlacement ||
            activity == null || activity.isFinishing || activity.isDestroyed
        ) {
            onContinue()
            preloadInterstitial(gameId, placementId, cleanPlacement, testMode)
            return
        }
        preloadedInterstitialPlacement = null
        mainHandler.post {
            var continued = false
            fun finishOnce() {
                if (!continued) {
                    continued = true
                    onContinue()
                }
            }
            UnityAds.show(activity, cleanPlacement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(p: String, e: UnityAds.UnityAdsShowError, m: String) {
                    onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.FAILED, e.name, m)
                    finishOnce()
                    preloadInterstitial(gameId, placementId, cleanPlacement, testMode)
                }

                override fun onUnityAdsShowStart(p: String) {
                    onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.IMPRESSION, null, "UnityAds")
                    onShown?.invoke()
                }

                override fun onUnityAdsShowClick(p: String) {
                    onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.CLICK, null, "UnityAds")
                }

                override fun onUnityAdsShowComplete(p: String, state: UnityAds.UnityAdsShowCompletionState) {
                    finishOnce()
                    preloadInterstitial(gameId, placementId, cleanPlacement, testMode)
                }
            })
        }
    }

    fun loadAndShowInterstitial(
        gameId: String,
        placementId: String,
        unityPlacementId: String,
        testMode: Boolean = false,
        onClosed: (() -> Unit)? = null,
        onFailed: ((String) -> Unit)? = null,
    ) {
        val cleanPlacement = unityPlacementId.trim()
        if (!AdConfigurationValidator.isValidAdUnitId(cleanPlacement)) {
            onFailed?.invoke("Unity Interstitial Placement ID is not configured.")
            return
        }
        val activity = currentActivityRef?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onFailed?.invoke("No active screen.")
            return
        }
        initializeSdk(gameId, testMode) { ok, err ->
            if (!ok) {
                onFailed?.invoke(err ?: "Unity Ads SDK init failed")
                return@initializeSdk
            }
            mainHandler.post {
                onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.REQUEST, null, null)
                UnityAds.load(cleanPlacement, UnityAdsLoadOptions(), object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(loadedPlacement: String) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.LOADED, null, "UnityAds")
                        val active = currentActivityRef?.get() ?: return
                        UnityAds.show(active, cleanPlacement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                            override fun onUnityAdsShowFailure(p: String, e: UnityAds.UnityAdsShowError, m: String) {
                                onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.FAILED, e.name, m)
                                onFailed?.invoke(m)
                            }

                            override fun onUnityAdsShowStart(p: String) {
                                onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.IMPRESSION, null, "UnityAds")
                            }

                            override fun onUnityAdsShowClick(p: String) {
                                onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.CLICK, null, "UnityAds")
                            }

                            override fun onUnityAdsShowComplete(p: String, state: UnityAds.UnityAdsShowCompletionState) {
                                onClosed?.invoke()
                            }
                        })
                    }

                    override fun onUnityAdsFailedToLoad(p: String, e: UnityAds.UnityAdsLoadError, m: String) {
                        onEvent(placementId, AdFormat.INTERSTITIAL, cleanPlacement, AdEventType.FAILED, e.name, m)
                        onFailed?.invoke(m)
                    }
                })
            }
        }
    }

    @Suppress("DEPRECATION")
    fun createBannerAdView(
        activity: Activity,
        gameId: String,
        placementId: String,
        unityPlacementId: String,
        testMode: Boolean = false,
        onLoaded: () -> Unit,
        onFailed: () -> Unit,
    ): BannerView {
        val cleanPlacement = unityPlacementId.trim()
        val bannerView = BannerView(activity, cleanPlacement, UnityBannerSize(320, 50))
        bannerView.listener = object : BannerView.IListener {
            override fun onBannerLoaded(view: BannerView) {
                Log.i(TAG, "Unity Banner loaded placement=$cleanPlacement slot=$placementId")
                onEvent(placementId, AdFormat.BANNER, cleanPlacement, AdEventType.LOADED, null, "UnityAds")
                onEvent(placementId, AdFormat.BANNER, cleanPlacement, AdEventType.IMPRESSION, null, "UnityAds")
                onLoaded()
            }

            override fun onBannerFailedToLoad(view: BannerView, errorInfo: BannerErrorInfo) {
                Log.e(TAG, "Unity Banner load failed placement=$cleanPlacement slot=$placementId code=${errorInfo.errorCode} msg=${errorInfo.errorMessage}")
                onEvent(placementId, AdFormat.BANNER, cleanPlacement, AdEventType.FAILED, errorInfo.errorCode.name, errorInfo.errorMessage)
                onFailed()
            }

            override fun onBannerClick(view: BannerView) {
                onEvent(placementId, AdFormat.BANNER, cleanPlacement, AdEventType.CLICK, null, "UnityAds")
            }

            override fun onBannerLeftApplication(view: BannerView) {}
            override fun onBannerShown(view: BannerView) {}
        }
        Log.i(TAG, "Loading Unity Banner placement=$cleanPlacement slot=$placementId")
        onEvent(placementId, AdFormat.BANNER, cleanPlacement, AdEventType.REQUEST, null, null)
        initializeSdk(gameId, testMode) { ok, _ ->
            if (ok) {
                mainHandler.post { bannerView.load() }
            } else {
                mainHandler.post { onFailed() }
            }
        }
        return bannerView
    }

    companion object {
        private const val TAG = "UnityAdsManager"
    }
}
