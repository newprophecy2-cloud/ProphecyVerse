package com.example.data.remote

import com.example.data.mapper.V3Mappers
import com.example.data.remote.moviebox.MovieBoxProphecyApiService
import com.example.data.remote.session.PvSessionManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import retrofit2.Response

/**
 * Clean V3 backend gateway wrapping [ProphecyVerseApiService], managing
 * [PvSessionManager] tokens (including per-resource session binding so concurrent
 * searches or Home/Search switching never clobber sessions) and enforcing Global
 * Episode Integrity Rules.
 */
class V3BackendGateway(
    private val api: ProphecyVerseApiService
) {
    private val sessionMutex = Mutex()

    suspend fun ensureSession(hintQuery: String = "bleach"): Boolean {
        if (api is MovieBoxProphecyApiService) return true
        if (PvSessionManager.currentSessionId() != null) return true
        return sessionMutex.withLock {
            if (PvSessionManager.currentSessionId() != null) return@withLock true
            val resp = runCatching { api.searchAnime(hintQuery) }.getOrNull()
            val sid = resp?.takeIf { it.isSuccessful }?.body()?.sessionId
            if (!sid.isNullOrBlank()) {
                PvSessionManager.updateSessionId(sid)
                resp.body()?.results.orEmpty().forEach { item ->
                    PvSessionManager.bindSession(item.animeId, sid)
                }
                true
            } else {
                false
            }
        }
    }

    private suspend fun <T> withSessionRetry(
        hintQuery: String = "bleach",
        block: suspend () -> Response<T>
    ): Response<T> {
        if (api is MovieBoxProphecyApiService) return block()
        ensureSession(hintQuery)
        val first = block()
        if (first.code() == 401) {
            PvSessionManager.clearSession()
            if (ensureSession(hintQuery)) {
                return block()
            }
        }
        return first
    }

    suspend fun getCatalogHome(): Response<V3CatalogHomeResponse> {
        val resp = api.getCatalogHome()
        val body = resp.body()
        if (resp.isSuccessful && body != null) {
            val sid = body.sessionId
            if (!sid.isNullOrBlank()) {
                PvSessionManager.updateSessionId(sid, allowOverwriteIfActive = true)
                val sections = body.sections
                val allItems = buildList {
                    sections?.trending?.let(::addAll)
                    sections?.seasonal?.let(::addAll)
                    sections?.popular?.let(::addAll)
                    sections?.movies?.let(::addAll)
                }
                allItems.forEach { item ->
                    PvSessionManager.bindSession(item.animeId, sid)
                    PvSessionManager.bindSession(item.primaryEpisodeId, sid)
                }
            }
            return resp
        }
        return Response.error(resp.code(), resp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
    }

    suspend fun searchCompat(query: String): Response<ProphecySearchResponse> {
        val resp = api.searchAnime(query)
        val body = resp.body()
        if (resp.isSuccessful && body != null) {
            val sid = body.sessionId
            if (!sid.isNullOrBlank()) {
                // Always bind every returned anime_id to the exact session that minted it.
                body.results.forEach { item ->
                    PvSessionManager.bindSession(item.animeId, sid)
                }
                // Avoid overwriting an existing active session when an alias search returns 0 results.
                PvSessionManager.updateSessionId(
                    sid,
                    allowOverwriteIfActive = body.results.isNotEmpty() || PvSessionManager.currentSessionId() == null
                )
            }
            return Response.success(V3Mappers.toCompatSearchResponse(body), resp.raw())
        }
        return Response.error(resp.code(), resp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
    }

    suspend fun getDetailsCompat(animeId: String): Response<ProphecyAnimeDetailsResponse> {
        val detResp = withSessionRetry { api.getAnimeDetails(animeId) }
        val detBody = detResp.body()
        if (!detResp.isSuccessful || detBody == null) {
            return Response.error(detResp.code(), detResp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
        }
        val boundSession = PvSessionManager.sessionFor(animeId)
        PvSessionManager.bindSession(detBody.animeId, boundSession)
        PvSessionManager.bindSession(detBody.primaryEpisodeId, boundSession)

        // Movies with a resolved primary_episode_id do not need an extra /seasons round-trip.
        val isMovieWithPrimary = detBody.mediaType.equals("movie", ignoreCase = true) &&
            !detBody.primaryEpisodeId.isNullOrBlank() &&
            (detBody.totalSeasons ?: 0) == 0
        if (isMovieWithPrimary) {
            return Response.success(
                V3Mappers.toCompatDetailsResponse(detBody, emptyList()),
                detResp.raw()
            )
        }

        val seasonsResp = runCatching { withSessionRetry { api.getAnimeSeasons(animeId) } }.getOrNull()
        val seasons = seasonsResp?.takeIf { it.isSuccessful }?.body()?.seasons.orEmpty()
        seasons.forEach { PvSessionManager.bindSession(it.seasonId, boundSession) }
        val gate = Semaphore(3)
        val seasonsWithEpisodes = coroutineScope {
            seasons.map { season ->
                async {
                    gate.withPermit {
                        val eps = runCatching { withSessionRetry { api.getSeasonEpisodes(season.seasonId) } }
                            .getOrNull()
                            ?.takeIf { it.isSuccessful }
                            ?.body()
                            ?.episodes
                            .orEmpty()
                        eps.forEach { PvSessionManager.bindSession(it.episodeId, boundSession) }
                        season to eps
                    }
                }
            }.awaitAll()
        }
        return Response.success(
            V3Mappers.toCompatDetailsResponse(detBody, seasonsWithEpisodes),
            detResp.raw()
        )
    }

    suspend fun getEpisodesFlatCompat(animeId: String): Response<List<ProphecyEpisodeDto>> {
        val boundSession = PvSessionManager.sessionFor(animeId)
        val seasonsResp = withSessionRetry { api.getAnimeSeasons(animeId) }
        val seasonsBody = seasonsResp.body()
        if (!seasonsResp.isSuccessful || seasonsBody == null) {
            return Response.error(seasonsResp.code(), seasonsResp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
        }
        if (seasonsBody.seasons.isEmpty()) {
            val det = runCatching { withSessionRetry { api.getAnimeDetails(animeId) } }.getOrNull()
            val primaryEpId = det?.takeIf { it.isSuccessful }?.body()?.primaryEpisodeId?.takeIf { it.isNotBlank() }
            if (primaryEpId != null) {
                PvSessionManager.bindSession(primaryEpId, boundSession)
                return Response.success(
                    listOf(
                        ProphecyEpisodeDto(
                            id = primaryEpId,
                            canonicalId = primaryEpId,
                            season = 1,
                            number = 1,
                            title = "Movie",
                            overview = null
                        )
                    ),
                    seasonsResp.raw()
                )
            }
        }
        seasonsBody.seasons.forEach { PvSessionManager.bindSession(it.seasonId, boundSession) }
        val gate = Semaphore(3)
        val flat = coroutineScope {
            seasonsBody.seasons.map { season ->
                async {
                    gate.withPermit {
                        val eps = runCatching { api.getSeasonEpisodes(season.seasonId) }
                            .getOrNull()
                            ?.takeIf { it.isSuccessful }
                            ?.body()
                            ?.episodes
                            .orEmpty()
                        eps.forEach { PvSessionManager.bindSession(it.episodeId, boundSession) }
                        eps.filter {
                            it.episodeId.isNotBlank() &&
                                it.episodeNumber > 0 &&
                                V3Mappers.parseCanonicalVerification(it.verification) ==
                                com.example.domain.model.CanonicalVerification.Verified
                        }.map { ep ->
                            ProphecyEpisodeDto(
                                id = ep.episodeId,
                                canonicalId = ep.episodeId,
                                season = season.seasonNumber,
                                number = ep.episodeNumber,
                                title = ep.title,
                                overview = null
                            )
                        }
                    }
                }
            }.awaitAll().flatten()
        }
        return Response.success(flat, seasonsResp.raw())
    }

    suspend fun getEpisodeSourcesCompat(episodeId: String): Response<ProphecyEpisodeFullResponse> {
        val resp = withSessionRetry { api.getEpisodeSources(episodeId) }
        val body = resp.body()
        if (!resp.isSuccessful || body == null) {
            return Response.error(resp.code(), resp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
        }
        val compatSources = V3Mappers.toCompatSourceDtos(body)
        return Response.success(
            ProphecyEpisodeFullResponse(
                anime = null,
                selectedEpisode = null,
                sources = compatSources,
                sourcesStatus = if (compatSources.isNotEmpty()) "complete" else "empty",
                sourcesPartial = false,
                sourceError = null,
                providerStatus = body.providerCoverage
            ),
            resp.raw()
        )
    }

    suspend fun resolveEpisodeCompat(
        episodeId: String,
        sourceId: String
    ): Response<DirectPlayResponse> {
        val resp = withSessionRetry { api.resolveEpisode(episodeId, V3ResolveRequest(sourceId = sourceId)) }
        val body = resp.body()
        if (!resp.isSuccessful || body == null) {
            return Response.error(resp.code(), resp.errorBody() ?: okhttp3.ResponseBody.create(null, ""))
        }
        return Response.success(
            DirectPlayResponse(
                success = body.streamUrl.isNotBlank(),
                data = V3Mappers.toCompatDirectPlayData(body)
            ),
            resp.raw()
        )
    }
}
