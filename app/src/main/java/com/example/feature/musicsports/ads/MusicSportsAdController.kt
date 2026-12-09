package com.example.feature.musicsports.ads

import android.content.Context
import com.example.ads.AdAccountTier
import com.example.ads.GlobalAdManager
import com.example.feature.musicsports.data.MusicSportsAdsConfig

/**
 * Rolling 60-minute window ad frequency controller for Music & Sports (Unity Ads only).
 * Hard-capped at 3 impressions per hour; never interrupts active music or live sports video.
 */
class MusicSportsAdController(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("pv_ms_ad_freq", Context.MODE_PRIVATE)

    private fun loadImpressions(nowMs: Long): MutableList<Long> {
        val cutoff = nowMs - 3_600_000L
        val raw = prefs.getString("impressions_csv", "") ?: ""
        return raw.split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > cutoff }
            .toMutableList()
    }

    private fun saveImpressions(list: List<Long>) {
        prefs.edit().putString("impressions_csv", list.joinToString(",")).apply()
    }

    fun canShowBanner(
        cfg: MusicSportsAdsConfig,
        isMusicSection: Boolean,
        isFullScreenPlayerActive: Boolean,
    ): Boolean {
        val globalSnap = GlobalAdManager.getInstance(appContext).snapshot.value
        val tier = globalSnap.effectiveTier
        if (tier == AdAccountTier.PREMIUM || tier == AdAccountTier.NP_VIP) return false
        if (!globalSnap.config.globalEnabled || globalSnap.config.emergencyKillSwitch) return false
        if (!cfg.enabled || !cfg.bannerEnabled) return false
        if (isFullScreenPlayerActive) return false
        if (isMusicSection && !cfg.musicAdsEnabled) return false
        if (!isMusicSection && !cfg.sportsAdsEnabled) return false
        return true
    }

    fun canShowInterstitial(
        cfg: MusicSportsAdsConfig,
        isMusicSection: Boolean,
        isMusicPlaying: Boolean,
        isSportsVideoPlaying: Boolean,
        isFullScreenPlayerActive: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (isMusicPlaying || isSportsVideoPlaying || isFullScreenPlayerActive) return false
        if (!canShowBanner(cfg, isMusicSection, isFullScreenPlayerActive)) return false
        if (!cfg.interstitialEnabled) return false
        val maxPerHr = cfg.maxImpressionsPerHour.coerceIn(0, 3)
        if (maxPerHr <= 0) return false

        val recent = loadImpressions(nowMs)
        if (recent.size >= maxPerHr) return false
        val lastMs = recent.maxOrNull() ?: 0L
        val minIntervalMs = cfg.minimumIntervalMinutes.coerceAtLeast(1) * 60_000L
        if (lastMs > 0L && (nowMs - lastMs) < minIntervalMs) return false
        return true
    }

    fun recordConfirmedImpression(nowMs: Long = System.currentTimeMillis()) {
        val list = loadImpressions(nowMs)
        list.add(nowMs)
        saveImpressions(list)
    }

    fun recentImpressionCount(nowMs: Long = System.currentTimeMillis()): Int = loadImpressions(nowMs).size
}
