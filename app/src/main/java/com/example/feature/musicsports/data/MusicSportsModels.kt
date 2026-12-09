package com.example.feature.musicsports.data

enum class PlaybackCapabilityType {
    FULL_LOCAL,
    FULL_STREAM,
    PREVIEW_ONLY,
    SUBSCRIPTION_REQUIRED,
    REGION_RESTRICTED,
    UNAVAILABLE
}

data class MusicTrack(
    val id: String,
    val providerId: String,
    val providerTrackId: String = "",
    val title: String,
    val artistId: String = "",
    val artistName: String,
    val albumId: String = "",
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val durationSec: Int = 0,
    val playbackType: PlaybackCapabilityType = PlaybackCapabilityType.PREVIEW_ONLY,
    val isPreview: Boolean = true,
    val streamUrl: String = "",
    val explicit: Boolean = false,
)

data class MusicArtist(
    val id: String,
    val name: String,
    val artworkUrl: String = "",
    val fans: Long = 0L,
    val providerId: String = "deezer",
)

data class MusicAlbum(
    val id: String,
    val title: String,
    val artistName: String = "",
    val artworkUrl: String = "",
    val releaseDate: String = "",
    val providerId: String = "deezer",
)

data class MusicPlaylist(
    val id: String,
    val title: String,
    val artworkUrl: String = "",
    val trackCount: Int = 0,
    val providerId: String = "deezer",
)

data class MusicSection(
    val id: String,
    val title: String,
    val tracks: List<MusicTrack>,
)

data class MusicHomeData(
    val trending: List<MusicTrack> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val sections: List<MusicSection> = emptyList(),
)

data class MusicLyrics(
    val plain: String? = null,
    val synced: String? = null,
)

data class MusicProviderInfo(
    val id: String,
    val name: String,
    val capability: String,
    val enabled: Boolean,
)

enum class MatchState { LIVE, UPCOMING, FINISHED }

enum class StreamFormat { HLS, DASH, MP4, OTHER }

enum class StreamAvailability {
    AVAILABLE,
    TEMPORARILY_UNAVAILABLE,
    EXPIRED,
    OFFLINE,
    UNKNOWN
}

data class SportsStream(
    val streamId: String,
    val matchId: String,
    val providerId: String,
    val streamUrl: String? = null,
    val format: StreamFormat = StreamFormat.HLS,
    val quality: String? = null,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val expiresAt: String? = null,
    val availability: StreamAvailability = StreamAvailability.UNKNOWN,
    val authorizationStatus: String = "pending",
)

data class SportsMatch(
    val id: String,
    val sport: String,
    val competition: String,
    val competitionBadge: String = "",
    val homeTeam: String,
    val awayTeam: String,
    val homeTeamId: String = "",
    val awayTeamId: String = "",
    val homeBadge: String = "",
    val awayBadge: String = "",
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val status: String = "",
    val matchState: MatchState = MatchState.UPCOMING,
    val startTimeUtc: String = "",
    val venue: String = "",
    val thumbnailUrl: String = "",
    val hasLiveVideo: Boolean = false,
)

data class MatchGoalEvent(
    val minute: String = "",
    val score: String = "",
    val scorer: String = "",
    val isPenalty: Boolean = false,
    val isOwnGoal: Boolean = false,
)

data class MatchStat(
    val label: String,
    val home: String,
    val away: String,
)

data class MatchLineupPlayer(
    val name: String,
    val position: String = "",
    val jersey: String = "",
    val starter: Boolean = true,
)

data class MatchLineupTeam(
    val team: String,
    val players: List<MatchLineupPlayer> = emptyList(),
)

data class MatchDetailData(
    val match: SportsMatch,
    val goals: List<MatchGoalEvent> = emptyList(),
    val statistics: List<MatchStat> = emptyList(),
    val lineups: List<MatchLineupTeam> = emptyList(),
    val description: String = "",
    val season: String = "",
    val round: String = "",
)

data class SportsHomeData(
    val supportedSports: List<String> = listOf("Football", "Cricket", "Basketball", "Tennis", "Volleyball", "Badminton"),
    val live: List<SportsMatch> = emptyList(),
    val upcoming: List<SportsMatch> = emptyList(),
    val results: List<SportsMatch> = emptyList(),
)

data class SportsVideoInfo(
    val matchId: String,
    val available: Boolean,
    val message: String = "Live video is currently unavailable.",
    val title: String = "",
    val competition: String = "",
    val streamUrl: String? = null,
    val streamType: String? = null,
    val thumbnailUrl: String = "",
    val isLive: Boolean = false,
    val streams: List<SportsStream> = emptyList(),
)

data class SportsTeam(
    val id: String,
    val name: String,
    val sport: String = "",
    val league: String = "",
    val badgeUrl: String = "",
    val country: String = "",
)

data class TeamDetailData(
    val team: SportsTeam,
    val stadium: String = "",
    val description: String = "",
    val recentResults: List<SportsMatch> = emptyList(),
    val upcomingFixtures: List<SportsMatch> = emptyList(),
)

data class SportsReminder(
    val matchId: String,
    val title: String,
    val competition: String = "",
    val kickoffUtc: String,
    val remindBeforeMinutes: Int = 15,
    val enabled: Boolean = true,
)

data class SportsNotificationPrefs(
    val enabled: Boolean = true,
    val remindersEnabled: Boolean = true,
    val goalAlertsEnabled: Boolean = true,
    val scoreUpdatesEnabled: Boolean = true,
    val defaultRemindMinutes: Int = 15,
)

data class MusicSportsAdsConfig(
    val enabled: Boolean = true,
    val maxImpressionsPerHour: Int = 2,
    val minimumIntervalMinutes: Int = 20,
    val musicAdsEnabled: Boolean = true,
    val sportsAdsEnabled: Boolean = true,
    val bannerEnabled: Boolean = true,
    val interstitialEnabled: Boolean = true,
    val bannerPlacementId: String = "BP_Banner_Android",
    val interstitialPlacementId: String = "BP_Interstitial_Android",
)

data class MusicSportsConfig(
    val musicEnabled: Boolean = true,
    val sportsEnabled: Boolean = true,
    val musicMaintenance: Boolean = false,
    val sportsMaintenance: Boolean = false,
    val supportedSports: List<String> = listOf("Football", "Cricket", "Basketball", "Tennis", "Volleyball", "Badminton"),
    val providerPriority: List<String> = listOf("deezer", "itunes", "local"),
    val ads: MusicSportsAdsConfig = MusicSportsAdsConfig(),
)
