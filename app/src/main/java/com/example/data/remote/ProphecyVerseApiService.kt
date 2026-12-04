package com.example.data.remote

import retrofit2.Response

/**
 * Prophecy Verse Catalog & Playback Contract backed directly by MovieBox in production
 * (and injectable fakes in unit tests).
 */
interface ProphecyVerseApiService {
    suspend fun getCatalogHome(): Response<V3CatalogHomeResponse>

    suspend fun searchAnime(query: String): Response<V3SearchResponse>

    suspend fun getAnimeDetails(animeId: String): Response<V3AnimeDetailsResponse>

    suspend fun getAnimeSeasons(animeId: String): Response<V3SeasonsResponse>

    suspend fun getSeasonEpisodes(seasonId: String): Response<V3EpisodesResponse>

    suspend fun getEpisodeSources(episodeId: String): Response<V3SourcesResponse>

    suspend fun resolveEpisode(
        episodeId: String,
        request: V3ResolveRequest
    ): Response<V3ResolveResponse>
}
