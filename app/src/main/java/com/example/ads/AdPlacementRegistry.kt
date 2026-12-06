package com.example.ads

object AdPlacementRegistry {
    const val APP_OPENING = "app_opening"
    const val HOME = "home"
    const val DISCOVERY = "discovery"
    const val SEARCH = "search"
    const val ANIME_DETAILS = "anime_details"
    const val MOVIE_DETAILS = "movie_details"
    const val SERIES_DETAILS = "series_details"
    const val EPISODE_LIST = "episode_list"
    const val VIDEO_PLAYER = "video_player"
    const val DOWNLOADS = "downloads"
    const val PROFILE = "profile"
    const val ADS_EARN = "ads_earn"
    const val PREMIUM = "premium"
    const val GALLERY = "gallery"
    const val COMMENTS = "comments"

    const val TEST_BANNER_UNIT = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_NATIVE_UNIT = "ca-app-pub-3940256099942544/2247696110"
    const val TEST_INTERSTITIAL_UNIT = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_UNIT = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_REWARDED_INTERSTITIAL_UNIT = "ca-app-pub-3940256099942544/5354046379"
    const val TEST_APP_OPEN_UNIT = "ca-app-pub-3940256099942544/9257395921"

    fun testUnitFor(format: AdFormat): String = when (format) {
        AdFormat.BANNER -> TEST_BANNER_UNIT
        AdFormat.NATIVE -> TEST_NATIVE_UNIT
        AdFormat.INTERSTITIAL -> TEST_INTERSTITIAL_UNIT
        AdFormat.REWARDED -> TEST_REWARDED_UNIT
        AdFormat.REWARDED_INTERSTITIAL -> TEST_REWARDED_INTERSTITIAL_UNIT
        AdFormat.APP_OPEN -> TEST_APP_OPEN_UNIT
    }

    fun defaultSnapshot(): RemoteAdConfigSnapshot {
        val placements = listOf(
            AdPlacementConfig(APP_OPENING, "App Opening", true, AdFormat.APP_OPEN, listOf(AdFormat.APP_OPEN), TEST_APP_OPEN_UNIT, "APP_LAUNCH", 3, 120),
            AdPlacementConfig(HOME, "Home", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "FEED_INLINE", 20, 0, 2),
            AdPlacementConfig(DISCOVERY, "Discovery", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "FEED_INLINE", 20, 0, 2),
            AdPlacementConfig(SEARCH, "Search", true, AdFormat.BANNER, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_BANNER_UNIT, "INLINE_BOTTOM", 20, 0, 4),
            AdPlacementConfig(ANIME_DETAILS, "Anime Details", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "BELOW_ACTIONS"),
            AdPlacementConfig(MOVIE_DETAILS, "Movie Details", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "BELOW_ACTIONS"),
            AdPlacementConfig(SERIES_DETAILS, "Series Details", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "BELOW_ACTIONS"),
            AdPlacementConfig(EPISODE_LIST, "Episode List", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE), TEST_NATIVE_UNIT, "LIST_INLINE", 15, 0, 6),
            AdPlacementConfig(VIDEO_PLAYER, "Video Player", false, AdFormat.BANNER, listOf(AdFormat.BANNER), TEST_BANNER_UNIT, "BELOW_PLAYER", 10, 60),
            AdPlacementConfig(DOWNLOADS, "Downloads", true, AdFormat.BANNER, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_BANNER_UNIT, "BOTTOM"),
            AdPlacementConfig(PROFILE, "Profile", true, AdFormat.BANNER, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_BANNER_UNIT, "FOOTER"),
            AdPlacementConfig(ADS_EARN, "Ads Earn", true, AdFormat.REWARDED, listOf(AdFormat.REWARDED, AdFormat.REWARDED_INTERSTITIAL), TEST_REWARDED_UNIT, "ACTION_BUTTON", 10, 60),
            AdPlacementConfig(PREMIUM, "Premium", true, AdFormat.BANNER, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_BANNER_UNIT, "BOTTOM"),
            AdPlacementConfig(GALLERY, "Gallery", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE, AdFormat.BANNER), TEST_NATIVE_UNIT, "FEED_INLINE", 10, 0, 4),
            AdPlacementConfig(COMMENTS, "Comments", true, AdFormat.NATIVE, listOf(AdFormat.NATIVE), TEST_NATIVE_UNIT, "COMMENTS_TOP", 15, 0, 5),
        ).associateBy { it.placementId }

        val rules = mapOf(
            AdAccountTier.GUEST to AdUserRule(AdAccountTier.GUEST, adsEnabled = true, dailyAdCap = 50),
            AdAccountTier.NORMAL to AdUserRule(AdAccountTier.NORMAL, adsEnabled = true, dailyAdCap = 40),
            AdAccountTier.PREMIUM to AdUserRule(
                AdAccountTier.PREMIUM,
                adsEnabled = false,
                allowBanner = false,
                allowNative = false,
                allowInterstitial = false,
                allowAppOpen = false,
                allowRewarded = true,
                allowRewardedInterstitial = false,
                frequencyMultiplier = 0.0,
                dailyAdCap = 15,
            ),
            AdAccountTier.NP_VIP to AdUserRule(
                AdAccountTier.NP_VIP,
                adsEnabled = false,
                allowBanner = false,
                allowNative = false,
                allowInterstitial = false,
                allowAppOpen = false,
                allowRewarded = true,
                allowRewardedInterstitial = false,
                frequencyMultiplier = 0.0,
                dailyAdCap = 15,
            ),
        )
        return RemoteAdConfigSnapshot(placements = placements, userRules = rules)
    }
}
