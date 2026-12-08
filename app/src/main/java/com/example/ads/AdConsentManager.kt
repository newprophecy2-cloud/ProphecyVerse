package com.example.ads

import android.app.Activity

/**
 * Privacy & consent state holder for Standalone Unity Ads SDK initialization.
 */
class AdConsentManager {
    @Volatile
    var canRequestAds: Boolean = true
        private set

    fun gatherConsent(activity: Activity, consentRequired: Boolean, onReady: (Boolean) -> Unit = {}) {
        canRequestAds = true
        onReady(true)
    }
}
