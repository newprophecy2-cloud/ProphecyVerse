package com.example.feature.musicsports.notifications

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CountdownParts(
    val days: Long,
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
    val isStarted: Boolean,
) {
    fun formatted(): String {
        if (isStarted) return "STARTED"
        return String.format(
            Locale.US,
            "%02d DAYS : %02d HOURS : %02d MINUTES : %02d SECONDS",
            days,
            hours,
            minutes,
            seconds
        )
    }
}

object SportsCountdown {
    private val utcFormats = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd",
    )

    fun parseUtcMillis(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        for (pattern in utcFormats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }.parse(clean)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }

    fun computeCountdown(kickoffUtc: String, nowMs: Long = System.currentTimeMillis()): CountdownParts? {
        val targetMs = parseUtcMillis(kickoffUtc) ?: return null
        val diff = targetMs - nowMs
        if (diff <= 0L) {
            return CountdownParts(0, 0, 0, 0, isStarted = true)
        }
        val totalSec = diff / 1000L
        val days = totalSec / 86400L
        val hours = (totalSec % 86400L) / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return CountdownParts(days, hours, minutes, seconds, isStarted = false)
    }

    fun formatLocalKickoff(rawUtc: String): String {
        val ms = parseUtcMillis(rawUtc) ?: return rawUtc.ifBlank { "TBD" }
        val tz = TimeZone.getDefault()
        return SimpleDateFormat("EEE, MMM dd • hh:mm a z", Locale.getDefault()).apply {
            timeZone = tz
        }.format(Date(ms))
    }
}
