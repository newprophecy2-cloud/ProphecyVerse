package com.example.ads

enum class AdFormat {
    BANNER,
    NATIVE,
    INTERSTITIAL,
    REWARDED,
    REWARDED_INTERSTITIAL,
    APP_OPEN;

    companion object {
        fun fromString(raw: String?): AdFormat = when (raw?.trim()?.uppercase()) {
            "BANNER" -> BANNER
            "NATIVE" -> NATIVE
            "INTERSTITIAL" -> INTERSTITIAL
            "REWARDED" -> REWARDED
            "REWARDED_INTERSTITIAL" -> REWARDED_INTERSTITIAL
            "APP_OPEN" -> APP_OPEN
            else -> BANNER
        }
    }
}

enum class AdAccountTier {
    GUEST,
    NORMAL,
    PREMIUM,
    NP_VIP;

    companion object {
        fun fromString(raw: String?): AdAccountTier = when (raw?.trim()?.uppercase()) {
            "GUEST" -> GUEST
            "NORMAL", "FREE", "REAL" -> NORMAL
            "PREMIUM" -> PREMIUM
            "NP_VIP", "NPVIP", "VIP" -> NP_VIP
            else -> GUEST
        }
    }
}

enum class AdEventType {
    REQUEST,
    LOADED,
    IMPRESSION,
    CLICK,
    FAILED,
    REWARD_EARNED
}

data class AdGlobalConfig(
    val provider: String = "UNITY_ADS",
    val appId: String = "",
    val globalEnabled: Boolean = true,
    val emergencyKillSwitch: Boolean = false,
    val environment: String = "PROD",
    val configVersion: Int = 1,
    val consentRequired: Boolean = true,
    val preloadEnabled: Boolean = true,
    val requestTimeoutMs: Long = 10000L,
    val retryMaxAttempts: Int = 2,
    val interstitialMinIntervalSec: Int = 90,
    val appOpenMinIntervalSec: Int = 120,
    val appOpenDailyCap: Int = 4,
)

data class AdPlacementConfig(
    val placementId: String,
    val screenName: String,
    val enabled: Boolean,
    val adFormat: AdFormat,
    val supportedFormats: List<AdFormat>,
    val resolvedAdUnitId: String,
    val position: String = "INLINE",
    val frequencyCap: Int = 20,
    val cooldownSec: Int = 0,
    val minItemsBetweenAds: Int = 0,
    val priority: Int = 50,
    val isScheduleActive: Boolean = true,
)

data class AdUserRule(
    val accountTier: AdAccountTier,
    val adsEnabled: Boolean = true,
    val allowBanner: Boolean = true,
    val allowNative: Boolean = true,
    val allowInterstitial: Boolean = true,
    val allowAppOpen: Boolean = true,
    val allowRewarded: Boolean = true,
    val allowRewardedInterstitial: Boolean = true,
    val allowWatchToEarn: Boolean = true,
    val frequencyMultiplier: Double = 1.0,
    val dailyAdCap: Int = 40,
) {
    fun allowsFormat(format: AdFormat): Boolean = allowsPlacementFormat("", format)

    fun allowsPlacementFormat(placementId: String, format: AdFormat): Boolean {
        if (placementId == AdPlacementRegistry.ADS_EARN) {
            if (!allowWatchToEarn) return false
            return when (format) {
                AdFormat.REWARDED -> allowRewarded
                AdFormat.REWARDED_INTERSTITIAL -> allowRewardedInterstitial
                else -> true
            }
        }
        if (!adsEnabled) return false
        return when (format) {
            AdFormat.BANNER -> allowBanner
            AdFormat.NATIVE -> allowNative
            AdFormat.INTERSTITIAL -> allowInterstitial
            AdFormat.APP_OPEN -> allowAppOpen
            AdFormat.REWARDED -> allowRewarded
            AdFormat.REWARDED_INTERSTITIAL -> allowRewardedInterstitial
        }
    }
}

data class AdServerCooldown(
    val cooldownSeconds: Int = 60,
    val lastAdAtMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    val remainingSeconds: Int = 0,
    val serverNowMs: Long = 0L,
)

data class AdRewardConfig(
    val enabled: Boolean = true,
    val rewardPoints: Int = 50,
    val dailyLimit: Int = 5,
    val cooldownSeconds: Int = 60,
    val perUserLimit: Int = 500,
    val premiumBonusPercent: Int = 25,
)

data class AdCountryRule(
    val countryCode: String = "DEFAULT",
    val countryName: String = "Global Default",
    val enabled: Boolean = true,
    val enabledFormats: Set<AdFormat> = emptySet(),
    val frequencyMultiplier: Double = 1.0,
    val dailyCap: Int = 40,
)

data class AdUnityNetworkConfig(
    val enabled: Boolean = false,
    val gameId: String = "",
    val rewardedPlacement: String = "",
    val interstitialPlacement: String = "",
    val bannerPlacement: String = "",
)

enum class HeroDisplayMode {
    CONTENT_ONLY,
    MIXED,
    ADS_ONLY;

    companion object {
        fun fromString(raw: String?): HeroDisplayMode = when (raw?.trim()?.uppercase()) {
            "MIXED" -> MIXED
            "ADS_ONLY" -> ADS_ONLY
            else -> CONTENT_ONLY
        }
    }
}

data class HeroAdSlide(
    val id: String,
    val title: String = "",
    val subtitle: String = "",
    val badgeText: String = "SPONSORED",
    val imageUrl: String,
    val clickUrl: String = "",
    val enabled: Boolean = true,
    val sortOrder: Int = 0,
)

data class HeroAdConfig(
    val displayMode: HeroDisplayMode = HeroDisplayMode.CONTENT_ONLY,
    val mixInterval: Int = 2,
    val unityBannerEnabled: Boolean = false,
    val unityPlacementId: String = "BP_Banner_Android",
    val slides: List<HeroAdSlide> = emptyList(),
)

data class RemoteAdConfigSnapshot(
    val version: Int = 1,
    val effectiveTier: AdAccountTier = AdAccountTier.GUEST,
    val config: AdGlobalConfig = AdGlobalConfig(),
    val unityAds: AdUnityNetworkConfig = AdUnityNetworkConfig(),
    val rewardConfig: AdRewardConfig = AdRewardConfig(),
    val placements: Map<String, AdPlacementConfig> = emptyMap(),
    val userRules: Map<AdAccountTier, AdUserRule> = emptyMap(),
    val cooldown: AdServerCooldown? = null,
    val serverNowMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    val country: String = "DEFAULT",
    val countryRule: AdCountryRule? = null,
    val heroAds: HeroAdConfig = HeroAdConfig(),
    val fetchedAtMs: Long = 0L,
)

data class ResolvedAdRequest(
    val placementId: String,
    val format: AdFormat,
    val adUnitId: String,
    val position: String,
    val frequencyCap: Int,
    val cooldownSec: Int,
)
