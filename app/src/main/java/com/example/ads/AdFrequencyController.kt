package com.example.ads

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class AdFrequencyController(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pv_ad_freq", Context.MODE_PRIVATE)
    private val lastShownByPlacement = ConcurrentHashMap<String, Long>()
    @Volatile
    private var lastInterstitialShownAtMs: Long = 0L
    @Volatile
    private var lastAppOpenShownAtMs: Long = 0L

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun getDailyCount(key: String): Int {
        val fullKey = "${todayKey()}_$key"
        return prefs.getInt(fullKey, 0)
    }

    private fun incrementDailyCount(key: String) {
        val fullKey = "${todayKey()}_$key"
        prefs.edit().putInt(fullKey, getDailyCount(key) + 1).apply()
    }

    fun canShow(
        resolved: ResolvedAdRequest,
        globalConfig: AdGlobalConfig,
        rule: AdUserRule,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (resolved.placementId == AdPlacementRegistry.ADS_EARN) {
            // Watch-to-Earn daily limits & cooldowns are server-authoritative and independent of ordinary ad caps
            return true
        }
        if (rule.dailyAdCap > 0 && getDailyCount("global_total") >= rule.dailyAdCap) {
            return false
        }
        val effectiveCap = (resolved.frequencyCap * rule.frequencyMultiplier).toInt()
        if (resolved.frequencyCap > 0) {
            if (effectiveCap <= 0 || getDailyCount("p_${resolved.placementId}") >= effectiveCap) {
                return false
            }
        }
        if (resolved.cooldownSec > 0) {
            val last = lastShownByPlacement[resolved.placementId] ?: 0L
            if (last > 0L && nowMs - last < resolved.cooldownSec * 1000L) {
                return false
            }
        }
        if (resolved.format == AdFormat.INTERSTITIAL || resolved.format == AdFormat.REWARDED_INTERSTITIAL) {
            if (lastInterstitialShownAtMs > 0L &&
                nowMs - lastInterstitialShownAtMs < globalConfig.interstitialMinIntervalSec * 1000L
            ) {
                return false
            }
        }
        if (resolved.format == AdFormat.APP_OPEN) {
            if (globalConfig.appOpenDailyCap > 0 && getDailyCount("app_open") >= globalConfig.appOpenDailyCap) {
                return false
            }
            if (lastAppOpenShownAtMs > 0L &&
                nowMs - lastAppOpenShownAtMs < globalConfig.appOpenMinIntervalSec * 1000L
            ) {
                return false
            }
        }
        return true
    }

    fun recordShown(placementId: String, format: AdFormat, nowMs: Long = System.currentTimeMillis()) {
        lastShownByPlacement[placementId] = nowMs
        incrementDailyCount("global_total")
        incrementDailyCount("p_$placementId")
        if (format == AdFormat.INTERSTITIAL || format == AdFormat.REWARDED_INTERSTITIAL) {
            lastInterstitialShownAtMs = nowMs
        }
        if (format == AdFormat.APP_OPEN) {
            lastAppOpenShownAtMs = nowMs
            incrementDailyCount("app_open")
        }
    }
}
