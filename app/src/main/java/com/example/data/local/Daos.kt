package com.example.data.local

import com.example.data.identity.EpisodeCanonicalizer
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AnimeDao {
    @Query("SELECT * FROM anime_entries WHERE isTrending = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    fun observeTrending(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE isSeasonal = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    fun observeSeasonal(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE isPopular = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    fun observePopular(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE mediaCategory = 'KDRAMA' ORDER BY score DESC, updatedAt DESC LIMIT 20")
    fun observeKDramas(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE (mediaCategory = 'MOVIE' OR UPPER(format) = 'MOVIE' OR UPPER(format) = 'FILM') ORDER BY isPopular DESC, score DESC, updatedAt DESC LIMIT 20")
    fun observeMovies(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE (mediaCategory = 'SERIES' OR LOWER(format) = 'series') ORDER BY score DESC, updatedAt DESC LIMIT 20")
    fun observeWebSeries(): Flow<List<AnimeEntry>>

    @Query("SELECT * FROM anime_entries WHERE isTrending = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    suspend fun getTrendingOnce(): List<AnimeEntry>

    @Query("SELECT * FROM anime_entries WHERE isSeasonal = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    suspend fun getSeasonalOnce(): List<AnimeEntry>

    @Query("SELECT * FROM anime_entries WHERE isPopular = 1 ORDER BY score DESC, updatedAt DESC LIMIT 20")
    suspend fun getPopularOnce(): List<AnimeEntry>

    @Query("SELECT * FROM anime_entries WHERE (mediaCategory = 'MOVIE' OR UPPER(format) = 'MOVIE' OR UPPER(format) = 'FILM') ORDER BY isPopular DESC, score DESC, updatedAt DESC LIMIT 20")
    suspend fun getMoviesOnce(): List<AnimeEntry>

    @Query("SELECT MAX(updatedAt) FROM anime_entries WHERE isTrending = 1 OR isSeasonal = 1 OR isPopular = 1")
    suspend fun getLatestHomeUpdatedAt(): Long?

    @Query("SELECT * FROM anime_entries WHERE id = :id LIMIT 1")
    fun observeAnimeById(id: String): Flow<AnimeEntry?>

    @Query("SELECT * FROM anime_entries WHERE id = :id LIMIT 1")
    suspend fun getAnimeById(id: String): AnimeEntry?

    @Query("SELECT * FROM anime_entries WHERE backendAnimeId = :backendId LIMIT 1")
    suspend fun getAnimeByBackendId(backendId: String): AnimeEntry?

    @Query("SELECT * FROM anime_entries WHERE aniListId = :aniListId LIMIT 1")
    suspend fun getAnimeByAniListId(aniListId: Int): AnimeEntry?

    @Query("""
        SELECT * FROM anime_entries
        WHERE posterUrl IS NOT NULL AND posterUrl != ''
          AND (LOWER(preferredTitle) = LOWER(:title)
               OR LOWER(titleEnglish) = LOWER(:title)
               OR LOWER(titleRomaji) = LOWER(:title))
        ORDER BY aniListId DESC, score DESC, updatedAt DESC
        LIMIT 10
    """)
    suspend fun findArtworkCandidatesByTitle(title: String): List<AnimeEntry>

    @Query("""
        SELECT DISTINCT a.* FROM anime_entries a
        LEFT JOIN anime_aliases al ON a.id = al.animeId
        WHERE a.preferredTitle LIKE '%' || :query || '%'
           OR a.titleEnglish LIKE '%' || :query || '%'
           OR a.titleRomaji LIKE '%' || :query || '%'
           OR a.titleNative LIKE '%' || :query || '%'
           OR al.alias LIKE '%' || :query || '%'
        ORDER BY a.score DESC, a.updatedAt DESC
        LIMIT 50
    """)
    fun searchLocal(query: String): Flow<List<AnimeEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnime(anime: AnimeEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnimeList(list: List<AnimeEntry>)

    @Query("UPDATE anime_entries SET backendAnimeId = :backendAnimeId, isPlayable = 1, updatedAt = :updatedAt WHERE id = :animeId")
    suspend fun updateBackendMappingForEntry(animeId: String, backendAnimeId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE anime_entries SET backendAnimeId = NULL, updatedAt = :updatedAt WHERE id = :animeId")
    suspend fun clearBackendMappingForEntry(animeId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE anime_entries SET isTrending = 0 WHERE isTrending = 1")
    suspend fun clearTrendingFlags()

    @Query("UPDATE anime_entries SET isSeasonal = 0 WHERE isSeasonal = 1")
    suspend fun clearSeasonalFlags()

    @Query("UPDATE anime_entries SET isPopular = 0 WHERE isPopular = 1")
    suspend fun clearPopularFlags()

    @Query("""
        DELETE FROM anime_entries
        WHERE id NOT IN (SELECT animeId FROM watchlist_entries)
          AND id NOT IN (SELECT animeId FROM playback_history)
          AND isTrending = 0 AND isSeasonal = 0 AND isPopular = 0
    """)
    suspend fun clearUnsavedCache()

    @Query("UPDATE anime_entries SET isTrending = 0, isSeasonal = 0, isPopular = 0, updatedAt = :updatedAt WHERE id = :animeId")
    suspend fun demoteCanonicalAlias(animeId: String, updatedAt: Long = System.currentTimeMillis())

    // Aliases
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAliases(aliases: List<AnimeAlias>)

    @Query("SELECT * FROM anime_aliases WHERE animeId = :animeId")
    suspend fun getAliasesForAnime(animeId: String): List<AnimeAlias>

    // Catalog Mapping
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMapping(mapping: CatalogMapping)

    @Query("SELECT * FROM catalog_mappings WHERE aniListId = :aniListId LIMIT 1")
    suspend fun getMappingForAniList(aniListId: Int): CatalogMapping?

    @Query("DELETE FROM catalog_mappings WHERE aniListId = :aniListId")
    suspend fun deleteMappingForAniList(aniListId: Int)
}

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM season_entries WHERE animeId = :animeId ORDER BY seasonNumber ASC")
    fun observeSeasons(animeId: String): Flow<List<SeasonEntry>>

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId AND seasonNumber = :seasonNumber ORDER BY episodeNumber ASC")
    fun observeEpisodes(animeId: String, seasonNumber: Int): Flow<List<EpisodeEntry>>

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId AND seasonNumber = :seasonNumber AND episodeNumber >= :firstEpisode AND episodeNumber < :episodeLimit ORDER BY episodeNumber ASC, id ASC")
    fun observeEpisodeWindow(
        animeId: String,
        seasonNumber: Int,
        firstEpisode: Int,
        episodeLimit: Int
    ): Flow<List<EpisodeEntry>>

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeAllEpisodes(animeId: String): Flow<List<EpisodeEntry>>

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId ORDER BY seasonNumber ASC, episodeNumber ASC, id ASC LIMIT 1")
    fun observeFirstEpisode(animeId: String): Flow<EpisodeEntry?>

    @Query("SELECT * FROM episode_entries WHERE id = :episodeId LIMIT 1")
    suspend fun getEpisodeById(episodeId: String): EpisodeEntry?

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId ORDER BY seasonNumber ASC, episodeNumber ASC, id ASC")
    suspend fun getEpisodesForAnime(animeId: String): List<EpisodeEntry>

    @Query("SELECT * FROM episode_entries WHERE animeId = :animeId AND seasonNumber = :seasonNumber ORDER BY episodeNumber ASC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun getEpisodesPageOnce(animeId: String, seasonNumber: Int, limit: Int, offset: Int): List<EpisodeEntry>

    @Query("SELECT * FROM season_entries WHERE animeId = :animeId ORDER BY seasonNumber ASC")
    suspend fun getSeasonsForAnime(animeId: String): List<SeasonEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeasons(seasons: List<SeasonEntry>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<EpisodeEntry>)

    @Query("DELETE FROM episode_entries WHERE animeId = :animeId")
    suspend fun deleteEpisodesForAnime(animeId: String)

    @Query("DELETE FROM season_entries WHERE animeId = :animeId")
    suspend fun deleteSeasonsForAnime(animeId: String)

    @Query("DELETE FROM episode_entries WHERE animeId = :animeId AND seasonNumber != :targetSeasonNumber")
    suspend fun deleteOtherSeasonEpisodes(animeId: String, targetSeasonNumber: Int)

    @Query("DELETE FROM season_entries WHERE animeId = :animeId AND seasonNumber != :targetSeasonNumber")
    suspend fun deleteOtherSeasons(animeId: String, targetSeasonNumber: Int)

    @Query("DELETE FROM episode_entries WHERE id IN (:ids)")
    suspend fun deleteEpisodesByIds(ids: List<String>)

    @Transaction
    suspend fun replaceEpisodeSnapshot(
        animeId: String,
        seasons: List<SeasonEntry>,
        episodes: List<EpisodeEntry>
    ) {
        val txStarted = com.example.data.streaming.MonotonicMetrics.nowMs()
        deleteEpisodesForAnime(animeId)
        deleteSeasonsForAnime(animeId)
        val canonicalSeasons = seasons.distinctBy { it.animeId to it.seasonNumber }
        val canonicalEpisodes = EpisodeCanonicalizer.canonicalize(emptyList(), episodes)
        if (canonicalSeasons.isNotEmpty()) upsertSeasons(canonicalSeasons)
        if (canonicalEpisodes.isNotEmpty()) upsertEpisodes(canonicalEpisodes)
        com.example.data.streaming.MonotonicMetrics.recordDuration("room_transaction_ms", txStarted, "op=replaceEpisodeSnapshot")
    }

    /** Merge a partial response and persist only new/changed season and episode rows in one Room transaction. */
    @Transaction
    suspend fun mergeEpisodeSnapshot(
        animeId: String,
        incomingSeasons: List<SeasonEntry>,
        incomingEpisodes: List<EpisodeEntry>
    ) {
        val txStarted = com.example.data.streaming.MonotonicMetrics.nowMs()
        val existingSeasons = getSeasonsForAnime(animeId)
        val existingSeasonsById = existingSeasons.associateBy { it.id }
        val mergedSeasons = (existingSeasons + incomingSeasons)
            .associateBy { it.id }
            .values
            .map { season ->
                val prev = existingSeasonsById[season.id]
                season.copy(
                    backendSeasonId = season.backendSeasonId ?: prev?.backendSeasonId,
                    title = season.title?.takeIf { it.isNotBlank() } ?: prev?.title
                )
            }
            .sortedBy { it.seasonNumber }

        val existingEpisodes = getEpisodesForAnime(animeId)
        val existingEpisodesById = existingEpisodes.associateBy { it.id }
        val mergedEpisodes = EpisodeCanonicalizer.canonicalize(
            existing = existingEpisodes,
            incoming = incomingEpisodes
        )
        val mergedIds = mergedEpisodes.mapTo(HashSet(mergedEpisodes.size)) { it.id }
        val obsoleteIds = existingEpisodes.mapNotNull { ep -> ep.id.takeIf { it !in mergedIds } }
        val metrics = com.example.data.metrics.DatabaseMetricsTracker.getInstance()
        if (obsoleteIds.isNotEmpty()) {
            obsoleteIds.chunked(500).forEach { chunk -> deleteEpisodesByIds(chunk) }
            metrics.recordRoomWrite(obsoleteIds.size.toLong())
        }

        val changedSeasons = mergedSeasons.filter { existingSeasonsById[it.id] != it }
        val changedEpisodes = mergedEpisodes.filter { existingEpisodesById[it.id] != it }

        if (changedSeasons.isNotEmpty()) {
            upsertSeasons(changedSeasons)
            metrics.recordRoomWrite(changedSeasons.size.toLong())
        }
        if (changedEpisodes.isNotEmpty()) {
            upsertEpisodes(changedEpisodes)
            metrics.recordRoomWrite(changedEpisodes.size.toLong())
        }
        if (changedSeasons.isEmpty() && changedEpisodes.isEmpty() && obsoleteIds.isEmpty() &&
            (incomingSeasons.isNotEmpty() || incomingEpisodes.isNotEmpty())
        ) {
            metrics.recordRoomWriteSkipped()
        }
        com.example.data.streaming.MonotonicMetrics.recordDuration("room_transaction_ms", txStarted, "op=mergeEpisodeSnapshot")
    }

    @Transaction
    suspend fun rekeyAnime(fromAnimeId: String, toAnimeId: String) {
        if (fromAnimeId == toAnimeId) return
        val txStarted = com.example.data.streaming.MonotonicMetrics.nowMs()
        val incomingSeasons = getSeasonsForAnime(fromAnimeId)
            .map { it.copy(animeId = toAnimeId, id = "${toAnimeId}_s${it.seasonNumber}") }
        val incomingEpisodes = getEpisodesForAnime(fromAnimeId).map { it.copy(animeId = toAnimeId) }
        deleteEpisodesForAnime(fromAnimeId)
        deleteSeasonsForAnime(fromAnimeId)
        mergeEpisodeSnapshot(toAnimeId, incomingSeasons, incomingEpisodes)
        com.example.data.streaming.MonotonicMetrics.recordDuration("room_transaction_ms", txStarted, "op=rekeyAnime")
    }
}

@Dao
interface SearchDao {
    @Query("""
        SELECT a.* FROM anime_entries a
        INNER JOIN search_result_refs r ON a.id = r.animeId
        WHERE r.normalizedQuery = :query
        ORDER BY r.rankIndex ASC
    """)
    fun observeSearchResults(query: String): Flow<List<AnimeEntry>>

    @Query("""
        SELECT a.* FROM anime_entries a
        INNER JOIN search_result_refs r ON a.id = r.animeId
        WHERE r.normalizedQuery = :query
        ORDER BY r.rankIndex ASC
    """)
    suspend fun getSearchResultsOnce(query: String): List<AnimeEntry>

    @Query("SELECT * FROM search_queries WHERE query = :query LIMIT 1")
    suspend fun getSearchQuery(query: String): SearchQuery?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(query: SearchQuery)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchResultRefs(refs: List<SearchResultRef>)

    @Query("DELETE FROM search_result_refs WHERE normalizedQuery = :query")
    suspend fun clearSearchResultsForQuery(query: String)

    @Query("DELETE FROM search_queries")
    suspend fun clearAllSearchQueries()

    @Query("DELETE FROM search_result_refs")
    suspend fun clearAllSearchResultRefs()
}

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM watchlist_entries ORDER BY updatedAt DESC")
    fun observeAllWatchlist(): Flow<List<WatchlistEntry>>

    @Query("SELECT * FROM watchlist_entries WHERE status = :status ORDER BY updatedAt DESC")
    fun observeWatchlistByStatus(status: String): Flow<List<WatchlistEntry>>

    @Query("SELECT * FROM watchlist_entries WHERE isFavorite = 1 ORDER BY updatedAt DESC")
    fun observeFavorites(): Flow<List<WatchlistEntry>>

    @Query("SELECT * FROM watchlist_entries WHERE animeId = :animeId LIMIT 1")
    fun observeWatchlistEntry(animeId: String): Flow<WatchlistEntry?>

    @Query("SELECT * FROM watchlist_entries ORDER BY updatedAt DESC")
    suspend fun getAllWatchlistOnce(): List<WatchlistEntry>

    @Query("SELECT * FROM watchlist_entries WHERE animeId = :animeId LIMIT 1")
    suspend fun getWatchlistEntry(animeId: String): WatchlistEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistEntry(entry: WatchlistEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistEntries(entries: List<WatchlistEntry>)

    @Query("SELECT * FROM watchlist_entries WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeAllWatchlistForOwner(ownerId: String): Flow<List<WatchlistEntry>>

    @Query("SELECT * FROM watchlist_entries WHERE ownerId = :ownerId AND status = :status ORDER BY updatedAt DESC")
    fun observeWatchlistByStatusForOwner(ownerId: String, status: String): Flow<List<WatchlistEntry>>

    @Query("SELECT * FROM watchlist_entries WHERE ownerId = :ownerId AND isFavorite = 1 ORDER BY updatedAt DESC")
    fun observeFavoritesForOwner(ownerId: String): Flow<List<WatchlistEntry>>

    @Query("UPDATE watchlist_entries SET ownerId = :toOwnerId WHERE ownerId = :fromOwnerId AND animeId NOT IN (SELECT animeId FROM watchlist_entries WHERE ownerId = :toOwnerId)")
    suspend fun migrateWatchlistOwner(fromOwnerId: String, toOwnerId: String)

    @Query("DELETE FROM watchlist_entries WHERE animeId = :animeId")
    suspend fun deleteWatchlistEntry(animeId: String)
}

@Dao
data class AnimeEpisodeCount(
    val animeId: String,
    val episodeCount: Int
)

@Dao
interface PlaybackHistoryDao {
    @Query("""
        SELECT h.id, h.animeId, h.episodeId, h.seasonNumber, h.episodeNumber, h.episodeTitle,
               h.positionMs, h.durationMs, h.completed, h.lastPlayedAt, h.ownerId,
               COALESCE(h.animeTitle, a.preferredTitle) AS animeTitle,
               COALESCE(h.posterUrl, a.posterUrl) AS posterUrl,
               COALESCE(h.mediaType, a.format) AS mediaType
        FROM playback_history h
        LEFT JOIN anime_entries a ON h.animeId = a.id
        WHERE h.lastPlayedAt = (
            SELECT MAX(h2.lastPlayedAt) FROM playback_history h2 WHERE h2.animeId = h.animeId
        )
        GROUP BY h.animeId
        ORDER BY h.lastPlayedAt DESC LIMIT 100
    """)
    fun observeHistory(): Flow<List<PlaybackHistory>>

    @Query("SELECT animeId, COUNT(DISTINCT episodeId) AS episodeCount FROM playback_history GROUP BY animeId")
    fun observeWatchedEpisodeCounts(): Flow<List<AnimeEpisodeCount>>

    @Query("""
        SELECT h.id, h.animeId, h.episodeId, h.seasonNumber, h.episodeNumber, h.episodeTitle,
               h.positionMs, h.durationMs, h.completed, h.lastPlayedAt, h.ownerId,
               COALESCE(h.animeTitle, a.preferredTitle) AS animeTitle,
               COALESCE(h.posterUrl, a.posterUrl) AS posterUrl,
               COALESCE(h.mediaType, a.format) AS mediaType
        FROM playback_history h
        LEFT JOIN anime_entries a ON h.animeId = a.id
        WHERE h.completed = 0 AND h.positionMs > 5000
        ORDER BY h.lastPlayedAt DESC
        LIMIT 20
    """)
    fun observeContinueWatching(): Flow<List<PlaybackHistory>>

    @Query("SELECT * FROM playback_history WHERE animeId = :animeId AND episodeId = :episodeId LIMIT 1")
    suspend fun getHistoryForEpisode(animeId: String, episodeId: String): PlaybackHistory?

    @Query("SELECT * FROM playback_history WHERE animeId = :animeId LIMIT 1")
    suspend fun getHistoryForAnime(animeId: String): PlaybackHistory?

    @Query("SELECT * FROM playback_history WHERE animeId = :animeId ORDER BY lastPlayedAt DESC")
    suspend fun getAllHistoryForAnime(animeId: String): List<PlaybackHistory>

    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAt DESC")
    suspend fun getAllHistoryOnce(): List<PlaybackHistory>

    @Query("SELECT * FROM playback_history WHERE animeId = :animeId ORDER BY lastPlayedAt DESC LIMIT 1")
    fun observeLastPlayedForAnime(animeId: String): Flow<PlaybackHistory?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(history: PlaybackHistory)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistories(histories: List<PlaybackHistory>)

    @Query("DELETE FROM playback_history WHERE id = :id")
    suspend fun deleteHistory(id: String)

    @Query("DELETE FROM playback_history")
    suspend fun clearAllHistory()

    @Query("""
        SELECT h.id, h.animeId, h.episodeId, h.seasonNumber, h.episodeNumber, h.episodeTitle,
               h.positionMs, h.durationMs, h.completed, h.lastPlayedAt, h.ownerId,
               COALESCE(h.animeTitle, a.preferredTitle) AS animeTitle,
               COALESCE(h.posterUrl, a.posterUrl) AS posterUrl,
               COALESCE(h.mediaType, a.format) AS mediaType
        FROM playback_history h
        LEFT JOIN anime_entries a ON h.animeId = a.id
        WHERE h.ownerId = :ownerId AND h.lastPlayedAt = (
            SELECT MAX(h2.lastPlayedAt) FROM playback_history h2 WHERE h2.animeId = h.animeId AND h2.ownerId = :ownerId
        )
        GROUP BY h.animeId
        ORDER BY h.lastPlayedAt DESC LIMIT 100
    """)
    fun observeHistoryForOwner(ownerId: String): Flow<List<PlaybackHistory>>

    @Query("""
        SELECT h.id, h.animeId, h.episodeId, h.seasonNumber, h.episodeNumber, h.episodeTitle,
               h.positionMs, h.durationMs, h.completed, h.lastPlayedAt, h.ownerId,
               COALESCE(h.animeTitle, a.preferredTitle) AS animeTitle,
               COALESCE(h.posterUrl, a.posterUrl) AS posterUrl,
               COALESCE(h.mediaType, a.format) AS mediaType
        FROM playback_history h
        LEFT JOIN anime_entries a ON h.animeId = a.id
        WHERE h.ownerId = :ownerId AND h.completed = 0 AND h.positionMs > 5000
        GROUP BY h.animeId
        ORDER BY h.lastPlayedAt DESC
        LIMIT 20
    """)
    fun observeContinueWatchingForOwner(ownerId: String): Flow<List<PlaybackHistory>>

    @Query("DELETE FROM playback_history WHERE ownerId = :ownerId")
    suspend fun clearAllHistoryForOwner(ownerId: String)

    @Query("DELETE FROM playback_history WHERE ownerId = :ownerId AND animeId = :animeId")
    suspend fun deleteHistoryForAnimeAndOwner(ownerId: String, animeId: String)

    @Query("UPDATE playback_history SET ownerId = :toOwnerId WHERE ownerId = :fromOwnerId AND animeId NOT IN (SELECT animeId FROM playback_history WHERE ownerId = :toOwnerId)")
    suspend fun migrateHistoryOwner(fromOwnerId: String, toOwnerId: String)

    @Query("DELETE FROM playback_history WHERE animeId = :animeId")
    suspend fun deleteHistoryForAnime(animeId: String)
}

@Dao
interface UserPreferenceDao {
    @Query("SELECT prefValue FROM user_preferences WHERE prefKey = :key LIMIT 1")
    fun observePref(key: String): Flow<String?>

    @Query("SELECT prefValue FROM user_preferences WHERE prefKey = :key LIMIT 1")
    suspend fun getPref(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setPref(pref: UserPreference)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download_entries ORDER BY createdAt DESC")
    fun observeAllDownloads(): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE downloadStatus = 'COMPLETED' ORDER BY createdAt DESC")
    fun observeCompletedDownloads(): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE downloadStatus != 'COMPLETED' ORDER BY createdAt DESC")
    fun observeActiveDownloads(): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE animeId = :animeId")
    fun observeDownloadsForAnime(animeId: String): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE id = :id LIMIT 1")
    suspend fun getDownload(id: String): DownloadEntry?

    @Query("SELECT * FROM download_entries WHERE id = :id LIMIT 1")
    fun observeDownload(id: String): Flow<DownloadEntry?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entry: DownloadEntry)

    @Query("UPDATE download_entries SET downloadStatus = :status, downloadedBytes = :downloaded, totalBytes = :total WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, downloaded: Long, total: Long)

    @Query("UPDATE download_entries SET downloadStatus = :status, downloadedBytes = :downloaded, totalBytes = CASE WHEN :total > 0 THEN :total ELSE totalBytes END WHERE id = :id AND downloadStatus != 'COMPLETED'")
    suspend fun updateProgressIfNotCompleted(id: String, status: String, downloaded: Long, total: Long): Int

    @Query("UPDATE download_entries SET downloadStatus = :status WHERE id = :id AND downloadStatus IN (:expectedStatuses)")
    suspend fun updateStatusIfIn(id: String, status: String, expectedStatuses: List<String>): Int

    @Query("SELECT * FROM download_entries WHERE downloadStatus IN (:statuses)")
    suspend fun getDownloadsByStatus(statuses: List<String>): List<DownloadEntry>

    @Query("UPDATE download_entries SET animeId = :toAnimeId WHERE animeId = :fromAnimeId")
    suspend fun rekeyAnime(fromAnimeId: String, toAnimeId: String)

    @Query("SELECT * FROM download_entries WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    fun observeAllDownloadsForOwner(ownerId: String): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE ownerId = :ownerId AND downloadStatus = 'COMPLETED' ORDER BY createdAt DESC")
    fun observeCompletedDownloadsForOwner(ownerId: String): Flow<List<DownloadEntry>>

    @Query("SELECT * FROM download_entries WHERE ownerId = :ownerId AND downloadStatus != 'COMPLETED' ORDER BY createdAt DESC")
    fun observeActiveDownloadsForOwner(ownerId: String): Flow<List<DownloadEntry>>

    @Query("DELETE FROM download_entries WHERE id = :id")
    suspend fun deleteDownload(id: String)
}

@Dao
interface LocalProfileDao {
    @Query("SELECT * FROM local_profiles WHERE id = 'default_user' LIMIT 1")
    fun observeProfile(): Flow<LocalProfile?>

    @Query("SELECT * FROM local_profiles WHERE id = 'default_user' LIMIT 1")
    suspend fun getProfile(): LocalProfile?

    @Query("SELECT * FROM local_profiles WHERE ownerId = :ownerId LIMIT 1")
    fun observeProfileForOwner(ownerId: String): Flow<LocalProfile?>

    @Query("SELECT * FROM local_profiles WHERE ownerId = :ownerId LIMIT 1")
    suspend fun getProfileForOwner(ownerId: String): LocalProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfile)
}
