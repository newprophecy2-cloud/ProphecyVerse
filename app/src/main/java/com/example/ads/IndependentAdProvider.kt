package com.example.ads

import android.app.Activity
import android.view.View

enum class NetworkStatus {
    NOT_INTEGRATED,
    SDK_INTEGRATED,
    CONFIGURATION_REQUIRED,
    PENDING_APPROVAL,
    ADMIN_APPROVAL_REQUIRED,
    READY_FOR_TEST,
    TEST_VERIFIED,
    PRODUCTION_READY,
    DISABLED,
    ERROR
}

interface IndependentAdProvider : AdProviderAdapter {
    val sdkVersion: String
    fun isInitialized(): Boolean
    fun initialize(appIdOrKey: String?, testMode: Boolean, onReady: (Boolean, String?) -> Unit = { _, _ -> })

    fun createBannerView(
        activity: Activity,
        placementId: String,
        unitId: String,
        onLoaded: () -> Unit,
        onImpression: () -> Unit,
        onClicked: () -> Unit,
        onFailed: (String) -> Unit,
    ): View? = null

    fun loadAndShowRewarded(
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
        onFailed("$displayName does not support direct rewarded ads in this build.")
    }
}
