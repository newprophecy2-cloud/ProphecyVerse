package com.example.ads

enum class ProviderHealth {
    HEALTHY,
    DEGRADED,
    NO_FILL,
    UNAVAILABLE,
    CONFIG_ERROR,
    DISABLED,
    SDK_UNAVAILABLE
}

data class EnabledProviderConfig(
    val platformId: String,
    val name: String,
    val integrationStatus: String,
    val enabled: Boolean,
    val priority: Int,
    val healthStatus: ProviderHealth,
    val supportedFormats: Set<AdFormat>,
)

data class CountryRuleConfig(
    val countryCode: String,
    val countryName: String,
    val enabled: Boolean,
    val providerPriority: List<String>,
    val enabledFormats: Set<AdFormat>,
    val frequencyMultiplier: Double,
    val dailyCap: Int,
    val fallbackEnabled: Boolean,
)

data class RoutingPolicyConfig(
    val providerPriority: List<String> = listOf("admob", "applovin", "unity_ads"),
    val timeoutMs: Long = 8000L,
    val retryLimit: Int = 2,
    val cooldownSec: Int = 60,
    val circuitBreakerThreshold: Int = 4,
    val circuitBreakerCooldownSec: Int = 120,
)

interface AdProviderAdapter {
    val providerId: String
    val displayName: String
    val supportedFormats: Set<AdFormat>
    fun isSdkAvailable(): Boolean
    fun initialize()
}

class AdMobProviderAdapter(
    private val adMobManager: AdMobManager,
) : AdProviderAdapter {
    override val providerId: String = "admob"
    override val displayName: String = "Google AdMob"
    override val supportedFormats: Set<AdFormat> = setOf(
        AdFormat.BANNER,
        AdFormat.NATIVE,
        AdFormat.INTERSTITIAL,
        AdFormat.REWARDED,
        AdFormat.REWARDED_INTERSTITIAL,
        AdFormat.APP_OPEN,
    )

    override fun isSdkAvailable(): Boolean = true
    override fun initialize() = adMobManager.initializeSdk()
}

class MediationAdapterDescriptor(
    override val providerId: String,
    override val displayName: String,
    override val supportedFormats: Set<AdFormat>,
    private val adapterClassName: String,
) : AdProviderAdapter {
    override fun isSdkAvailable(): Boolean = runCatching {
        Class.forName(adapterClassName)
        true
    }.getOrDefault(false)

    override fun initialize() {
        // Initialized automatically by Google Mobile Ads Mediation SDK when MobileAds.initialize() runs.
    }
}
