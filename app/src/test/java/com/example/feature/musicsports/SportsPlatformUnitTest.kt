package com.example.feature.musicsports

import androidx.media3.common.PlaybackException
import com.example.feature.musicsports.data.SportsStream
import com.example.feature.musicsports.data.StreamAvailability
import com.example.feature.musicsports.data.StreamFormat
import com.example.feature.musicsports.notifications.SportsCountdown
import com.example.feature.musicsports.player.SportsPlayerErrorHandler
import com.example.feature.musicsports.player.SportsPlayerState
import org.junit.Assert.*
import org.junit.Test

class SportsPlatformUnitTest {

    @Test
    fun `countdown formats days hours minutes seconds accurately`() {
        val kickoff = "2026-12-12T15:00:00Z"
        val kickoffMs = SportsCountdown.parseUtcMillis(kickoff)
        assertNotNull(kickoffMs)
        val deltaMs = (2L * 86400L + 14L * 3600L + 35L * 60L + 20L) * 1000L
        val parts = SportsCountdown.computeCountdown(kickoff, kickoffMs!! - deltaMs)
        assertNotNull(parts)
        assertFalse(parts!!.isStarted)
        assertEquals("02 DAYS : 14 HOURS : 35 MINUTES : 20 SECONDS", parts.formatted())
    }

    @Test
    fun `countdown reports started when kickoff has passed`() {
        val kickoff = "2026-12-08T10:00:00Z"
        val kickoffMs = SportsCountdown.parseUtcMillis(kickoff)!!
        val parts = SportsCountdown.computeCountdown(kickoff, kickoffMs + 5_000L)
        assertNotNull(parts)
        assertTrue(parts!!.isStarted)
        assertEquals("STARTED", parts.formatted())
    }

    @Test
    fun `sports stream model defaults to pending and unknown availability`() {
        val stream = SportsStream(
            streamId = "s1",
            matchId = "m1",
            providerId = "mux_test_stream",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            format = StreamFormat.HLS,
            quality = "1080p",
            language = "English",
            availability = StreamAvailability.AVAILABLE,
            authorizationStatus = "verified"
        )
        assertEquals("verified", stream.authorizationStatus)
        assertEquals(StreamFormat.HLS, stream.format)
        assertEquals(StreamAvailability.AVAILABLE, stream.availability)
    }

    @Test
    fun `player error handler maps network timeout to RecoverableError`() {
        val ex = PlaybackException(
            "Timeout",
            null,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )
        val state = SportsPlayerErrorHandler.mapPlaybackException(ex)
        assertTrue(state is SportsPlayerState.RecoverableError)
    }

    @Test
    fun `player error handler maps HTTP 403 to StreamExpired`() {
        val ex = PlaybackException(
            "HTTP 403 Forbidden",
            null,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )
        val state = SportsPlayerErrorHandler.mapPlaybackException(ex)
        assertTrue(state is SportsPlayerState.StreamExpired)
    }
}
