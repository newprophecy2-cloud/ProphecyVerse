package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.d1.CloudflareD1DataSource
import com.example.data.local.AnimeEntry
import com.example.data.local.AppDatabase
import com.example.data.remote.AniListGraphQLRequest
import com.example.data.remote.AniListGraphQLResponse
import com.example.data.remote.AniListGraphQLService
import com.example.data.remote.ProphecyVerseApiService
import com.example.data.remote.V3AnimeDetailsResponse
import com.example.data.remote.V3CatalogHomeResponse
import com.example.data.remote.V3EpisodeDto
import com.example.data.remote.V3EpisodesResponse
import com.example.data.remote.V3HomeCatalogItemDto
import com.example.data.remote.V3HomeSectionsDto
import com.example.data.remote.V3ProviderSourceGroupDto
import com.example.data.remote.V3ResolveRequest
import com.example.data.remote.V3ResolveResponse
import com.example.data.remote.V3SearchResponse
import com.example.data.remote.V3SearchResultItem
import com.example.data.remote.V3SeasonDto
import com.example.data.remote.V3SeasonsResponse
import com.example.data.remote.V3SourceItemDto
import com.example.data.remote.V3SourcesResponse
import com.example.data.remote.session.PvSessionManager
import com.example.data.repository.AnimeRepository
import com.example.data.repository.preferReliablePosterUrl
import com.example.data.repository.sanitizeSynopsisHtml
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Response
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class RealUserFlowRegressionTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    private val unusedAniList = object : AniListGraphQLService {
        override suspend fun postQuery(request: AniListGraphQLRequest): Response<AniListGraphQLResponse> =
            Response.error(500, "".toResponseBody(null))
    }

    @Before
    fun setup() {
        PvSessionManager.clearSession()
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        PvSessionManager.clearSession()
        db.close()
    }

    @Test
    fun perResourceSessionBindingSurvivesConcurrentOrEmptySearches() {
        PvSessionManager.updateSessionId("sess-home-1")
        PvSessionManager.bindSession("NP-A-F1AF3D", "sess-home-1")
        PvSessionManager.bindSession("NP-E-F1AF3D-0001", "sess-home-1")

        // Another search creates a second session
        PvSessionManager.updateSessionId("sess-search-2")
        PvSessionManager.bindSession("NP-A-323ABE", "sess-search-2")

        // An empty alias search must NOT overwrite active session when allowOverwriteIfActive = false
        PvSessionManager.updateSessionId("sess-empty-3", allowOverwriteIfActive = false)
        assertEquals("sess-search-2", PvSessionManager.currentSessionId())

        // Each resource resolves to its OWN minting session, including derived NP-S/NP-E paths
        assertEquals("sess-home-1", PvSessionManager.sessionForPath("/api/v1/anime/NP-A-F1AF3D"))
        assertEquals("sess-home-1", PvSessionManager.sessionForPath("/api/v1/episodes/NP-E-F1AF3D-0001/sources"))
        assertEquals("sess-home-1", PvSessionManager.sessionForPath("/api/v1/seasons/NP-S-F1AF3D-001/episodes"))
        assertEquals("sess-search-2", PvSessionManager.sessionForPath("/api/v1/anime/NP-A-323ABE"))
        assertEquals("sess-search-2", PvSessionManager.sessionForPath("/api/v1/episodes/NP-E-323ABE-0001/resolve"))
    }

    @Test
    fun homeCatalogHydratesCanonicalBackendIdsSkipsMovieSeasonsAndPreservesReliablePoster() = runTest {
        val seasonCalls = AtomicInteger(0)
        val searchCalls = AtomicInteger(0)
        val api = object : ProphecyVerseApiService {
            override suspend fun getCatalogHome(): Response<V3CatalogHomeResponse> = Response.success(
                V3CatalogHomeResponse(
                    status = "success",
                    sessionId = "sess-catalog-home",
                    cached = true,
                    sections = V3HomeSectionsDto(
                        trending = listOf(
                            V3HomeCatalogItemDto(
                                animeId = "NP-A-D1035D",
                                anilistId = 21,
                                title = "ONE PIECE",
                                titleEnglish = "ONE PIECE",
                                mediaType = "series",
                                format = "TV",
                                status = "RELEASING",
                                year = 1999,
                                score = 8.7,
                                genres = listOf("Action", "Adventure", "Drama"),
                                description = "Gold Roger.<br><br><i>Source: AniList</i>",
                                posterUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21.jpg",
                                bannerUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/banner/21.jpg",
                                totalSeasons = 1,
                                totalEpisodes = 1179,
                                verifiedEpisodes = 1179
                            )
                        ),
                        movies = listOf(
                            V3HomeCatalogItemDto(
                                animeId = "NP-A-F1AF3D",
                                anilistId = 21519,
                                title = "Your Name.",
                                mediaType = "movie",
                                format = "MOVIE",
                                status = "FINISHED",
                                year = 2016,
                                score = 8.5,
                                genres = listOf("Drama", "Romance"),
                                posterUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21519.jpg",
                                totalSeasons = 0,
                                verifiedEpisodes = 1,
                                primaryEpisodeId = "NP-E-F1AF3D-0001"
                            )
                        )
                    )
                )
            )

            override suspend fun searchAnime(query: String): Response<V3SearchResponse> {
                searchCalls.incrementAndGet()
                return Response.success(V3SearchResponse(status = "success", sessionId = "s-unused", query = query))
            }

            override suspend fun getAnimeDetails(animeId: String): Response<V3AnimeDetailsResponse> =
                if (animeId == "NP-A-F1AF3D") {
                    Response.success(
                        V3AnimeDetailsResponse(
                            status = "success",
                            animeId = "NP-A-F1AF3D",
                            title = "Your Name.",
                            mediaType = "movie",
                            year = 2016,
                            posterUrl = "https://anizone.to/images/anime/blocked.jpg",
                            totalSeasons = 0,
                            primaryEpisodeId = "NP-E-F1AF3D-0001"
                        )
                    )
                } else {
                    Response.success(
                        V3AnimeDetailsResponse(
                            status = "success",
                            animeId = "NP-A-D1035D",
                            title = "One Piece",
                            mediaType = "series",
                            year = 1999,
                            posterUrl = "https://anizone.to/images/anime/blocked-op.jpg",
                            totalSeasons = 1,
                            verifiedEpisodes = 1
                        )
                    )
                }

            override suspend fun getAnimeSeasons(animeId: String): Response<V3SeasonsResponse> {
                seasonCalls.incrementAndGet()
                return Response.success(
                    V3SeasonsResponse(
                        status = "success",
                        animeId = animeId,
                        seasons = listOf(V3SeasonDto(seasonId = "NP-S-D1035D-001", seasonNumber = 1, verifiedEpisodes = 1))
                    )
                )
            }

            override suspend fun getSeasonEpisodes(seasonId: String): Response<V3EpisodesResponse> =
                Response.success(
                    V3EpisodesResponse(
                        status = "success",
                        seasonId = seasonId,
                        episodes = listOf(V3EpisodeDto(episodeId = "NP-E-D1035D-0001", episodeNumber = 1, title = "Ep 1", verification = "verified"))
                    )
                )

            override suspend fun getEpisodeSources(episodeId: String): Response<V3SourcesResponse> =
                Response.success(
                    V3SourcesResponse(
                        status = "success",
                        episodeId = episodeId,
                        providers = listOf(
                            V3ProviderSourceGroupDto(
                                provider = "MovieBox",
                                sources = listOf(V3SourceItemDto(sourceId = "src-mb", provider = "MovieBox", quality = "1080p", available = true))
                            ),
                            V3ProviderSourceGroupDto(
                                provider = "FourKHDHub",
                                sources = listOf(V3SourceItemDto(sourceId = "src-4k", provider = "FourKHDHub", quality = "1080p", available = true))
                            )
                        )
                    )
                )

            override suspend fun resolveEpisode(episodeId: String, request: V3ResolveRequest): Response<V3ResolveResponse> =
                Response.error(404, "".toResponseBody(null))
        }

        val repo = AnimeRepository(
            database = db,
            prophecyApi = api,
            aniListApi = unusedAniList,
            applicationContext = context,
            d1DataSource = createTestD1DataSource()
        )

        assertTrue(repo.refreshHomeDiscovery(force = true).isSuccess)
        assertEquals(0, searchCalls.get())

        // Verify K-Drama rail does NOT include Drama-tagged Japanese anime!
        assertTrue(repo.observeKDramas().first().isEmpty())

        // Verify HTML tags were cleaned from synopsis
        val op = db.animeDao().getAnimeById("anilist_21")!!
        assertEquals("NP-A-D1035D", op.backendAnimeId)
        assertFalse(op.synopsis.orEmpty().contains("<br>"))
        assertFalse(op.synopsis.orEmpty().contains("<i>"))

        // Verify Movie details uses pre-mapped backendAnimeId without searching, skips /seasons, and preserves AniList poster
        assertTrue(repo.refreshAnimeDetails("anilist_21519").isSuccess)
        assertEquals(0, searchCalls.get())
        assertEquals(0, seasonCalls.get())
        val movie = db.animeDao().getAnimeById("anilist_21519")!!
        assertEquals("https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21519.jpg", movie.posterUrl)

        // Verify Series details preserves AniList poster instead of overwriting with blocked anizone.to URL
        assertTrue(repo.refreshAnimeDetails("anilist_21").isSuccess)
        val opAfter = db.animeDao().getAnimeById("anilist_21")!!
        assertEquals("https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21.jpg", opAfter.posterUrl)

        // Verify discovered sources are prioritized (FourKHDHub before MovieBox)
        val snap = repo.discoverStreamsForScope("anilist_21", 1, 1, "NP-E-D1035D-0001").getOrThrow()
        assertEquals(listOf("FourKHDHub", "MovieBox"), snap.sources.map { it.label })
    }

    @Test
    fun canonicalAliasMigrationClearsSequelYearSoSeason1MatchesBackend() = runTest {
        db.animeDao().upsertAnime(
            AnimeEntry(
                id = "anilist_195604",
                aniListId = 195604,
                preferredTitle = "Black Clover Season 2",
                year = "2026",
                episodeCount = 8,
                canonicalAnimeId = 97940,
                canonicalTitle = "Black Clover",
                canonicalSeasonNumber = 2,
                format = "TV",
                isPlayable = true
            )
        )
        val repo = AnimeRepository(
            database = db,
            prophecyApi = LegacyFixtureToV3Adapter(object : LegacyFixtureApi {}),
            aniListApi = unusedAniList,
            applicationContext = context,
            d1DataSource = createTestD1DataSource()
        )
        val route = repo.resolveCanonicalRoute("anilist_195604")
        assertTrue(route.resolved)
        assertEquals("anilist_97940", route.animeId)
        val migrated = db.animeDao().getAnimeById("anilist_97940")
        assertNotNull(migrated)
        assertEquals("Black Clover", migrated!!.preferredTitle)
        assertNull(migrated.year)
        assertNull(migrated.episodeCount)
    }

    @Test
    fun posterAndSynopsisHelpersHandleBlockedHostsAndHtml() {
        assertEquals(
            "https://s4.anilist.co/poster.jpg",
            preferReliablePosterUrl("https://anizone.to/images/anime/123.jpg", "https://s4.anilist.co/poster.jpg")
        )
        assertEquals(
            "Line 1\n\nLine 2 & more",
            sanitizeSynopsisHtml("Line 1<br><br><i>Line 2 &amp; more</i>")
        )
    }

    @Test
    fun partialBackendHomeMergesIntoFullAniListHomeAndFixesSearchBlockedPoster() = runTest {
        val searchCalls = AtomicInteger(0)
        val aniListWithFullHome = object : AniListGraphQLService {
            override suspend fun postQuery(request: AniListGraphQLRequest): Response<AniListGraphQLResponse> =
                Response.success(
                    AniListGraphQLResponse(
                        data = com.example.data.remote.AniListData(
                            trending = com.example.data.remote.AniListPage(
                                media = listOf(
                                    com.example.data.remote.AniListMedia(
                                        id = 21,
                                        title = com.example.data.remote.AniListTitle(romaji = "ONE PIECE", english = "ONE PIECE"),
                                        format = "TV",
                                        status = "RELEASING",
                                        startDate = com.example.data.remote.AniListFuzzyDate(year = 1999),
                                        averageScore = 88,
                                        coverImage = com.example.data.remote.AniListCoverImage(large = "https://s4.anilist.co/op1999.jpg"),
                                        bannerImage = "https://s4.anilist.co/op1999_banner.jpg"
                                    )
                                )
                            ),
                            seasonal = com.example.data.remote.AniListPage(
                                media = listOf(
                                    com.example.data.remote.AniListMedia(
                                        id = 154587,
                                        title = com.example.data.remote.AniListTitle(romaji = "Sousou no Frieren", english = "Frieren"),
                                        format = "TV",
                                        status = "RELEASING",
                                        startDate = com.example.data.remote.AniListFuzzyDate(year = 2023),
                                        averageScore = 91
                                    )
                                )
                            ),
                            popular = com.example.data.remote.AniListPage(
                                media = listOf(
                                    com.example.data.remote.AniListMedia(
                                        id = 1535,
                                        title = com.example.data.remote.AniListTitle(romaji = "DEATH NOTE", english = "Death Note"),
                                        format = "TV",
                                        status = "FINISHED",
                                        startDate = com.example.data.remote.AniListFuzzyDate(year = 2006),
                                        averageScore = 84
                                    )
                                )
                            ),
                            movies = com.example.data.remote.AniListPage(
                                media = listOf(
                                    com.example.data.remote.AniListMedia(
                                        id = 21519,
                                        title = com.example.data.remote.AniListTitle(romaji = "Kimi no Na wa.", english = "Your Name."),
                                        format = "MOVIE",
                                        status = "FINISHED",
                                        startDate = com.example.data.remote.AniListFuzzyDate(year = 2016),
                                        averageScore = 85,
                                        coverImage = com.example.data.remote.AniListCoverImage(large = "https://s4.anilist.co/yn.jpg")
                                    )
                                )
                            )
                        )
                    )
                )
        }

        val partialV3Api = object : ProphecyVerseApiService {
            // Mirrors live backend: trending=0, seasonal=0, popular=1, movies=1
            override suspend fun getCatalogHome(): Response<V3CatalogHomeResponse> = Response.success(
                V3CatalogHomeResponse(
                    status = "success",
                    sessionId = "sess-partial-home",
                    cached = true,
                    sections = V3HomeSectionsDto(
                        trending = emptyList(),
                        seasonal = emptyList(),
                        popular = listOf(
                            V3HomeCatalogItemDto(
                                animeId = "NP-A-58C48A",
                                anilistId = 1535,
                                title = "Death Note",
                                mediaType = "series",
                                format = "TV",
                                year = 2006,
                                verifiedEpisodes = 37
                            )
                        ),
                        movies = listOf(
                            V3HomeCatalogItemDto(
                                animeId = "NP-A-F896EF",
                                anilistId = 21519,
                                title = "Your Name.",
                                mediaType = "movie",
                                format = "MOVIE",
                                year = 2016,
                                verifiedEpisodes = 1,
                                primaryEpisodeId = "NP-E-F896EF-0001"
                            )
                        )
                    )
                )
            )

            override suspend fun searchAnime(query: String): Response<V3SearchResponse> {
                searchCalls.incrementAndGet()
                return Response.success(
                    V3SearchResponse(
                        status = "success",
                        sessionId = "sess-search-op",
                        query = query,
                        results = listOf(
                            V3SearchResultItem(
                                animeId = "NP-A-LIVE23",
                                title = "ONE PIECE",
                                mediaType = "series",
                                year = 2023,
                                posterUrl = "https://pbcdn.aoneroom.com/liveaction2023.jpg"
                            ),
                            V3SearchResultItem(
                                animeId = "NP-A-ANIME99",
                                title = "One Piece",
                                mediaType = "series",
                                year = 1999,
                                posterUrl = "https://anizone.to/images/anime/blocked.jpg"
                            )
                        )
                    )
                )
            }

            override suspend fun getAnimeDetails(animeId: String): Response<V3AnimeDetailsResponse> =
                Response.error(404, "".toResponseBody(null))
            override suspend fun getAnimeSeasons(animeId: String): Response<V3SeasonsResponse> =
                Response.error(404, "".toResponseBody(null))
            override suspend fun getSeasonEpisodes(seasonId: String): Response<V3EpisodesResponse> =
                Response.error(404, "".toResponseBody(null))
            override suspend fun getEpisodeSources(episodeId: String): Response<V3SourcesResponse> =
                Response.error(404, "".toResponseBody(null))
            override suspend fun resolveEpisode(episodeId: String, request: V3ResolveRequest): Response<V3ResolveResponse> =
                Response.error(404, "".toResponseBody(null))
        }

        val repo = AnimeRepository(
            database = db,
            prophecyApi = partialV3Api,
            aniListApi = aniListWithFullHome,
            applicationContext = context,
            d1DataSource = createTestD1DataSource()
        )

        assertTrue(repo.refreshHomeDiscovery(force = true).isSuccess)
        // Trending and Seasonal MUST be populated from AniList despite partial V3 home!
        assertEquals(listOf("anilist_21"), repo.observeTrending().first().map { it.id })
        assertEquals(listOf("anilist_154587"), repo.observeSeasonal().first().map { it.id })
        // Anime TV shows MUST NOT leak into Web Series or K-Drama!
        assertTrue(repo.observeWebSeries().first().isEmpty())
        assertTrue(repo.observeKDramas().first().isEmpty())
        // V3 canonical backendAnimeId + session MUST be pre-hydrated onto AniList Home entries!
        assertEquals("NP-A-F896EF", db.animeDao().getAnimeById("anilist_21519")?.backendAnimeId)
        assertEquals("NP-A-58C48A", db.animeDao().getAnimeById("anilist_1535")?.backendAnimeId)
        assertEquals("sess-partial-home", PvSessionManager.sessionForPath("/api/v1/anime/NP-A-F896EF"))

        // Search returns anizone.to (blocked) for One Piece 1999 -> MUST reuse s4.anilist.co from anilist_21!
        assertTrue(repo.searchAnimePage("One Piece", 1).isSuccess)
        assertEquals("https://s4.anilist.co/op1999.jpg", db.animeDao().getAnimeById("NP-A-ANIME99")?.posterUrl)
        assertEquals("https://s4.anilist.co/op1999_banner.jpg", db.animeDao().getAnimeById("NP-A-ANIME99")?.bannerUrl)
        // Live-action 2023 keeps its own non-blocked poster!
        assertEquals("https://pbcdn.aoneroom.com/liveaction2023.jpg", db.animeDao().getAnimeById("NP-A-LIVE23")?.posterUrl)
    }
}
