package com.example.feature.musicsports.data

import com.example.feature.musicsports.notifications.SportsCountdown

object SportsFeedProcessor {
    private val NON_LIVE_TOKENS = setOf(
        "POSTPONED", "PST", "PPD",
        "CANCELLED", "CANCELED", "CANC",
        "ABANDONED", "ABD",
        "SUSPENDED", "SUSP",
        "DELAYED", "INTERRUPTED", "INT"
    )

    private val LIVE_EXACT_TOKENS = setOf(
        "LIVE", "IN PLAY", "IN_PLAY", "IN PROGRESS", "IN_PROGRESS",
        "1H", "2H", "1T", "2T", "HT", "HALFTIME", "HALF TIME",
        "ET", "EXTRA TIME", "BT", "BREAK", "PEN", "P",
        "Q1", "Q2", "Q3", "Q4", "OT", "1ST", "2ND", "3RD", "4TH",
        "INNINGS", "PLAYING", "STARTED"
    )

    private val MINUTE_REGEX = Regex("^\\d+['’]?(\\+\\d+['’]?)?$")

    fun isPostponedOrCancelled(status: String): Boolean {
        val u = status.trim().uppercase()
        if (u.isEmpty()) return false
        return NON_LIVE_TOKENS.any { token -> u == token || u.contains(token) }
    }

    fun isProviderLiveStatus(status: String): Boolean {
        val u = status.trim().uppercase()
        if (u.isEmpty() || isPostponedOrCancelled(u)) return false
        if (u in LIVE_EXACT_TOKENS) return true
        if (u.contains("LIVE") || u.contains("IN PLAY") || u.contains("IN PROGRESS")) return true
        return MINUTE_REGEX.matches(u)
    }

    private fun dedupKey(m: SportsMatch): String {
        val datePart = m.startTimeUtc.trim().take(10)
        return "${m.sport.trim().lowercase()}|${m.homeTeam.trim().lowercase()}|${m.awayTeam.trim().lowercase()}|$datePart"
    }

    private fun statePriority(state: MatchState): Int = when (state) {
        MatchState.LIVE -> 3
        MatchState.FINISHED -> 2
        MatchState.UPCOMING -> 1
    }

    fun reconcileFeed(data: SportsHomeData): SportsHomeData {
        val byId = LinkedHashMap<String, SportsMatch>()
        val byTuple = LinkedHashMap<String, String>() // tuple -> winning id

        fun consider(raw: SportsMatch, forcedState: MatchState) {
            if (raw.id.isBlank()) return
            val effectiveState = when {
                isPostponedOrCancelled(raw.status) && forcedState == MatchState.LIVE -> MatchState.UPCOMING
                forcedState == MatchState.UPCOMING && isProviderLiveStatus(raw.status) -> MatchState.LIVE
                else -> forcedState
            }
            val candidate = if (raw.matchState == effectiveState) raw else raw.copy(matchState = effectiveState)

            val existingSameId = byId[candidate.id]
            if (existingSameId != null) {
                val candPrio = statePriority(candidate.matchState)
                val existPrio = statePriority(existingSameId.matchState)
                if (candPrio > existPrio || (candPrio == existPrio && candidate.hasLiveVideo && !existingSameId.hasLiveVideo)) {
                    byId[candidate.id] = candidate
                }
                return
            }

            val tuple = dedupKey(candidate)
            val existingTupleId = byTuple[tuple]
            if (existingTupleId != null) {
                val existing = byId[existingTupleId]
                if (existing != null) {
                    val candPrio = statePriority(candidate.matchState)
                    val existPrio = statePriority(existing.matchState)
                    if (candPrio > existPrio || (candPrio == existPrio && candidate.hasLiveVideo && !existing.hasLiveVideo)) {
                        byId.remove(existingTupleId)
                        byId[candidate.id] = candidate
                        byTuple[tuple] = candidate.id
                    }
                    return
                }
            }

            byId[candidate.id] = candidate
            byTuple[tuple] = candidate.id
        }

        // Process in priority order: LIVE -> FINISHED -> UPCOMING
        data.live.forEach { consider(it, MatchState.LIVE) }
        data.results.forEach { consider(it, MatchState.FINISHED) }
        data.upcoming.forEach { consider(it, MatchState.UPCOMING) }

        val all = byId.values.toList()
        return SportsHomeData(
            supportedSports = data.supportedSports,
            live = all.filter { it.matchState == MatchState.LIVE },
            upcoming = all.filter { it.matchState == MatchState.UPCOMING },
            results = all.filter { it.matchState == MatchState.FINISHED },
        )
    }

    /**
     * Computes the next appropriate refresh interval:
     * - If an upcoming match has reached or passed kickoff (within 4 hours) and isn't postponed/cancelled:
     *   refresh in 15s to pick up provider LIVE confirmation promptly without spamming.
     * - If an upcoming match kicks off within 30 minutes: wake up right after kickoff (+2s, capped at 60s).
     * - If live matches are active: refresh every 30s.
     * - Otherwise: refresh every 120s.
     */
    fun nextRefreshDelayMs(data: SportsHomeData, nowMs: Long = System.currentTimeMillis()): Long {
        var soonestFutureDiffMs = Long.MAX_VALUE
        var hasDueKickoff = false

        for (m in data.upcoming) {
            if (isPostponedOrCancelled(m.status)) continue
            val startMs = SportsCountdown.parseUtcMillis(m.startTimeUtc) ?: continue
            val diff = startMs - nowMs
            if (diff <= 0L) {
                // Kickoff reached or passed within last 4 hours: waiting for provider LIVE confirmation
                if (diff > -4L * 3600L * 1000L) {
                    hasDueKickoff = true
                }
            } else if (diff < soonestFutureDiffMs) {
                soonestFutureDiffMs = diff
            }
        }

        if (hasDueKickoff) {
            return 15_000L
        }
        if (soonestFutureDiffMs <= 30L * 60L * 1000L) {
            return (soonestFutureDiffMs + 2_000L).coerceIn(2_000L, 60_000L)
        }
        if (data.live.isNotEmpty()) {
            return 30_000L
        }
        return 120_000L
    }
}
