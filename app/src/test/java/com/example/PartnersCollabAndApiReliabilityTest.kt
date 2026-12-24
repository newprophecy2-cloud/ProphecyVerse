package com.example

import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.collab.CollabConfigState
import com.example.data.collab.HeroCollabMode
import com.example.data.collab.PartnersCollabRepository
import com.example.data.remote.NetworkModule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PartnersCollabAndApiReliabilityTest {

    @Test
    fun `default CollabConfigState is unauthorized and keeps Partnership disabled`() {
        val state = CollabConfigState()
        assertFalse(state.isAuthorized)
        assertFalse(state.partnersSectionEnabled)
        assertEquals(HeroCollabMode.NORMAL, state.hero.mode)
        assertFalse(state.popup.isEnabled)
    }

    @Test
    fun `parseCollabConfigJson rejects failed timeout empty or malformed responses`() {
        assertNull(PartnersCollabRepository.parseCollabConfigJson(JSONObject()))
        assertNull(
            PartnersCollabRepository.parseCollabConfigJson(
                JSONObject().apply {
                    put("ok", false)
                    put("error", "Request timed out")
                }
            )
        )
        assertNull(
            PartnersCollabRepository.parseCollabConfigJson(
                JSONObject().apply { put("ok", true) }
            )
        )
        assertNull(
            PartnersCollabRepository.parseCollabConfigJson(
                JSONObject().apply {
                    put("ok", true)
                    put("data", JSONObject().apply { put("partnersSectionEnabled", true) })
                }
            )
        )
    }

    @Test
    fun `parseCollabConfigJson respects admin partnersSectionEnabled false when authorized`() {
        val payload = JSONObject().apply {
            put("ok", true)
            put("data", JSONObject().apply {
                put("version", 7L)
                put("partnersSectionEnabled", false)
                put("hero", JSONObject().apply {
                    put("mode", "NORMAL")
                    put("normalBannerEnabled", true)
                    put("covers", JSONArray())
                })
                put("popup", JSONObject().apply {
                    put("isEnabled", false)
                    put("buttons", JSONArray())
                })
            })
        }

        val parsed = PartnersCollabRepository.parseCollabConfigJson(payload)
        assertNotNull(parsed)
        assertTrue(parsed!!.isAuthorized)
        assertFalse(parsed.partnersSectionEnabled)
        assertEquals(7L, parsed.version)
        assertEquals(HeroCollabMode.NORMAL, parsed.hero.mode)
    }

    @Test
    fun `parseCollabConfigJson activates Partnership and Hero Collab only on valid authorized response`() {
        val payload = JSONObject().apply {
            put("ok", true)
            put("data", JSONObject().apply {
                put("version", 12L)
                put("partnersSectionEnabled", true)
                put("hero", JSONObject().apply {
                    put("mode", "NORMAL_PLUS_SINGLE")
                    put("normalBannerEnabled", true)
                    put("covers", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", "cov_1")
                            put("title", "Official Partner")
                            put("imageUrl", "https://cdn.example.com/banner.jpg")
                            put("destinationUrl", "https://example.com")
                            put("displayOrder", 0)
                        })
                    })
                })
                put("popup", JSONObject().apply {
                    put("isEnabled", true)
                    put("imageUrl", "https://cdn.example.com/popup.jpg")
                    put("buttons", JSONArray())
                })
            })
        }

        val parsed = PartnersCollabRepository.parseCollabConfigJson(payload)
        assertNotNull(parsed)
        assertTrue(parsed!!.isAuthorized)
        assertTrue(parsed.partnersSectionEnabled)
        assertEquals(HeroCollabMode.NORMAL_PLUS_SINGLE, parsed.hero.mode)
        assertEquals(1, parsed.hero.covers.size)
        assertTrue(parsed.popup.isEnabled)
    }

    @Test
    fun `OkHttp clients are configured with slow network timeouts and connection retries`() {
        assertTrue(CloudflareApiClient.httpClient.retryOnConnectionFailure)
        assertTrue(CloudflareApiClient.httpClient.connectTimeoutMillis >= 15_000)
        assertTrue(CloudflareApiClient.httpClient.readTimeoutMillis >= 30_000)

        assertTrue(NetworkModule.movieBoxOkHttpClient.retryOnConnectionFailure)
        assertTrue(NetworkModule.movieBoxOkHttpClient.connectTimeoutMillis >= 15_000)
        assertTrue(NetworkModule.movieBoxOkHttpClient.readTimeoutMillis >= 35_000)
        assertTrue(NetworkModule.movieBoxOkHttpClient.callTimeoutMillis >= 50_000)

        assertTrue(NetworkModule.d1OkHttpClient.retryOnConnectionFailure)
        assertTrue(NetworkModule.d1OkHttpClient.connectTimeoutMillis >= 12_000)
        assertTrue(NetworkModule.d1OkHttpClient.readTimeoutMillis >= 20_000)
    }
}
