package com.example.ads

import android.app.Activity
import android.util.Log
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

class AdConsentManager {
    @Volatile
    var canRequestAds: Boolean = true
        private set

    fun gatherConsent(activity: Activity, consentRequired: Boolean, onReady: (Boolean) -> Unit = {}) {
        if (!consentRequired) {
            canRequestAds = true
            onReady(true)
            return
        }
        runCatching {
            val params = ConsentRequestParameters.Builder().build()
            val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
            consentInfo.requestConsentInfoUpdate(
                activity,
                params,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        if (formError != null) {
                            Log.d(TAG, "UMP consent form notice: ${formError.message}")
                        }
                        canRequestAds = consentInfo.canRequestAds()
                        onReady(canRequestAds)
                    }
                },
                { requestError ->
                    Log.d(TAG, "UMP update skipped: ${requestError.message}")
                    canRequestAds = consentInfo.canRequestAds()
                    onReady(canRequestAds)
                }
            )
        }.onFailure {
            canRequestAds = true
            onReady(true)
        }
    }

    companion object {
        private const val TAG = "AdConsentManager"
    }
}
