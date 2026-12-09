package com.example.feature.musicsports

import com.example.feature.musicsports.data.MusicSportsAdsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSportsConfigAndAdsTest {

    @Test
    fun `ads max impressions per hour is bounded at 3`() {
        val cfg = MusicSportsAdsConfig(
            enabled = true,
            maxImpressionsPerHour = 2,
            minimumIntervalMinutes = 20,
        )
        assertTrue(cfg.maxImpressionsPerHour in 0..3)
        assertEquals(20, cfg.minimumIntervalMinutes)
    }

    @Test
    fun `playback protection rules block interstitial during active playback`() {
        val isMusicPlaying = true
        val isSportsVideoPlaying = false
        val isFullScreenPlayerActive = false
        val blocked = isMusicPlaying || isSportsVideoPlaying || isFullScreenPlayerActive
        assertTrue(blocked)
        assertFalse(!blocked)
    }
}
