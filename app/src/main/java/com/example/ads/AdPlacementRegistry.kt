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
    const val INTERSTITIAL_PLAYER = "interstitial_player"

    fun testUnitFor(format: AdFormat): String = ""

    fun defaultSnapshot(): RemoteAdConfigSnapshot {
        val placements = listOf(
            AdPlacementConfig(APP_OPENING, "App Opening", false, AdFormat.APP_OPEN, listOf(AdFormat.APP_OPEN), "", "APP_LAUNCH", 3, 120),
            AdPlacementConfig(HOME, "Home", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "FEED_INLINE", 20, 0, 2),
            AdPlacementConfig(DISCOVERY, "Discovery", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "FEED_INLINE", 20, 0, 2),
            AdPlacementConfig(SEARCH, "Search", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "INLINE_BOTTOM", 20, 0, 4),
            AdPlacementConfig(ANIME_DETAILS, "Anime Details", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BELOW_ACTIONS"),
            AdPlacementConfig(MOVIE_DETAILS, "Movie Details", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BELOW_ACTIONS"),
            AdPlacementConfig(SERIES_DETAILS, "Series Details", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BELOW_ACTIONS"),
            AdPlacementConfig(EPISODE_LIST, "Episode List", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "LIST_INLINE", 15, 0, 6),
            AdPlacementConfig(VIDEO_PLAYER, "Video Player", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BELOW_PLAYER", 10, 60),
            AdPlacementConfig(DOWNLOADS, "Downloads", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BOTTOM"),
            AdPlacementConfig(PROFILE, "Profile", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "FOOTER"),
            AdPlacementConfig(ADS_EARN, "Ads Earn", true, AdFormat.REWARDED, listOf(AdFormat.REWARDED, AdFormat.REWARDED_INTERSTITIAL), "", "ACTION_BUTTON", 10, 60),
            AdPlacementConfig(PREMIUM, "Premium", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "BOTTOM"),
            AdPlacementConfig(GALLERY, "Gallery", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "FEED_INLINE", 10, 0, 4),
            AdPlacementConfig(COMMENTS, "Comments", false, AdFormat.BANNER, listOf(AdFormat.BANNER), "", "COMMENTS_TOP", 15, 0, 5),
            AdPlacementConfig(INTERSTITIAL_PLAYER, "Player Transition", false, AdFormat.INTERSTITIAL, listOf(AdFormat.INTERSTITIAL), "", "PRE_PLAYER", 10, 90),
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
