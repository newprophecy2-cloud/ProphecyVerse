package com.example.data.remote.moviebox

import com.example.data.remote.ProphecyVerseApiService
import com.example.data.remote.V3AnimeDetailsResponse
import com.example.data.remote.V3CatalogHomeResponse
import com.example.data.remote.V3EpisodeDto
import com.example.data.remote.V3EpisodesResponse
import com.example.data.remote.V3HomeCatalogItemDto
import com.example.data.remote.V3HomeSectionsDto
import com.example.data.remote.V3ProviderCoverageDetailDto
import com.example.data.remote.V3ProviderMetadataDto
import com.example.data.remote.V3ProviderSourceGroupDto
import com.example.data.remote.V3ResolveRequest
import com.example.data.remote.V3ResolveResponse
import com.example.data.remote.V3SearchResponse
import com.example.data.remote.V3SearchResultItem
import com.example.data.remote.V3SeasonDto
import com.example.data.remote.V3SeasonsResponse
import com.example.data.remote.V3SourceItemDto
import com.example.data.remote.V3SourcesResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Implements [ProphecyVerseApiService] directly against MovieBox BFF hosts via [MovieBoxClient],
 * replacing the legacy `prophecy-verse-v3-backend.onrender.com` `/api/v1/...` HTTP endpoints
 * while preserving full repository compatibility.
 */
class MovieBoxProphecyApiService(
    private val client: MovieBoxClient
) : ProphecyVerseApiService {

    private data class CachedResolvedStream(
        val episodeId: String,
        val sourceId: String,
        val resourceId: String?,
        val streamUrl: String,
        val quality: String?,
        val codec: String?,
        val language: String?,
        val sizeBytes: Long?,
        val contentType: String?,
        val headers: Map<String, String>
    )

    private val detailsCache = ConcurrentHashMap<String, MovieBoxDetails>()
    private val resolvedStreamsCache = ConcurrentHashMap<String, CachedResolvedStream>()
    private val episodeSourceIdsIndex = ConcurrentHashMap<String, List<String>>()

    suspend fun fetchHomeTabs(hasInternet: () -> Boolean = { true }): MovieBoxHomeTabsResult = coroutineScope {
        val tabIds = listOf("0", "1", "2")
        val calls = tabIds.map { tab ->
            tab to async {
                try {
                    val payload = client.getHomepage(tabId = tab, page = 1)
                    val items = MovieBoxAdapter.parseHomepageItems(payload)
                    MovieBoxTabOutcome(
                        tabId = tab,
                        label = MovieBoxHomeErrorMapper.tabLabel(tab),
                        items = items,
                        isEmptySuccess = items.isEmpty(),
                        error = null
                    )
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    val mapped = MovieBoxHomeErrorMapper.mapException(t, hasInternet())
                    safeLogW("fetchHomeTabs tab=$tab failed code=${mapped.debugCode}")
                    MovieBoxTabOutcome(
                        tabId = tab,
                        label = MovieBoxHomeErrorMapper.tabLabel(tab),
                        items = emptyList(),
                        isEmptySuccess = false,
                        error = mapped
                    )
                }
            }
        }
        val outcomes = linkedMapOf<String, MovieBoxTabOutcome>()
        val animeDeferred = async {
            try {
                val searchPayload = client.search(keyword = "Anime", page = 1, perPage = 24, subjectType = 0)
                val dataMap = searchPayload["data"] as? Map<*, *>
                val rawItems = (dataMap?.get("items") as? List<*>)?.filterIsInstance<Map<String, Any?>>().orEmpty()
                rawItems.mapNotNull { MovieBoxAdapter.parseSubjectToCatalogItem(it, groupTitle = "Anime") }
                    .filter { item ->
                        val gLower = item.genres.joinToString(",").lowercase(Locale.ROOT)
                        val cLower = (item.countryName ?: "").lowercase(Locale.ROOT)
                        item.mediaType.equals("anime", ignoreCase = true) ||
                            gLower.contains("anime") ||
                            (gLower.contains("animation") && cLower.contains("japan"))
                    }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                emptyList()
            }
        }
        for ((tab, deferred) in calls) {
            outcomes[tab] = deferred.await()
        }
        val extraAnime = animeDeferred.await()
        if (extraAnime.isNotEmpty()) {
            val baseTab1 = outcomes["1"]
            if (baseTab1 != null) {
                val mergedTab1 = (baseTab1.items + extraAnime).distinctBy { it.subjectId }
                outcomes["1"] = baseTab1.copy(items = mergedTab1, isEmptySuccess = mergedTab1.isEmpty())
            }
        }
        MovieBoxHomeTabsResult(outcomes)
    }

    fun buildHomeSections(items: List<MovieBoxCatalogItem>): V3HomeSectionsDto {
        if (items.isEmpty()) {
            return V3HomeSectionsDto(
                trending = emptyList(),
                seasonal = emptyList(),
                popular = emptyList(),
                movies = emptyList()
            )
        }
        val dtos = items.map(::toHomeCatalogDto)
        val movies = dtos.filter { it.mediaType.equals("movie", ignoreCase = true) }.take(20)
        val nonMovies = dtos.filterNot { it.mediaType.equals("movie", ignoreCase = true) }

        val trending = dtos.take(20)
        val seasonal = nonMovies.take(20)
        val popular = buildBalancedPopularList(dtos)
        return V3HomeSectionsDto(
            trending = trending,
            seasonal = seasonal,
            popular = popular,
            movies = movies
        )
    }

    override suspend fun getCatalogHome(): Response<V3CatalogHomeResponse> {
        val tabsResult = fetchHomeTabs()
        if (tabsResult.allFailed) {
            val firstErr = tabsResult.failedTabs.firstNotNullOfOrNull { it.error }
                ?: MovieBoxHomeError("Content temporarily unavailable.", "HTTP_503", 503)
            return errorResponse(firstErr.statusCode ?: 503, "${firstErr.message} [${firstErr.debugCode}]")
        }

        return Response.success(
            V3CatalogHomeResponse(
                status = "success",
                sessionId = MOVIEBOX_SESSION_TAG,
                cached = false,
                sections = buildHomeSections(tabsResult.mergedItems)
            )
        )
    }

    override suspend fun searchAnime(query: String): Response<V3SearchResponse> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return Response.success(
                V3SearchResponse(
                    status = "success",
                    sessionId = MOVIEBOX_SESSION_TAG,
                    query = trimmed,
                    total = 0,
                    partial = false,
                    providerCoverage = mapOf("direct" to "success"),
                    results = emptyList()
                )
            )
        }
        return try {
            val payload = client.search(trimmed, page = 1, perPage = 15)
            val items = MovieBoxAdapter.parseSearchItems(payload)
            val results = items.map { item ->
                V3SearchResultItem(
                    animeId = toAnimeId(item.subjectId),
                    title = item.title,
                    mediaType = item.mediaType,
                    year = item.year,
                    posterUrl = item.posterUrl,
                    description = item.description,
                    genres = item.genres,
                    totalSeasons = item.seasonCount,
                    providerIds = mapOf("direct" to item.subjectId)
                )
            }
            Response.success(
                V3SearchResponse(
                    status = "success",
                    sessionId = MOVIEBOX_SESSION_TAG,
                    query = trimmed,
                    total = results.size,
                    partial = false,
                    providerCoverage = mapOf("direct" to "success"),
                    results = results
                )
            )
        } catch (e: MovieBoxScraperException.ApiStatus) {
            safeLogW("searchAnime($trimmed) failed status=${e.statusCode}")
            errorResponse(e.statusCode, e.message ?: "Search HTTP ${e.statusCode}")
        } catch (e: Exception) {
            safeLogW("searchAnime($trimmed) failed err=${e::class.simpleName}:${e.message}")
            errorResponse(503, e.message ?: "Search unavailable")
        }
    }

    override suspend fun getAnimeDetails(animeId: String): Response<V3AnimeDetailsResponse> {
        val subjectId = extractSubjectId(animeId)
        if (subjectId.isEmpty()) return errorResponse(404, "Invalid title ID")
        return try {
            val payload = client.getDetails(subjectId)
            val details = MovieBoxAdapter.parseDetails(payload)
                ?: return errorResponse(404, "Title not found")
            cacheDetails(details)

            val isMovie = details.mediaType.equals("movie", ignoreCase = true)
            val totalEps = if (isMovie) 1 else details.seasons.sumOf { it.episodeNumbers.size }
            Response.success(
                V3AnimeDetailsResponse(
                    status = "success",
                    animeId = toAnimeId(details.subjectId),
                    title = details.title,
                    mediaType = details.mediaType,
                    year = details.year,
                    description = details.description,
                    posterUrl = details.posterUrl,
                    genres = details.genres,
                    totalSeasons = if (isMovie) 0 else details.seasons.size,
                    totalEpisodes = totalEps,
                    verifiedEpisodes = totalEps,
                    unverifiedEpisodes = 0,
                    seasonStructureStatus = "verified",
                    primaryEpisodeId = if (isMovie) toEpisodeId(details.subjectId, 0, 0) else null,
                    providerCoverage = mapOf("direct" to "success")
                )
            )
        } catch (e: MovieBoxScraperException.ApiStatus) {
            errorResponse(e.statusCode, e.message ?: "Details HTTP ${e.statusCode}")
        } catch (e: Exception) {
            errorResponse(503, e.message ?: "Details unavailable")
        }
    }

    override suspend fun getAnimeSeasons(animeId: String): Response<V3SeasonsResponse> {
        val subjectId = extractSubjectId(animeId)
        if (subjectId.isEmpty()) return errorResponse(404, "Invalid title ID")
        return try {
            val details = getOrFetchDetails(subjectId)
                ?: return errorResponse(404, "Title not found")
            val isMovie = details.mediaType.equals("movie", ignoreCase = true)
            val seasons = if (isMovie) {
                emptyList()
            } else {
                details.seasons.map { s ->
                    V3SeasonDto(
                        seasonId = toSeasonId(subjectId, s.seasonNumber),
                        seasonNumber = s.seasonNumber,
                        episodeCount = s.episodeNumbers.size,
                        verifiedEpisodes = s.episodeNumbers.size,
                        unverifiedEpisodes = 0,
                        advertisedEpisodeCount = s.episodeNumbers.size,
                        structureStatus = "verified"
                    )
                }
            }
            val totalEps = if (isMovie) 1 else details.seasons.sumOf { it.episodeNumbers.size }
            Response.success(
                V3SeasonsResponse(
                    status = "success",
                    animeId = toAnimeId(subjectId),
                    totalSeasons = seasons.size,
                    totalEpisodes = totalEps,
                    verifiedEpisodes = totalEps,
                    unverifiedEpisodes = 0,
                    seasonStructureStatus = "verified",
                    seasons = seasons
                )
            )
        } catch (e: MovieBoxScraperException.ApiStatus) {
            errorResponse(e.statusCode, e.message ?: "Seasons HTTP ${e.statusCode}")
        } catch (e: Exception) {
            errorResponse(503, e.message ?: "Seasons unavailable")
        }
    }

    override suspend fun getSeasonEpisodes(seasonId: String): Response<V3EpisodesResponse> {
        val (subjectId, seasonNumber) = parseSeasonId(seasonId)
            ?: return errorResponse(404, "Invalid season ID")
        return try {
            val details = getOrFetchDetails(subjectId)
                ?: return errorResponse(404, "Title not found")
            val seasonObj = details.seasons.firstOrNull { it.seasonNumber == seasonNumber }
            val epDtos = seasonObj?.episodeNumbers.orEmpty().map { epNum ->
                V3EpisodeDto(
                    episodeId = toEpisodeId(subjectId, seasonNumber, epNum),
                    episodeNumber = epNum,
                    title = "Episode $epNum",
                    metadataStatus = "verified",
                    provenance = "direct",
                    verification = "verified"
                )
            }
            Response.success(
                V3EpisodesResponse(
                    status = "success",
                    seasonId = seasonId,
                    totalEpisodes = epDtos.size,
                    verifiedEpisodes = epDtos.size,
                    unverifiedEpisodes = 0,
                    structureStatus = "verified",
                    episodes = epDtos
                )
            )
        } catch (e: MovieBoxScraperException.ApiStatus) {
            errorResponse(e.statusCode, e.message ?: "Episodes HTTP ${e.statusCode}")
        } catch (e: Exception) {
            errorResponse(503, e.message ?: "Episodes unavailable")
        }
    }

    override suspend fun getEpisodeSources(episodeId: String): Response<V3SourcesResponse> {
        val (subjectId, season, episode) = parseEpisodeId(episodeId)
            ?: return errorResponse(404, "Invalid episode ID: $episodeId")

        return try {
            val releases = collectEpisodeReleases(subjectId, season, episode)
            if (releases.isEmpty()) {
                return Response.success(
                    V3SourcesResponse(
                        status = "success",
                        episodeId = episodeId,
                        totalSources = 0,
                        verifiedSources = 0,
                        providerCoverage = mapOf("direct" to "empty"),
                        providerDetails = listOf(
                            V3ProviderCoverageDetailDto(
                                provider = "Direct HD",
                                requestStatus = "empty",
                                sourceCount = 0,
                                validatedSourceCount = 0
                            )
                        ),
                        providers = emptyList()
                    )
                )
            }

            val sourceItems = ArrayList<V3SourceItemDto>(releases.size)
            val cachedIds = ArrayList<String>(releases.size)

            releases.forEachIndexed { idx, rel ->
                val mirror = rel.mirrors.firstOrNull() ?: return@forEachIndexed
                val sourceId = "mb_src_${subjectId}_${season}_${episode}_$idx"
                val contentType = inferContentType(mirror.url)
                val lang = rel.language?.takeIf { it.isNotBlank() }

                val cached = CachedResolvedStream(
                    episodeId = episodeId,
                    sourceId = sourceId,
                    resourceId = rel.resourceId,
                    streamUrl = mirror.url,
                    quality = rel.quality,
                    codec = rel.codec,
                    language = lang,
                    sizeBytes = rel.sizeBytes,
                    contentType = contentType,
                    headers = mirror.headers
                )
                cacheResolvedStream(cached)
                cachedIds.add(sourceId)

                sourceItems.add(
                    V3SourceItemDto(
                        sourceId = sourceId,
                        provider = "Direct HD",
                        streamUrl = mirror.url,
                        quality = rel.quality ?: "Auto",
                        codec = rel.codec ?: "H264",
                        language = lang,
                        declaredLanguage = lang,
                        verificationStatus = "verified",
                        playabilityStatus = "manifest_validated",
                        contentType = contentType,
                        providerMetadata = V3ProviderMetadataDto(
                            providerId = "direct",
                            providerSourceId = rel.resourceId ?: sourceId,
                            sizeBytes = rel.sizeBytes
                        ),
                        headers = mirror.headers,
                        availabilityStatus = "available",
                        available = true
                    )
                )
            }
            episodeSourceIdsIndex[episodeId] = cachedIds

            val langs = sourceItems.mapNotNull { it.language }.distinct()
            Response.success(
                V3SourcesResponse(
                    status = "success",
                    episodeId = episodeId,
                    totalSources = sourceItems.size,
                    verifiedSources = sourceItems.size,
                    excludedSources = 0,
                    availableLanguages = langs,
                    declaredLanguages = langs,
                    languageVerificationStatus = "verified",
                    providerCoverage = mapOf("direct" to "success"),
                    providerDetails = listOf(
                        V3ProviderCoverageDetailDto(
                            provider = "Direct HD",
                            requestStatus = "success",
                            sourceCount = sourceItems.size,
                            validatedSourceCount = sourceItems.size
                        )
                    ),
                    providers = listOf(
                        V3ProviderSourceGroupDto(
                            provider = "Direct HD",
                            sources = sourceItems
                        )
                    )
                )
            )
        } catch (e: MovieBoxScraperException.ApiStatus) {
            errorResponse(e.statusCode, e.message ?: "Sources HTTP ${e.statusCode}")
        } catch (e: Exception) {
            errorResponse(503, e.message ?: "Sources unavailable")
        }
    }

    override suspend fun resolveEpisode(
        episodeId: String,
        request: V3ResolveRequest
    ): Response<V3ResolveResponse> {
        val normSourceId = request.sourceId.trim()
        var cached = resolvedStreamsCache[normSourceId]
        if (cached == null || cached.episodeId != episodeId) {
            val sourcesResp = getEpisodeSources(episodeId)
            if (!sourcesResp.isSuccessful) {
                return errorResponse(
                    sourcesResp.code(),
                    sourcesResp.errorBody()?.string() ?: "Failed to refresh stream"
                )
            }
            cached = resolvedStreamsCache[normSourceId] ?: run {
                val fallbackId = episodeSourceIdsIndex[episodeId]?.firstOrNull()
                fallbackId?.let { resolvedStreamsCache[it] }
            }
        }

        if (cached == null) {
            return errorResponse(404, "Requested stream source is unavailable")
        }

        return Response.success(
            V3ResolveResponse(
                status = "success",
                episodeId = episodeId,
                sourceId = normSourceId.ifBlank { cached.sourceId },
                provider = "Direct HD",
                streamUrl = cached.streamUrl,
                quality = cached.quality,
                codec = cached.codec,
                language = cached.language,
                verificationStatus = "verified",
                playabilityStatus = "manifest_validated",
                contentType = cached.contentType,
                headers = cached.headers
            )
        )
    }

    suspend fun fetchExternalSubtitles(
        animeId: String,
        season: Int,
        episode: Int,
        sourceId: String? = null
    ): List<MovieBoxSubtitle> {
        val subjectId = extractSubjectId(animeId).takeIf { it.isNotEmpty() } ?: return emptyList()
        val normSource = sourceId?.trim()?.takeIf { it.isNotEmpty() }
        val episodeKey = toEpisodeId(subjectId, season, episode)
        val resourceId = normSource?.let { resolvedStreamsCache[it]?.resourceId }
            ?: episodeSourceIdsIndex[episodeKey].orEmpty().firstNotNullOfOrNull { resolvedStreamsCache[it]?.resourceId }
            ?: resolvedStreamsCache.values.firstOrNull {
                (it.episodeId == episodeKey || it.episodeId.startsWith("mb:$subjectId:")) && !it.resourceId.isNullOrBlank()
            }?.resourceId
            ?: runCatching {
                val resPayload = client.getEpisodeResources(subjectId, season, episode, resolution = 0)
                MovieBoxAdapter.asList(resPayload["list"])
                    .mapNotNull { MovieBoxAdapter.asMap(it) }
                    .firstNotNullOfOrNull { MovieBoxClient.extractStringId(it["resourceId"]) }
            }.getOrNull()
            ?: runCatching {
                val releases = collectEpisodeReleases(subjectId, season, episode)
                releases.firstNotNullOfOrNull { it.resourceId }
            }.getOrNull()
            ?: return emptyList()
        return runCatching {
            val payload = client.getExtCaptions(subjectId, resourceId)
            MovieBoxAdapter.parseCaptions(payload)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchDubTracks(animeId: String): List<MovieBoxDubTrack> {
        val subjectId = extractSubjectId(animeId).takeIf { it.isNotEmpty() } ?: return emptyList()
        return runCatching { getOrFetchDetails(subjectId)?.dubs.orEmpty() }.getOrDefault(emptyList())
    }

    private suspend fun collectEpisodeReleases(
        subjectId: String,
        season: Int,
        episode: Int
    ): List<MovieBoxRelease> = coroutineScope {
        val baseResolutions = listOf(0, 360, 420, 480, 720, 1080)
        // Fast-path: launch play-info/v2, play-info v1, and resolution=0 resources in parallel.
        // Do NOT block 9+ seconds on slow upstream /detail or 5+ extra resolution queries when playable streams arrive.
        val playInfoDeferred = async { runCatching { client.getPlayInfo(subjectId, season, episode) } }
        val playInfoV1Deferred = async { runCatching { client.getPlayInfoV1(subjectId, season, episode) } }
        val res0Deferred = async { runCatching { client.getEpisodeResources(subjectId, season, episode, resolution = 0) } }
        val detailsDeferred = async {
            kotlinx.coroutines.withTimeoutOrNull(3000L) {
                runCatching { client.getDetails(subjectId) }.getOrNull()
            }
        }

        val playInfoRes = playInfoDeferred.await()
        val playInfoV1Res = playInfoV1Deferred.await()
        val res0Payload = res0Deferred.await().getOrNull()
        val detailsJson = detailsDeferred.await()

        val releases = ArrayList<MovieBoxRelease>()
        val previewFallbackReleases = ArrayList<MovieBoxRelease>()
        val seenUrls = HashSet<String>()

        val expectedDuration = res0Payload?.let {
            MovieBoxAdapter.extractEpisodeDurationSeconds(it, season, episode)
        }
        val invalidPlayInfoUrls = playInfoRes.getOrNull()?.let {
            MovieBoxAdapter.extractInvalidPlayInfoUrls(it, expectedDuration)
        }.orEmpty()

        if (detailsJson != null) {
            for (rel in MovieBoxAdapter.parseDetectorToReleases(detailsJson, season, episode, client.userAgent)) {
                val base = rel.directUrl?.substringBefore('?').orEmpty()
                if (base.isEmpty() || seenUrls.add(base)) {
                    releases.add(rel)
                }
            }
        }

        suspend fun processResourceItems(items: List<Map<String, Any?>>) {
            for (itemMap in items) {
                var rel = MovieBoxAdapter.parseResourceItemToRelease(itemMap)
                if ((season != 0 || episode != 0) &&
                    (rel.season != season || rel.episode != episode)
                ) {
                    continue
                }
                if (rel.mirrors.isEmpty()) {
                    val origin = MovieBoxAdapter.str(itemMap["resourceLink"] ?: itemMap["url"])
                        ?.takeIf { MovieBoxAdapter.isDeprecationNoticeUrl(it) }
                    val resId = rel.resourceId
                    if (resId != null && origin != null) {
                        val posPayload = runCatching {
                            client.getResourcePosition(subjectId, resId, origin)
                        }.getOrNull()
                        if (posPayload != null) {
                            val recovered = MovieBoxAdapter.parseResourcePositionToRelease(
                                posPayload,
                                rel,
                                client.userAgent
                            )
                            if (recovered != null) {
                                rel = recovered
                            }
                        }
                    }
                } else {
                    rel = rel.copy(
                        mirrors = rel.mirrors.map { m ->
                            val isBcdn = MovieBoxAdapter.isBcdnNoRefererHost(m.url)
                            if (m.headers.isEmpty()) {
                                m.copy(
                                    directFile = true,
                                    headers = if (isBcdn) {
                                        mapOf("User-Agent" to client.userAgent)
                                    } else {
                                        mapOf(
                                            "Referer" to MovieBoxClient.STREAM_REFERER,
                                            "User-Agent" to client.userAgent
                                        )
                                    }
                                )
                            } else if (isBcdn && m.headers.keys.any { it.equals("Referer", ignoreCase = true) }) {
                                m.copy(headers = m.headers.filterKeys { !it.equals("Referer", ignoreCase = true) })
                            } else m
                        }
                    )
                }
                if (rel.mirrors.isEmpty()) continue
                val base = rel.directUrl?.substringBefore('?').orEmpty()
                val isPreviewMirror = base.contains("/preview/", ignoreCase = true) || (base.isNotEmpty() && base in invalidPlayInfoUrls)
                if (isPreviewMirror) {
                    if (base.isEmpty() || seenUrls.add(base)) {
                        previewFallbackReleases.add(rel)
                    }
                    continue
                }
                if (base.isEmpty() || seenUrls.add(base)) {
                    releases.add(rel)
                }
            }
        }

        val res0Items = res0Payload?.let { payload ->
            MovieBoxAdapter.asList(payload["list"]).mapNotNull { MovieBoxAdapter.asMap(it) }.filter { item ->
                val link = MovieBoxAdapter.str(item["resourceLink"] ?: item["url"])
                !link.isNullOrEmpty() && !MovieBoxAdapter.isDeprecationNoticeUrl(link)
            }
        }.orEmpty()
        processResourceItems(res0Items)

        playInfoRes.getOrNull()?.let { playInfoJson ->
            for (rel in MovieBoxAdapter.parsePlayInfoToReleases(playInfoJson, season, episode, client.userAgent)) {
                val base = rel.directUrl?.substringBefore('?').orEmpty()
                val isPreviewMirror = base.contains("/preview/", ignoreCase = true) || (base.isNotEmpty() && base in invalidPlayInfoUrls)
                if (isPreviewMirror) {
                    if (base.isEmpty() || seenUrls.add(base)) {
                        previewFallbackReleases.add(rel)
                    }
                    continue
                }
                if (base.isEmpty() || seenUrls.add(base)) {
                    releases.add(rel)
                }
            }
        }

        playInfoV1Res.getOrNull()?.let { playInfoV1Json ->
            val invalidV1 = MovieBoxAdapter.extractInvalidPlayInfoUrls(playInfoV1Json, expectedDuration)
            val v1Parsed = MovieBoxAdapter.parsePlayInfoToReleases(playInfoV1Json, season, episode, client.userAgent)
            for (rel in v1Parsed) {
                val base = rel.directUrl?.substringBefore('?').orEmpty()
                if (base.isNotEmpty() && base in invalidV1) continue
                if (base.isEmpty() || seenUrls.add(base)) {
                    releases.add(rel)
                }
            }
        }

        // Slow-path fallback: ONLY query extra resolutions & v1 resource pages if fast-path found zero full streams.
        if (releases.isEmpty()) {
            val otherResolutions = baseResolutions.filter { it != 0 }
            val extraPayloads = otherResolutions.map { res ->
                async { runCatching { client.getEpisodeResources(subjectId, season, episode, resolution = res) } }
            }.mapNotNull { it.await().getOrNull() }
            val usableExtra = extraPayloads.flatMap { payload ->
                MovieBoxAdapter.asList(payload["list"]).mapNotNull { MovieBoxAdapter.asMap(it) }
            }.filter { item ->
                val link = MovieBoxAdapter.str(item["resourceLink"] ?: item["url"])
                !link.isNullOrEmpty() && !MovieBoxAdapter.isDeprecationNoticeUrl(link)
            }
            processResourceItems(usableExtra)

            if (releases.isEmpty()) {
                val startPage = ((episode - 1).coerceAtLeast(0) / 20) + 1
                val pagesToTry = listOf(startPage, 1, 2).distinct()
                val v1Items = listOf(0, 720, 480).map { targetRes ->
                    async {
                        val collected = ArrayList<Map<String, Any?>>()
                        for (p in pagesToTry) {
                            val fallbackPayload = runCatching {
                                client.getResourcesFallback(
                                    subjectId = subjectId,
                                    season = season,
                                    episode = episode,
                                    resolution = targetRes,
                                    page = p
                                )
                            }.getOrNull() ?: continue
                            val pageList = MovieBoxAdapter.asList(fallbackPayload["list"])
                                .mapNotNull { MovieBoxAdapter.asMap(it) }
                            collected.addAll(pageList)
                            val hasExact = pageList.any { item ->
                                val itemSe = MovieBoxAdapter.intVal(item["se"])
                                val itemEp = MovieBoxAdapter.intVal(item["ep"])
                                val link = MovieBoxAdapter.str(item["resourceLink"] ?: item["url"])
                                (season == 0 && episode == 0 || (itemSe == season && itemEp == episode)) &&
                                    !link.isNullOrEmpty() &&
                                    !MovieBoxAdapter.isDeprecationNoticeUrl(link)
                            }
                            if (hasExact || pageList.isEmpty()) break
                        }
                        collected
                    }
                }.flatMap { it.await() }
                processResourceItems(v1Items)
            }
        }

        if (releases.isEmpty() && previewFallbackReleases.isNotEmpty() && (expectedDuration == null || expectedDuration <= 960L)) {
            releases.addAll(previewFallbackReleases)
        }

        releases.sortWith(
            compareBy<MovieBoxRelease> { it.mirrors.all { m -> m.url.contains("/preview/", ignoreCase = true) } }
                .thenByDescending { it.mirrors.any { m -> m.directFile } }
                .thenByDescending { it.resolutionNumber }
                .thenByDescending { it.sizeBytes ?: 0L }
        )
        safeLogW("collect($subjectId, s$season, e$episode): res0=${res0Items.size} rel=${releases.size} first=${releases.firstOrNull()?.directUrl?.take(60)}")
        releases
    }

    private suspend fun getOrFetchDetails(subjectId: String): MovieBoxDetails? {
        detailsCache[subjectId]?.let { return it }
        val payload = client.getDetails(subjectId)
        val parsed = MovieBoxAdapter.parseDetails(payload) ?: return null
        cacheDetails(parsed)
        return parsed
    }

    private fun cacheDetails(details: MovieBoxDetails) {
        if (detailsCache.size >= 256) {
            val iter = detailsCache.keys.iterator()
            var count = 0
            while (iter.hasNext() && count < 64) {
                iter.next()
                iter.remove()
                count++
            }
        }
        detailsCache[details.subjectId] = details
    }

    private fun cacheResolvedStream(stream: CachedResolvedStream) {
        if (resolvedStreamsCache.size >= 512) {
            val iter = resolvedStreamsCache.keys.iterator()
            var count = 0
            while (iter.hasNext() && count < 128) {
                iter.next()
                iter.remove()
                count++
            }
        }
        resolvedStreamsCache[stream.sourceId] = stream
    }

    private fun toHomeCatalogDto(item: MovieBoxCatalogItem): V3HomeCatalogItemDto {
        val isMovie = item.mediaType.equals("movie", ignoreCase = true)
        return V3HomeCatalogItemDto(
            animeId = toAnimeId(item.subjectId),
            title = item.title,
            titleEnglish = item.title,
            mediaType = item.mediaType,
            format = item.format,
            year = item.year,
            score = item.score,
            genres = item.genres,
            description = item.description,
            posterUrl = item.posterUrl,
            posterFallbackUrl = item.posterUrl,
            bannerUrl = item.bannerUrl ?: item.posterUrl,
            totalSeasons = if (isMovie) 0 else item.seasonCount,
            totalEpisodes = if (isMovie) 1 else null,
            verifiedEpisodes = if (isMovie) 1 else null,
            primaryEpisodeId = if (isMovie) toEpisodeId(item.subjectId, 0, 0) else null,
            countsStatus = if (isMovie) "verified" else "unknown",
            availableProviders = listOf("moviebox")
        )
    }

    private fun buildBalancedPopularList(dtos: List<V3HomeCatalogItemDto>): List<V3HomeCatalogItemDto> {
        val movies = dtos.filter { it.mediaType.equals("movie", ignoreCase = true) }.take(8)
        val series = dtos.filter { it.mediaType.equals("series", ignoreCase = true) }.take(8)
        val kdramas = dtos.filter { it.mediaType.equals("kdrama", ignoreCase = true) }.take(6)
        val anime = dtos.filter { it.mediaType.equals("anime", ignoreCase = true) }.take(6)
        val combined = (movies + series + kdramas + anime).distinctBy { it.animeId }
        return if (combined.size >= 15) combined else (combined + dtos).distinctBy { it.animeId }.take(25)
    }

    private fun inferContentType(url: String): String {
        val path = runCatching { URI(url).path?.lowercase(Locale.ROOT) }.getOrNull() ?: url.lowercase(Locale.ROOT)
        return when {
            path.endsWith(".mpd") || path.contains(".mpd?") -> "application/dash+xml"
            path.endsWith(".m3u8") || path.contains(".m3u8?") -> "application/x-mpegURL"
            else -> "video/mp4"
        }
    }

    private fun <T> errorResponse(code: Int, message: String): Response<T> =
        Response.error(code, message.toResponseBody("text/plain".toMediaTypeOrNull()))

    companion object {
        const val MOVIEBOX_SESSION_TAG = "moviebox-direct"

        private fun safeLogW(msg: String) {
            runCatching { android.util.Log.w("MovieBoxApiService", msg) }
        }

        fun toAnimeId(subjectId: String): String {
            val clean = extractSubjectId(subjectId)
            return if (clean.isEmpty()) "" else "mb_$clean"
        }

        fun extractSubjectId(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("NP-", ignoreCase = true)) return ""
            if (s.startsWith("movie_mb_")) s = s.removePrefix("movie_mb_")
            else if (s.startsWith("movie_")) s = s.removePrefix("movie_")
            if (s.startsWith("mb_")) s = s.removePrefix("mb_")
            if (s.startsWith("mb:")) s = s.removePrefix("mb:").substringBefore(':')
            return s.trim()
        }

        fun toSeasonId(subjectId: String, seasonNumber: Int): String =
            "mb:${extractSubjectId(subjectId)}:s$seasonNumber"

        fun toEpisodeId(subjectId: String, seasonNumber: Int, episodeNumber: Int): String =
            "mb:${extractSubjectId(subjectId)}:s${seasonNumber}:e${episodeNumber}"

        fun parseSeasonId(raw: String): Pair<String, Int>? {
            val parts = raw.trim().split(':')
            if (parts.size == 3 && parts[0] == "mb" && parts[2].startsWith("s")) {
                val se = parts[2].removePrefix("s").toIntOrNull() ?: return null
                val sid = parts[1].takeIf { it.isNotBlank() } ?: return null
                return sid to se
            }
            return null
        }

        fun parseEpisodeId(raw: String): Triple<String, Int, Int>? {
            val trimmed = raw.trim()
            val parts = trimmed.split(':')
            if (parts.size == 4 && parts[0] == "mb" && parts[2].startsWith("s") && parts[3].startsWith("e")) {
                val sid = parts[1].takeIf { it.isNotBlank() } ?: return null
                val se = parts[2].removePrefix("s").toIntOrNull() ?: return null
                val ep = parts[3].removePrefix("e").toIntOrNull() ?: return null
                return Triple(sid, se, ep)
            }
            val seriesMatch = Regex("^(?:mb_)?([0-9]+)_s(\\d+)_e(\\d+)$").find(trimmed)
            if (seriesMatch != null) {
                val sid = seriesMatch.groupValues[1]
                val se = seriesMatch.groupValues[2].toIntOrNull() ?: return null
                val ep = seriesMatch.groupValues[3].toIntOrNull() ?: return null
                return Triple(sid, se, ep)
            }
            if (trimmed.startsWith("movie_")) {
                val cleaned = trimmed.removeSuffix("_e1")
                val sid = extractSubjectId(cleaned).takeIf { it.isNotBlank() } ?: return null
                return Triple(sid, 0, 0)
            }
            return null
        }
    }
}
