package com.example.ads

/**
 * Conditional direct provider stubs for HalalAdz and Petal Ads.
 * Neither fakes impressions nor activates without verified SDK coordinates and publisher approval.
 */
class HalalAdzConditionalProvider : IndependentAdProvider {
    override val providerId: String = "halaladz"
    override val displayName: String = "HalalAdz Direct"
    override val sdkVersion: String = "PENDING_APPROVAL"
    override val supportedFormats: Set<AdFormat> = setOf(
        AdFormat.BANNER,
        AdFormat.NATIVE,
        AdFormat.INTERSTITIAL,
        AdFormat.REWARDED,
        AdFormat.APP_OPEN,
    )

    override fun isSdkAvailable(): Boolean = false
    override fun isInitialized(): Boolean = false
    override fun initialize() = Unit
    override fun initialize(appIdOrKey: String?, testMode: Boolean, onReady: (Boolean, String?) -> Unit) {
        onReady(false, "HalalAdz SDK requires publisher approval and private Maven coordinates from app.halaladz.com.")
    }
}

class PetalAdsConditionalProvider : IndependentAdProvider {
    override val providerId: String = "petal_ads"
    override val displayName: String = "Petal Ads Direct"
    override val sdkVersion: String = "ADMIN_APPROVAL_REQUIRED"
    override val supportedFormats: Set<AdFormat> = setOf(
        AdFormat.BANNER,
        AdFormat.NATIVE,
        AdFormat.INTERSTITIAL,
        AdFormat.REWARDED,
        AdFormat.APP_OPEN,
    )

    override fun isSdkAvailable(): Boolean = false
    override fun isInitialized(): Boolean = false
    override fun initialize() = Unit
    override fun initialize(appIdOrKey: String?, testMode: Boolean, onReady: (Boolean, String?) -> Unit) {
        onReady(false, "Petal Ads individual publisher monetization is unavailable in Bangladesh; Enterprise verification required.")
    }
}
