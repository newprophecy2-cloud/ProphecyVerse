package com.example

import com.example.core.network.BackendConfig
import com.example.data.remote.V3ResolveRequest
import com.example.data.remote.moviebox.MovieBoxAdapter
import com.example.data.remote.moviebox.MovieBoxClient
import com.example.data.remote.moviebox.MovieBoxProphecyApiService
import com.example.data.remote.moviebox.MovieBoxSession
import com.example.data.remote.moviebox.MovieBoxSessionStore
import com.example.data.remote.moviebox.parseJwtClaims
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class MovieBoxProviderTest {

    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    @Test
    fun workerFirstConfigExcludesUpstreamMovieBoxHostsAndSecrets() {
        assertEquals(2, BackendConfig.HOST_POOL.size)
        assertEquals("https://apiv1.prophecyverse.tech/v1/mb", BackendConfig.HOST_POOL[0])
        assertEquals("https://prophecy-verse-cloud-api.newprophecy4.workers.dev/v1/mb", BackendConfig.HOST_POOL[1])
        assertFalse(BackendConfig.HOST_POOL.any { it.contains("://prophecyverse.tech") })
        assertFalse(BackendConfig.BASE_URL.contains("aoneroom.com"))
        assertFalse(BackendConfig.BASE_URL.contains("inmoviebox.com"))
    }

    @Test
    fun movieBoxClientRoutesOnlyThroughWorkerWithoutUpstreamSigningHeaders() = runTest {
        val observedUrls = mutableListOf<String>()
        val observedHeaderNames = mutableSetOf<String>()
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            observedUrls.add(req.url.toString())
            observedHeaderNames.addAll(req.headers.names().map { it.lowercase() })
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"code":0,"data":{"tabId":0,"items":[]}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }
        val client = MovieBoxClient(OkHttpClient.Builder().addInterceptor(interceptor).build())
        val res = client.getHomeTabOperating()
        assertEquals(0, (res["tabId"] as? Number)?.toInt())
        assertEquals(1, observedUrls.size)
        assertTrue(observedUrls.first().startsWith("https://apiv1.prophecyverse.tech/v1/mb/wefeed-mobile-bff/tab-operating"))
        assertFalse(observedHeaderNames.contains("x-tr-signature"))
        assertFalse(observedHeaderNames.contains("x-client-token"))
        assertFalse(observedHeaderNames.contains("x-client-build"))
        assertFalse(observedHeaderNames.contains("x-client-info"))
    }

    @Test
    fun movieBoxClientFallsBackToWorkersDevOnPrimaryTimeoutAndEdge403() = runTest {
        val attemptedHosts = mutableListOf<String>()
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val host = req.url.host
            attemptedHosts.add(host)
            if (host == "apiv1.prophecyverse.tech") {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .body("<html>Cloudflare Browser Check</html>".toResponseBody("text/html".toMediaType()))
                    .build()
            } else {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"code":0,"data":{"tabId":0,"items":[]}}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
        val client = MovieBoxClient(OkHttpClient.Builder().addInterceptor(interceptor).build())
        val res = client.getHomeTabOperating()
        assertEquals(0, (res["tabId"] as? Number)?.toInt())
        assertTrue(attemptedHosts.contains("apiv1.prophecyverse.tech"))
        assertTrue(attemptedHosts.contains("prophecy-verse-cloud-api.newprophecy4.workers.dev"))
    }

    @Test
    fun movieBoxClientFailsFastOnWorkerAttestationRejectionAndRetries500AcrossHosts() = runTest {
        val attemptedAuthHosts = mutableListOf<String>()
        val authFailClient = MovieBoxClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                attemptedAuthHosts.add(req.url.host)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .header("Content-Type", "application/json")
                    .body("""{"ok":false,"code":"ATTESTATION_FAILED"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }.build()
        )
        var authEx: Throwable? = null
        try {
            authFailClient.getHomeTabOperating()
        } catch (t: Throwable) {
            authEx = t
        }
        assertNotNull(authEx)
        assertEquals(listOf("apiv1.prophecyverse.tech"), attemptedAuthHosts)

        val attempted500Hosts = mutableListOf<String>()
        val fallback500Client = MovieBoxClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                attempted500Hosts.add(req.url.host)
                if (req.url.host == "apiv1.prophecyverse.tech") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Internal Server Error")
                        .body("""{"ok":false,"code":"INTERNAL_ERROR"}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"code":0,"data":{"results":[]}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }.build()
        )
        val searchRes = fallback500Client.search("naruto")
        assertNotNull(searchRes)
        assertTrue(attempted500Hosts.contains("apiv1.prophecyverse.tech"))
        assertTrue(attempted500Hosts.contains("prophecy-verse-cloud-api.newprophecy4.workers.dev"))
    }

    @Test
    fun sessionJwtClaimsAndValidityWorkCorrectly() {
        val payloadB64 = """{"userId":"123456789","exp":1893456000,"role":"visitor"}"""
            .encodeUtf8().base64Url().trimEnd('=')
        val jwt = "eyJhbGciOiJIUzI1NiJ9.$payloadB64.sig"
        val (uid, exp) = parseJwtClaims(jwt)
        assertEquals("123456789", uid)
        assertEquals(1893456000L, exp)

        assertTrue(MovieBoxSession("tok", uid, Long.MAX_VALUE).isValid(1700000000L))
        assertFalse(MovieBoxSession("tok", uid, 100L).isValid(1700000000L))
        assertFalse(MovieBoxSession("  ", uid, Long.MAX_VALUE).isValid(1700000000L))
    }

    @Test
    fun adapterTitleCleaningDashManifestAndNoticeDetection() {
        assertEquals("Attack on Titan", MovieBoxAdapter.cleanMovieBoxTitle("[Dub] Attack on Titan"))
        assertEquals("(500) Days of Summer", MovieBoxAdapter.cleanMovieBoxTitle("(500) Days of Summer"))
        assertEquals("Inception (2010)", MovieBoxAdapter.cleanMovieBoxTitle("Inception (2010)"))
        assertEquals("Dune", MovieBoxAdapter.cleanMovieBoxTitle("Dune [2021]"))
        assertEquals("Breaking Bad", MovieBoxAdapter.cleanMovieBoxTitle("Breaking Bad S01"))

        assertTrue(
            MovieBoxAdapter.isDeprecationNoticeUrl(
                "https://macdn.aoneroom.com/other/2026/10/10/80da52722ee7de7a4303290af6783424.mp4"
            )
        )
        assertFalse(
            MovieBoxAdapter.isDeprecationNoticeUrl(
                "https://bcdn.hakunaymatata.com/resource/real.mp4"
            )
        )

        val policyJson = """{"Statement":[{"Resource":"https://cdn.example.com/dash/movie_42/*"}]}"""
        val policyB64 = policyJson.encodeUtf8().base64().replace('+', '-').replace('=', '_').replace('/', '~')
        assertEquals(
            "https://cdn.example.com/dash/movie_42/index.mpd",
            MovieBoxAdapter.resolveDashManifestFromPolicy("CloudFront-Policy=$policyB64; CloudFront-Signature=xyz")
        )
        assertNull(MovieBoxAdapter.resolveDashManifestFromPolicy("other=123"))
    }

    @Test
    fun movieBoxProphecyApiServiceEndToEndHomeSearchDetailsSourcesResolve() = runTest {
        val observedPostContentTypes = mutableListOf<String?>()
        var observedSearchPostBody: String? = null
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            if (req.method == "POST") {
                observedPostContentTypes.add(req.body?.contentType()?.toString())
                if (req.url.encodedPath.endsWith("/subject-api/search/v2")) {
                    val buf = okio.Buffer()
                    req.body?.writeTo(buf)
                    observedSearchPostBody = buf.readUtf8()
                }
            }
            val path = req.url.encodedPath
            val jsonBody = when {
                path.endsWith("/user-api/visitor-login") -> """
                    {"code":0,"data":{"token":"visitor_jwt_token","uid":"u101"}}
                """.trimIndent()
                path.endsWith("/tab-operating") -> """
                    {
                      "code":0,
                      "data":{
                        "items":[
                          {
                            "title":"Featured",
                            "banner":{
                              "banners":[
                                {
                                  "url":"https://pbcdn.aoneroom.com/banner1.jpg",
                                  "subject":{
                                    "subjectId":"101",
                                    "title":"Interstellar",
                                    "subjectType":1,
                                    "releaseDate":"2014-11-07",
                                    "imdbRatingValue":"8.7",
                                    "genre":["Sci-Fi","Drama"],
                                    "cover":{"url":"https://pbcdn.aoneroom.com/interstellar.jpg"}
                                  }
                                }
                              ]
                            },
                            "subjects":[
                              {
                                "subjectId":"202",
                                "title":"Solo Leveling",
                                "subjectType":2,
                                "releaseDate":"2024-01-07",
                                "imdbRatingValue":"8.5",
                                "genre":["Anime","Action"],
                                "cover":{"url":"https://pbcdn.aoneroom.com/solo.jpg"}
                              },
                              {
                                "subjectId":"303",
                                "title":"Squid Game",
                                "subjectType":2,
                                "countryName":"South Korea",
                                "releaseDate":"2021-09-17",
                                "imdbRatingValue":"8.0",
                                "genre":["Drama","Thriller"],
                                "cover":{"url":"https://pbcdn.aoneroom.com/squid.jpg"}
                              },
                              {
                                "subjectId":"404",
                                "title":"Breaking Bad",
                                "subjectType":2,
                                "countryName":"United States",
                                "releaseDate":"2008-01-20",
                                "imdbRatingValue":"9.5",
                                "genre":["Crime","Drama"],
                                "cover":{"url":"https://pbcdn.aoneroom.com/bb.jpg"}
                              }
                            ]
                          }
                        ]
                      }
                    }
                """.trimIndent()
                path.endsWith("/subject-api/search/v2") -> """
                    {
                      "code":0,
                      "data":{
                        "results":[
                          {
                            "subjects":[
                              {
                                "subjectId":"202",
                                "title":"Solo Leveling",
                                "subjectType":2,
                                "releaseDate":"2024-01-07",
                                "genre":["Anime"],
                                "cover":{"url":"https://pbcdn.aoneroom.com/solo.jpg"}
                              }
                            ]
                          }
                        ]
                      }
                    }
                """.trimIndent()
                path.endsWith("/subject-api/get") -> {
                    val sid = req.url.queryParameter("subjectId")
                    if (sid == "101") {
                        """
                        {
                          "code":0,
                          "data":{
                            "subject":{
                              "subjectId":"101",
                              "title":"Interstellar",
                              "subjectType":1,
                              "releaseDate":"2014-11-07",
                              "description":"Space travel epic",
                              "cover":{"url":"https://pbcdn.aoneroom.com/interstellar.jpg"},
                              "genre":["Sci-Fi"]
                            }
                          }
                        }
                        """.trimIndent()
                    } else {
                        """
                        {
                          "code":0,
                          "data":{
                            "subject":{
                              "subjectId":"202",
                              "title":"Solo Leveling",
                              "subjectType":2,
                              "releaseDate":"2024-01-07",
                              "description":"Hunter rises",
                              "cover":{"url":"https://pbcdn.aoneroom.com/solo.jpg"},
                              "genre":["Anime"]
                            }
                          }
                        }
                        """.trimIndent()
                    }
                }
                path.endsWith("/subject-api/season-info") -> """
                    {"code":0,"data":{"seasons":[{"se":1,"maxEp":2}]}}
                """.trimIndent()
                path.endsWith("/subject-api/play-info/v2") -> """
                    {
                      "code":0,
                      "data":{
                        "title":"Solo Leveling",
                        "streams":[
                          {
                            "id":"st1",
                            "format":"MP4",
                            "codecName":"H264",
                            "resolutions":"1080",
                            "size":"500000000",
                            "signCookie":"CloudFront-Signature=abc;",
                            "url":"https://bcdn.hakunaymatata.com/resource/ep1_1080.mp4"
                          },
                          {
                            "id":"st2",
                            "format":"MP4",
                            "codecName":"H264",
                            "resolutions":"720",
                            "size":"300000000",
                            "signCookie":"CloudFront-Signature=abc;",
                            "url":"https://bcdn.hakunaymatata.com/resource/ep1_720.mp4"
                          }
                        ]
                      }
                    }
                """.trimIndent()
                path.endsWith("/subject-api/resource/v2") -> """
                    {"code":0,"data":{"list":[]}}
                """.trimIndent()
                else -> """{"code":0,"data":{}}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(jsonBody.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = MovieBoxClient(
            httpClient = http,
            sessionStore = MovieBoxSessionStore(),
            hostPool = listOf("https://mock.aoneroom.com")
        )
        val service = MovieBoxProphecyApiService(client)

        val homeResp = service.getCatalogHome()
        assertTrue(homeResp.isSuccessful)
        val sections = homeResp.body()!!.sections!!
        assertEquals(4, sections.trending.size)
        assertEquals(1, sections.movies.size)
        assertEquals("mb:101:s0:e0", sections.movies.first().primaryEpisodeId)
        assertTrue(sections.popular.any { it.mediaType == "kdrama" })
        assertTrue(sections.popular.any { it.mediaType == "series" })

        val searchResp = service.searchAnime("Solo Leveling")
        assertTrue(searchResp.isSuccessful)
        assertEquals("mb_202", searchResp.body()!!.results.first().animeId)

        val detailsResp = service.getAnimeDetails("mb_202")
        assertTrue(detailsResp.isSuccessful)
        assertEquals(1, detailsResp.body()!!.totalSeasons)
        assertEquals(2, detailsResp.body()!!.verifiedEpisodes)

        val seasonsResp = service.getAnimeSeasons("mb_202")
        assertTrue(seasonsResp.isSuccessful)
        val seasonId = seasonsResp.body()!!.seasons.first().seasonId
        assertEquals("mb:202:s1", seasonId)

        val epsResp = service.getSeasonEpisodes(seasonId)
        assertTrue(epsResp.isSuccessful)
        assertEquals(2, epsResp.body()!!.episodes.size)
        val epId = epsResp.body()!!.episodes.first().episodeId
        assertEquals("mb:202:s1:e1", epId)

        val srcResp = service.getEpisodeSources(epId)
        assertTrue(srcResp.isSuccessful)
        assertEquals("Direct HD", srcResp.body()!!.providers.first().provider)
        val sources = srcResp.body()!!.providers.first().sources
        assertEquals(2, sources.size)
        assertEquals("1080p", sources.first().quality)

        val resolveResp = service.resolveEpisode(epId, V3ResolveRequest(sourceId = sources.first().sourceId))
        assertTrue(resolveResp.isSuccessful)
        val resolved = resolveResp.body()!!
        assertEquals("Direct HD", resolved.provider)
        assertEquals("https://bcdn.hakunaymatata.com/resource/ep1_1080.mp4", resolved.streamUrl)
        assertNotNull(resolved.headers)
        assertEquals(MovieBoxClient.STREAM_REFERER, resolved.headers!!["Referer"])
        assertEquals("CloudFront-Signature=abc", resolved.headers!!["Cookie"])
        assertTrue(observedPostContentTypes.isNotEmpty())
        assertTrue(observedPostContentTypes.all { it == "application/json" })
        assertNotNull(observedSearchPostBody)
        assertTrue("Expected integer page:1 in search body: $observedSearchPostBody", observedSearchPostBody!!.contains("\"page\":1"))
        assertTrue("Expected perPage<=20 (15) in search body: $observedSearchPostBody", observedSearchPostBody!!.contains("\"perPage\":15"))
        assertTrue("Expected integer subjectType:0 in search body: $observedSearchPostBody", observedSearchPostBody!!.contains("\"subjectType\":0"))
    }

    @Test
    fun sanitizeSynopsisHtml_decodesHtmlEntities() {
        val raw = "<p>A team&apos;s mission&nbsp;&mdash; &ldquo;home&rdquo; &amp; &lt;beyond&gt;&#x27;s edge</p>"
        val cleaned = com.example.data.repository.sanitizeSynopsisHtml(raw)!!
        assertFalse("Should not contain raw &apos;", cleaned.contains("&apos;"))
        assertFalse("Should not contain raw &nbsp;", cleaned.contains("&nbsp;"))
        assertTrue(cleaned.contains("team's mission"))
        assertTrue(cleaned.contains("\"home\""))
        assertTrue(cleaned.contains("& <beyond>'s edge"))
    }
}
