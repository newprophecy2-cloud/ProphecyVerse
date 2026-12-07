package com.example.data.originals

data class OriginalProduction(
    val productionId: String,
    val slug: String,
    val originalTitle: String,
    val dubTitle: String,
    val contentType: String,
    val posterUrl: String,
    val bannerUrl: String,
    val synopsis: String,
    val genres: List<String>,
    val releaseYear: Int?,
    val country: String,
    val originalLanguage: String,
    val originalStudio: String,
    val director: String,
    val author: String,
    val producer: String,
    val durationMin: Int,
    val ageRating: String,
    val productionStatus: String,
    val dubbingStatus: String,
    val primaryDubLanguage: String,
    val availableLanguages: List<String>,
    val premiereAtMs: Long?,
    val isFeatured: Boolean,
    val isTrending: Boolean,
    val isPopular: Boolean
) {
    val displayTitle: String
        get() = dubTitle.ifBlank { originalTitle }
}

data class OriginalUpcomingEpisode(
    val episodeId: String,
    val productionId: String,
    val productionTitle: String,
    val posterUrl: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val status: String,
    val scheduledAtMs: Long,
    val dubLanguage: String,
    val contentType: String
)

data class OriginalHomeSection(
    val sectionKey: String,
    val title: String,
    val sortOrder: Int,
    val items: List<OriginalProduction>,
    val upcomingEpisodes: List<OriginalUpcomingEpisode> = emptyList()
)

data class OriginalHomePayload(
    val serverNowMs: Long,
    val clientElapsedMs: Long,
    val sections: List<OriginalHomeSection>,
    val upcomingEpisodes: List<OriginalUpcomingEpisode>
)

data class OriginalStudio(
    val studioId: String,
    val name: String,
    val logoUrl: String,
    val coverUrl: String,
    val description: String,
    val founder: String,
    val establishedYear: Int?,
    val country: String,
    val location: String,
    val businessEmail: String,
    val contactInfo: String,
    val website: String,
    val languages: List<String>,
    val specialization: String,
    val isVerified: Boolean,
    val socialLinks: Map<String, String>,
    val totalProductions: Int = 0,
    val totalAnimeProductions: Int = 0,
    val totalMovieProductions: Int = 0,
    val totalVoiceArtists: Int = 0,
    val assocRole: String = "",
    val assocLanguage: String = ""
)

data class OriginalVoiceArtist(
    val artistId: String,
    val fullName: String,
    val stageName: String,
    val photoUrl: String,
    val coverUrl: String,
    val biography: String,
    val country: String,
    val location: String,
    val languages: List<String>,
    val voiceType: String,
    val experience: String,
    val specialization: String,
    val studioIds: List<String>,
    val socialLinks: Map<String, String>,
    val totalCharactersDubbed: Int = 0,
    val totalProductions: Int = 0
) {
    val displayName: String get() = stageName.ifBlank { fullName }
}

data class OriginalArtistCreditHistory(
    val creditId: String,
    val productionId: String,
    val productionTitle: String,
    val posterUrl: String,
    val contentType: String,
    val releaseYear: Int?,
    val characterId: String,
    val characterName: String,
    val characterImage: String,
    val dubLanguage: String,
    val dubVersion: String,
    val studioId: String,
    val studioName: String,
    val creditType: String,
    val episodeRange: String
)

data class OriginalCharacter(
    val characterId: String,
    val productionId: String = "",
    val productionTitle: String = "",
    val name: String,
    val imageUrl: String,
    val aliases: List<String>,
    val description: String,
    val biography: String,
    val role: String,
    val originalVaName: String,
    val originalVaBio: String
)

data class OriginalDubVersion(
    val assetId: String,
    val dubLanguage: String,
    val dubVersion: String,
    val availableQualities: List<String>,
    val durationSec: Double
)

data class OriginalEpisode(
    val episodeId: String,
    val seasonId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val synopsis: String,
    val thumbnailUrl: String,
    val durationSec: Int,
    val status: String,
    val scheduledAtMs: Long?,
    val publishedAtMs: Long?,
    val isPlayable: Boolean,
    val dubVersions: List<OriginalDubVersion>
)

data class OriginalSeason(
    val seasonId: String,
    val seasonNumber: Int,
    val title: String,
    val synopsis: String,
    val posterUrl: String,
    val releaseYear: Int?
)

data class OriginalCredit(
    val creditId: String,
    val productionId: String,
    val seasonId: String,
    val episodeId: String,
    val characterId: String,
    val characterName: String,
    val artistId: String,
    val artistName: String,
    val artistPhoto: String,
    val studioId: String,
    val studioName: String,
    val creditType: String,
    val dubLanguage: String,
    val dubVersion: String,
    val episodeRange: String,
    val notes: String
)

data class OriginalNextEpisodeCountdown(
    val episodeId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val scheduledAtMs: Long,
    val remainingMs: Long,
    val status: String
)

data class OriginalProductionDetail(
    val serverNowMs: Long,
    val clientElapsedMs: Long,
    val production: OriginalProduction,
    val premiereCountdownMs: Long?,
    val nextEpisodeCountdown: OriginalNextEpisodeCountdown?,
    val seasons: List<OriginalSeason>,
    val episodes: List<OriginalEpisode>,
    val studios: List<OriginalStudio>,
    val characters: List<OriginalCharacter>,
    val credits: List<OriginalCredit>
)

data class OriginalQualityOption(
    val quality: String,
    val url: String,
    val allowed: Boolean,
    val lockedReason: String? = null
)

data class OriginalPlaybackInfo(
    val effectiveTier: String,
    val episodeId: String,
    val assetId: String,
    val dubLanguage: String,
    val dubVersion: String,
    val autoStreamUrl: String,
    val qualities: List<OriginalQualityOption>
)

data class OriginalSearchResult(
    val productions: List<OriginalProduction>,
    val studios: List<OriginalStudio>,
    val artists: List<OriginalVoiceArtist>,
    val characters: List<OriginalCharacter>,
    val episodes: List<OriginalUpcomingEpisode>
)
