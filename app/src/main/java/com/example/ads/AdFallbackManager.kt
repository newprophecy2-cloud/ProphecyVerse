package com.example.ads

import java.util.concurrent.ConcurrentHashMap

class AdFallbackManager {
    private val consecutiveFailures = ConcurrentHashMap<String, Int>()
    private val lastFailureAtMs = ConcurrentHashMap<String, Long>()

    fun shouldAllowRetry(placementId: String, maxAttempts: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val fails = consecutiveFailures[placementId] ?: 0
        if (fails <= 0) return true
        if (fails > maxAttempts) {
            val last = lastFailureAtMs[placementId] ?: 0L
            // Cool down for 60s after max retries before trying again
            if (nowMs - last < 60_000L) return false
            consecutiveFailures[placementId] = 0
            return true
        }
        val backoffMs = (1000L shl (fails - 1)).coerceAtMost(16_000L)
        val last = lastFailureAtMs[placementId] ?: 0L
        return (nowMs - last) >= backoffMs
    }

    fun recordSuccess(placementId: String) {
        consecutiveFailures.remove(placementId)
        lastFailureAtMs.remove(placementId)
    }

    fun recordFailure(placementId: String, nowMs: Long = System.currentTimeMillis()) {
        consecutiveFailures[placementId] = (consecutiveFailures[placementId] ?: 0) + 1
        lastFailureAtMs[placementId] = nowMs
    }
}
