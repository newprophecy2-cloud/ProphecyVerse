package com.example

import com.example.data.firebase.VersionCheckState
import com.example.data.firebase.VersionConfigParseResult
import com.example.data.firebase.VersionControlManager
import com.example.data.firebase.parseVersionControlConfig
import com.example.data.membership.WatchMilestoneItem
import com.example.player.PlayerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MajorUpdateFixesTest {

    @Test
    fun `watch to earn next eligible package resets cycle progress to 0 percent after previous completion`() {
        val prevReqSec = 600L // 10 min completed
        val nextReqSec = 1800L // 30 min target
        val cycleTarget = (nextReqSec - prevReqSec).coerceAtLeast(60L)
        val watchedAtBoundary = 600L
        val cycleWatched = (watchedAtBoundary - prevReqSec).coerceIn(0L, cycleTarget)
        val pct = ((cycleWatched * 100L) / cycleTarget).toInt().coerceIn(0, 99)

        val nextPackage = WatchMilestoneItem(
            id = "wr_30m",
            title = "Watch 30 Minutes",
            requiredMinutes = 30,
            rewardPv = 60,
            tierBonusPct = 10,
            rewardType = "PV",
            claimed = false,
            unlocked = false,
            claimable = false,
            cycleStartSeconds = prevReqSec,
            cycleTargetSeconds = cycleTarget,
            cycleWatchedSeconds = cycleWatched,
            progressPct = pct
        )

        assertEquals(0, nextPackage.progressPct)
        assertEquals(1200L, nextPackage.cycleTargetSeconds)
    }

    @Test
    fun `update popup parses telegram website and versionCode comparison`() {
        val raw = mapOf(
            "popup_enabled" to true,
            "force_update" to false,
            "package_name" to "com.prophecy.verse",
            "latest_version_code" to 10,
            "min_supported_version_code" to 5,
            "latest_version_name" to "2.0.0",
            "apk_url" to "https://cdn.prophecyverse.tech/apk/ProphecyVerse-v2.0.0.apk",
            "telegram_url" to "https://t.me/prophecyverse",
            "website_url" to "https://prophecyverse.tech"
        )
        val parsed = parseVersionControlConfig(raw, expectedPackageName = "com.prophecy.verse", currentVersionCode = 6)
        assertTrue(parsed is VersionConfigParseResult.Valid)
        val cfg = (parsed as VersionConfigParseResult.Valid).config
        assertEquals(3, cfg.downloads.size)
        assertTrue(cfg.downloads.any { it.id == "telegram" && it.url == "https://t.me/prophecyverse" })
        assertTrue(cfg.downloads.any { it.id == "website" && it.url == "https://prophecyverse.tech" })

        val state = VersionControlManager.evaluateVersionState(currentCode = 6, config = cfg)
        assertTrue(state is VersionCheckState.OptionalUpdate)
    }

    @Test
    fun `player audio language mapper handles hindi english japanese and fallback`() {
        assertEquals("Hindi", PlayerManager.getDisplayLanguage("hin"))
        assertEquals("English", PlayerManager.getDisplayLanguage("eng"))
        assertEquals("Japanese", PlayerManager.getDisplayLanguage("jpn"))
        assertEquals("Original", PlayerManager.getDisplayLanguage("und", "Original"))
        assertEquals("Audio", PlayerManager.getDisplayLanguage(null, null))
    }
}
