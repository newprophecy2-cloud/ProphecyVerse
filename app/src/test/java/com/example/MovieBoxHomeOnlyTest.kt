package com.example

import com.example.data.remote.moviebox.MovieBoxClient
import com.example.data.remote.moviebox.MovieBoxHomeErrorMapper
import com.example.data.remote.moviebox.MovieBoxProphecyApiService
import com.example.data.remote.moviebox.MovieBoxScraperException
import com.example.data.remote.moviebox.MovieBoxSessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLHandshakeException

class MovieBoxHomeOnlyTest {

    private fun fakeTabPayload(subjectId: String, title: String, subjectType: Int = 1): String = """
        {
          "code": 0,
          "data": {
            "operatingList": [
              {
                "title": "Featured",
                "subjects": [
                  {
                    "subjectId": "$subjectId",
                    "title": "$title",
                    "subjectType": $subjectType,
                    "cover": { "url": "https://cdn.example.com/$subjectId.jpg" },
                    "imdbRatingValue": "8.4",
                    "genre": "Action,Drama"
                  }
                ]
              }
            ]
          }
        }
    """.trimIndent()

    private fun fakeEmptyTabPayload(): String = """
        { "code": 0, "data": { "operatingList": [] } }
    """.trimIndent()

    private fun createService(handler: (tabId: String) -> Response): MovieBoxProphecyApiService {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val tabId = req.url.queryParameter("tabId") ?: "0"
            handler(tabId)
        }
        val ok = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = MovieBoxClient(
            httpClient = ok,
            sessionStore = MovieBoxSessionStore(),
            hostPool = listOf("https://mock-worker.test/v1/mb")
        )
        return MovieBoxProphecyApiService(client)
    }

    private fun jsonResponse(reqUrl: String, code: Int, body: String): Response {
        val req = okhttp3.Request.Builder().url(reqUrl).build()
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    @Test
    fun `all three MovieBox tabs succeed`() = runBlocking {
        val service = createService { tabId ->
            jsonResponse(
                "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId",
                200,
                fakeTabPayload("mb_$tabId", "MovieBox Title $tabId")
            )
        }
        val res = service.fetchHomeTabs()
        assertFalse(res.allFailed)
        assertFalse(res.allEmptySuccess)
        assertEquals(3, res.succeededTabs.size)
        assertEquals(0, res.failedTabs.size)
        assertEquals(3, res.mergedItems.size)
        assertEquals(listOf("mb_0", "mb_1", "mb_2"), res.mergedItems.map { it.subjectId })
    }

    @Test
    fun `one tab fails while other two tabs succeed`() = runBlocking {
        val service = createService { tabId ->
            if (tabId == "1") {
                jsonResponse(
                    "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=1",
                    502,
                    """{"error":"upstream"}"""
                )
            } else {
                jsonResponse(
                    "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId",
                    200,
                    fakeTabPayload("mb_$tabId", "Title $tabId")
                )
            }
        }
        val res = service.fetchHomeTabs()
        assertFalse(res.allFailed)
        assertEquals(2, res.succeededTabs.size)
        assertEquals(1, res.failedTabs.size)
        assertEquals("1", res.failedTabs.first().tabId)
        assertEquals("MovieBox server temporarily unavailable.", res.failedTabs.first().error?.message)
        assertEquals(listOf("mb_0", "mb_2"), res.mergedItems.map { it.subjectId })
    }

    @Test
    fun `all three tabs fail produces full failure and zero merged items`() = runBlocking {
        val service = createService { tabId ->
            jsonResponse(
                "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId",
                503,
                """{"error":"down"}"""
            )
        }
        val res = service.fetchHomeTabs()
        assertTrue(res.allFailed)
        assertEquals(3, res.failedTabs.size)
        assertTrue(res.mergedItems.isEmpty())

        val gatewayResp = service.getCatalogHome()
        assertFalse(gatewayResp.isSuccessful)
        assertEquals(503, gatewayResp.code())
    }

    @Test
    fun `http 401 and 403 map to accurate messages`() = runBlocking {
        val s401 = createService { tabId ->
            jsonResponse("https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId", 401, "{}")
        }
        val r401 = s401.fetchHomeTabs()
        assertTrue(r401.allFailed)
        assertEquals("Authentication required.", r401.failedTabs.first().error?.message)
        assertEquals("HTTP_401", r401.failedTabs.first().error?.debugCode)

        val s403 = createService { tabId ->
            jsonResponse("https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId", 403, "{}")
        }
        val r403 = s403.fetchHomeTabs()
        assertTrue(r403.allFailed)
        assertEquals("Access forbidden.", r403.failedTabs.first().error?.message)
        assertEquals("HTTP_403", r403.failedTabs.first().error?.debugCode)
    }

    @Test
    fun `http 429 and 5xx map to accurate messages`() = runBlocking {
        val s429 = createService { tabId ->
            jsonResponse("https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId", 429, "{}")
        }
        val r429 = s429.fetchHomeTabs()
        assertEquals("Too many requests. Try again later.", r429.failedTabs.first().error?.message)
        assertEquals("HTTP_429", r429.failedTabs.first().error?.debugCode)

        val e500 = MovieBoxHomeErrorMapper.mapException(MovieBoxScraperException.ApiStatus(500))
        assertEquals("MovieBox server temporarily unavailable.", e500.message)
        assertEquals("HTTP_500", e500.debugCode)
    }

    @Test
    fun `dns timeout tls and offline map accurately without leaking sensitive data`() {
        val dns = MovieBoxHomeErrorMapper.mapException(UnknownHostException("Unable to resolve host"))
        assertEquals("Unable to resolve server address.", dns.message)
        assertEquals("DNS_ERROR", dns.debugCode)

        val timeout = MovieBoxHomeErrorMapper.mapException(SocketTimeoutException("connect timed out"))
        assertEquals("Connection timed out.", timeout.message)
        assertEquals("TIMEOUT", timeout.debugCode)

        val tls = MovieBoxHomeErrorMapper.mapException(SSLHandshakeException("Handshake failed"))
        assertEquals("Secure connection failed.", tls.message)
        assertEquals("TLS_ERROR", tls.debugCode)

        val offline = MovieBoxHomeErrorMapper.mapException(RuntimeException("failed"), hasInternet = false)
        assertEquals("Check your internet connection.", offline.message)
        assertEquals("NO_INTERNET", offline.debugCode)
    }

    @Test
    fun `empty valid api response reports empty state and not error`() = runBlocking {
        val service = createService { tabId ->
            jsonResponse(
                "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId",
                200,
                fakeEmptyTabPayload()
            )
        }
        val res = service.fetchHomeTabs()
        assertFalse(res.allFailed)
        assertTrue(res.allEmptySuccess)
        assertTrue(res.mergedItems.isEmpty())
        assertEquals(3, res.succeededTabs.size)
    }

    @Test
    fun `retry after failure succeeds with fresh MovieBox request`() = runBlocking {
        val attempt = AtomicInteger(0)
        val service = createService { tabId ->
            val current = attempt.get()
            if (current < 3) {
                attempt.incrementAndGet()
                jsonResponse("https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId", 503, "{}")
            } else {
                jsonResponse(
                    "https://mock-worker.test/v1/mb/wefeed-mobile-bff/tab-operating?tabId=$tabId",
                    200,
                    fakeTabPayload("retry_$tabId", "Recovered $tabId")
                )
            }
        }
        val first = service.fetchHomeTabs()
        assertTrue(first.allFailed)
        assertTrue(first.mergedItems.isEmpty())

        val second = service.fetchHomeTabs()
        assertFalse(second.allFailed)
        assertEquals(3, second.mergedItems.size)
        assertNotNull(second.mergedItems.firstOrNull { it.subjectId == "retry_0" })
    }
}
