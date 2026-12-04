package com.example.data.remote.moviebox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieBoxRegressionTest {

    @Test
    fun `isBcdnNoRefererHost matches all bcdn subdomains and excludes sbcdn`() {
        assertTrue(MovieBoxAdapter.isBcdnNoRefererHost("https://bcdn.hakunaymatata.com/resource/h265/abc.mp4?sign=1&t=2"))
        assertTrue(MovieBoxAdapter.isBcdnNoRefererHost("https://bcdn4.hakunaymatata.com/resource/h265/xyz.mp4?sign=1&t=2"))
        assertTrue(MovieBoxAdapter.isBcdnNoRefererHost("https://bcdn12.hakunaymatata.com/pikahd/test.mp4"))
        assertFalse(MovieBoxAdapter.isBcdnNoRefererHost("https://sbcdn3.hakunaymatata.com/dash/123/index.mpd"))
        assertFalse(MovieBoxAdapter.isBcdnNoRefererHost("https://sbcdn7.hakunaymatata.com/low/480p/123/index.mpd"))
    }

    @Test
    fun `extractInvalidPlayInfoUrls flags 15-min preview clips and short streams`() {
        val payload = mapOf(
            "streams" to listOf(
                mapOf(
                    "url" to "https://sbcdn3.hakunaymatata.com/preview/8112613/v1/8485/index.mpd",
                    "duration" to 900
                ),
                mapOf(
                    "url" to "https://sbcdn3.hakunaymatata.com/dash/12345_1_1_1080/index.mpd",
                    "duration" to 1384
                )
            )
        )
        val invalid = MovieBoxAdapter.extractInvalidPlayInfoUrls(payload, expectedDurationSeconds = 1385L)
        assertTrue(invalid.contains("https://sbcdn3.hakunaymatata.com/preview/8112613/v1/8485/index.mpd"))
        assertFalse(invalid.contains("https://sbcdn3.hakunaymatata.com/dash/12345_1_1_1080/index.mpd"))

        // Even without expectedDuration, /preview/ paths are flagged
        val invalidNoExpected = MovieBoxAdapter.extractInvalidPlayInfoUrls(payload, expectedDurationSeconds = null)
        assertTrue(invalidNoExpected.contains("https://sbcdn3.hakunaymatata.com/preview/8112613/v1/8485/index.mpd"))
    }

    @Test
    fun `parsePlayInfoToReleases omits Referer on bcdn4 direct MP4 streams`() {
        val payload = mapOf(
            "title" to "Blue Box [Hindi]",
            "streams" to listOf(
                mapOf(
                    "id" to "999",
                    "format" to "MP4",
                    "codecName" to "hevc",
                    "resolutions" to "480",
                    "duration" to 1465,
                    "size" to "45000000",
                    "url" to "https://bcdn4.hakunaymatata.com/resource/h265/38c7b767.mp4?sign=abc&t=123",
                    "signCookie" to ""
                )
            )
        )
        val releases = MovieBoxAdapter.parsePlayInfoToReleases(payload, season = 1, episode = 1, userAgent = "TestUA/1.0")
        assertEquals(1, releases.size)
        val headers = releases.first().mirrors.first().headers
        assertFalse("bcdn4 must not receive Referer header", headers.containsKey("Referer"))
        assertEquals("TestUA/1.0", headers["User-Agent"])
    }

    @Test
    fun `parseSearchItems filters out dead hasResource=false entries`() {
        val payload = mapOf(
            "results" to listOf(
                mapOf(
                    "topicType" to "SUBJECT",
                    "subjects" to listOf(
                        mapOf("subjectId" to "8536380660355850152", "subjectType" to 1, "title" to "Blue Box", "hasResource" to false),
                        mapOf("subjectId" to "4791488372160299856", "subjectType" to 2, "title" to "Blue Box S1-S2", "hasResource" to true),
                        mapOf("subjectId" to "2225435141369905464", "subjectType" to 2, "title" to "Blue Box [Hindi] S1-S2", "hasResource" to true)
                    )
                )
            )
        )
        val items = MovieBoxAdapter.parseSearchItems(payload)
        assertEquals(listOf("4791488372160299856", "2225435141369905464"), items.map { it.subjectId })
    }
}
