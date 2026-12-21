package com.example.ui.navigation

sealed class Screen(val route: String, val title: String) {
    data object Home : Screen("home", "Discover")
    data object Originals : Screen("originals", "Originals")
    data object MusicSports : Screen("music_sports", "Music & Sports")
    data object Partners : Screen("partners", "Partners")
    data object PartnerProfile : Screen("partner_profile/{partnerId}", "Partner Profile") {
        fun createRoute(partnerId: String): String = "partner_profile/${android.net.Uri.encode(partnerId)}"
    }
    data object Search : Screen("search", "Search")
    data object Library : Screen("library", "Library")
    data object History : Screen("history", "History")
    data object Downloads : Screen("downloads", "Downloads")
    data object MangaDownloads : Screen("manga_downloads", "Manga Downloads")
    data object Profile : Screen("profile", "Profile")
    data object Settings : Screen("settings", "Settings")
    data object PremiumCenter : Screen("premium_center", "Premium Center")
    data object PvWallet : Screen("pv_wallet", "PV Wallet")
    data object RedeemCenter : Screen("redeem_center", "Redeem Center")
    data object RedeemStore : Screen("redeem_store", "Redeem Store")
    data object DeviceManagement : Screen("device_management", "Devices")
    data object NpVipGallery : Screen("np_vip_gallery", "NP-VIP Gallery")
    data object TvChannels : Screen("tv_channels", "Live TV Channels")
    data object TvPlayer : Screen("tv_player/{channelId}", "Live TV Player") {
        fun createRoute(channelId: String): String = "tv_player/${android.net.Uri.encode(channelId)}"
    }
    data object Tasks : Screen("tasks", "Tasks & Rewards")
    data object ContactSupport : Screen("contact_support", "Contact Support")

    data object OriginalDetail : Screen("original_detail/{productionId}", "Original Detail") {
        fun createRoute(productionId: String): String = "original_detail/${android.net.Uri.encode(productionId)}"
    }
    data object StudioProfile : Screen("studio_profile/{studioId}", "Studio") {
        fun createRoute(studioId: String): String = "studio_profile/${android.net.Uri.encode(studioId)}"
    }
    data object ArtistProfile : Screen("artist_profile/{artistId}", "Voice Artist") {
        fun createRoute(artistId: String): String = "artist_profile/${android.net.Uri.encode(artistId)}"
    }
    data object CharacterProfile : Screen("character_profile/{characterId}", "Character") {
        fun createRoute(characterId: String): String = "character_profile/${android.net.Uri.encode(characterId)}"
    }

    data object Detail : Screen("detail/{animeId}?seasonNumber={seasonNumber}", "Detail") {
        fun createRoute(animeId: String, seasonNumber: Int? = null): String =
            "detail/${android.net.Uri.encode(animeId)}" + (seasonNumber?.let { "?seasonNumber=$it" } ?: "")
    }

    data object Player : Screen("player/{animeId}/{episodeId}?preferredSourceId={preferredSourceId}", "Player") {
        fun createRoute(animeId: String, episodeId: String, preferredSourceId: String? = null): String {
            val route = "player/${android.net.Uri.encode(animeId)}/${android.net.Uri.encode(episodeId)}"
            return if (preferredSourceId.isNullOrBlank()) route
            else "$route?preferredSourceId=${android.net.Uri.encode(preferredSourceId)}"
        }
    }
}
