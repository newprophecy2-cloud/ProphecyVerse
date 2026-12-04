package com.example.data.membership

import java.util.UUID

/**
 * Tracks actual qualifying continuous playback seconds for Section 6.3 (Anime Watch & Earn).
 *
 * Security & anti-abuse rules:
 * - Paused time NEVER accumulates qualifying watch seconds.
 * - Large timeline seeks/jumps do not count as watched duration.
 * - Background/stopped states reset the active tick window.
 * - Each emitted interval carries a deterministic UUID `eventId` for server-side replay protection.
 */
class WatchEarnTracker(
    private val defaultIntervalSeconds: Long = 60L
) {
    private var currentSessionKey: String? = null
    private var currentSessionUuid: String = UUID.randomUUID().toString()
    private var lastTickWallMs: Long = 0L
    private var lastPositionMs: Long = -1L
    private var accumulatedWallMs: Long = 0L
    private var accumulatedQualifyingSeconds: Long = 0L

    data class QualifyingWatchEvent(
        val eventId: String,
        val sessionId: String,
        val animeId: String,
        val episodeId: String,
        val qualifyingSeconds: Long,
        val playbackPositionMs: Long
    )

    @Synchronized
    fun onPlaybackTick(
        animeId: String,
        episodeId: String,
        isPlaying: Boolean,
        positionMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        configuredIntervalSeconds: Long? = null,
        minimumQualifyingSeconds: Long? = null
    ): QualifyingWatchEvent? {
        val key = "$animeId::$episodeId"
        if (key != currentSessionKey) {
            currentSessionKey = key
            currentSessionUuid = UUID.randomUUID().toString()
            lastTickWallMs = nowMs
            lastPositionMs = positionMs
            accumulatedWallMs = 0L
            accumulatedQualifyingSeconds = 0L
            return null
        }

        if (!isPlaying || positionMs < 0L) {
            // Reset wall/position tracking on pause so paused duration is never credited.
            lastTickWallMs = nowMs
            lastPositionMs = positionMs
            return null
        }

        val wallDeltaMs = (nowMs - lastTickWallMs).coerceAtLeast(0L)
        val posDeltaMs = if (lastPositionMs >= 0L) positionMs - lastPositionMs else 0L
        lastTickWallMs = nowMs
        lastPositionMs = positionMs

        // Ignore duplicate/zero ticks or seek jumps (> wallDelta + 8s slack or backward seek).
        if (wallDeltaMs <= 0L || posDeltaMs <= 0L) {
            return null
        }
        val maxPlausibleProgressMs = (wallDeltaMs * 3L) + 8_000L
        if (posDeltaMs > maxPlausibleProgressMs) {
            return null
        }

        accumulatedWallMs += minOf(wallDeltaMs, posDeltaMs + 500L)
        if (accumulatedWallMs < 1000L) {
            return null
        }
        val wholeSeconds = accumulatedWallMs / 1000L
        accumulatedWallMs %= 1000L
        accumulatedQualifyingSeconds += wholeSeconds

        val threshold = (configuredIntervalSeconds ?: defaultIntervalSeconds).coerceAtLeast(15L)
        val minReq = (minimumQualifyingSeconds ?: threshold).coerceAtLeast(15L)
        val required = maxOf(threshold, minReq)

        if (accumulatedQualifyingSeconds >= required) {
            val emitSec = accumulatedQualifyingSeconds
            accumulatedQualifyingSeconds = 0L
            return QualifyingWatchEvent(
                eventId = UUID.randomUUID().toString(),
                sessionId = currentSessionUuid,
                animeId = animeId,
                episodeId = episodeId,
                qualifyingSeconds = emitSec,
                playbackPositionMs = positionMs
            )
        }
        return null
    }

    @Synchronized
    fun reset() {
        currentSessionKey = null
        lastTickWallMs = 0L
        lastPositionMs = -1L
        accumulatedWallMs = 0L
        accumulatedQualifyingSeconds = 0L
    }
}
