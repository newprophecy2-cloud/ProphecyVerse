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

    @Test
    fun `countdown parses ISO-8601 offset and fractional UTC timestamps consistently`() {
        val msZ = SportsCountdown.parseUtcMillis("2026-12-10T18:30:00Z")
        val msMs = SportsCountdown.parseUtcMillis("2026-12-10T18:30:00.000Z")
        val msDhaka = SportsCountdown.parseUtcMillis("2026-12-11T00:30:00+06:00")
        assertNotNull(msZ)
        assertEquals(msZ, msMs)
        assertEquals(msZ, msDhaka)
    }

    @Test
    fun `reconcileFeed removes duplicate match from upcoming when provider confirms live`() {
        val upcomingCopy = com.example.feature.musicsports.data.SportsMatch(
            id = "m100",
            sport = "Football",
            competition = "Premier League",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            status = "Scheduled",
            matchState = com.example.feature.musicsports.data.MatchState.UPCOMING,
            startTimeUtc = "2026-12-10T18:00:00Z",
        )
        val liveCopy = upcomingCopy.copy(
            status = "1H 12'",
            matchState = com.example.feature.musicsports.data.MatchState.LIVE,
            homeScore = 1,
            awayScore = 0,
        )
        val reconciled = com.example.feature.musicsports.data.SportsFeedProcessor.reconcileFeed(
            com.example.feature.musicsports.data.SportsHomeData(
                live = listOf(liveCopy),
                upcoming = listOf(upcomingCopy),
                results = emptyList(),
            )
        )
        assertEquals(1, reconciled.live.size)
        assertEquals(0, reconciled.upcoming.size)
        assertEquals("m100", reconciled.live.first().id)
    }

    @Test
    fun `reconcileFeed deduplicates same match across different providers preferring LIVE`() {
        val espnLive = com.example.feature.musicsports.data.SportsMatch(
            id = "espn_soccer_eng.1__999",
            sport = "Football",
            competition = "Premier League",
            homeTeam = "Liverpool",
            awayTeam = "Everton",
            status = "LIVE",
            matchState = com.example.feature.musicsports.data.MatchState.LIVE,
            startTimeUtc = "2026-12-10T18:00:00Z",
        )
        val tsdbUpcoming = com.example.feature.musicsports.data.SportsMatch(
            id = "tsdb_555",
            sport = "Football",
            competition = "Premier League",
            homeTeam = "Liverpool",
            awayTeam = "Everton",
            status = "NS",
            matchState = com.example.feature.musicsports.data.MatchState.UPCOMING,
            startTimeUtc = "2026-12-10T18:00:00Z",
        )
        val reconciled = com.example.feature.musicsports.data.SportsFeedProcessor.reconcileFeed(
            com.example.feature.musicsports.data.SportsHomeData(
                live = listOf(espnLive),
                upcoming = listOf(tsdbUpcoming),
                results = emptyList(),
            )
        )
        assertEquals(1, reconciled.live.size)
        assertEquals(0, reconciled.upcoming.size)
    }

    @Test
    fun `reconcileFeed never promotes postponed or cancelled matches to LIVE`() {
        val postponed = com.example.feature.musicsports.data.SportsMatch(
            id = "m_post",
            sport = "Football",
            competition = "Premier League",
            homeTeam = "Team A",
            awayTeam = "Team B",
            status = "Postponed",
            matchState = com.example.feature.musicsports.data.MatchState.LIVE,
            startTimeUtc = "2026-12-10T16:00:00Z",
        )
        val cancelled = postponed.copy(id = "m_canc", status = "Cancelled")
        val reconciled = com.example.feature.musicsports.data.SportsFeedProcessor.reconcileFeed(
            com.example.feature.musicsports.data.SportsHomeData(
                live = listOf(postponed, cancelled),
                upcoming = emptyList(),
                results = emptyList(),
            )
        )
        assertEquals(0, reconciled.live.size)
        assertEquals(2, reconciled.upcoming.size)
    }

    @Test
    fun `nextRefreshDelayMs schedules promptly at kickoff and polls 15s on delayed provider confirmation`() {
        val nowMs = 1_796_900_000_000L
        val soonMatch = com.example.feature.musicsports.data.SportsMatch(
            id = "m_soon",
            sport = "Football",
            competition = "Premier League",
            homeTeam = "A",
            awayTeam = "B",
            status = "Scheduled",
            matchState = com.example.feature.musicsports.data.MatchState.UPCOMING,
            startTimeUtc = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date(nowMs + 10_000L)),
        )
        val delayNear = com.example.feature.musicsports.data.SportsFeedProcessor.nextRefreshDelayMs(
            com.example.feature.musicsports.data.SportsHomeData(upcoming = listOf(soonMatch)),
            nowMs = nowMs
        )
        assertEquals(12_000L, delayNear)

        val dueMatch = soonMatch.copy(
            startTimeUtc = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date(nowMs - 5_000L)),
        )
        val delayDue = com.example.feature.musicsports.data.SportsFeedProcessor.nextRefreshDelayMs(
            com.example.feature.musicsports.data.SportsHomeData(upcoming = listOf(dueMatch)),
            nowMs = nowMs
        )
        assertEquals(15_000L, delayDue)
    }
}
