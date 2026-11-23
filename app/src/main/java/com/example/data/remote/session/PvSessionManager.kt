package com.example.data.remote.session

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Centralized in-memory session manager for the Prophecy Verse V3 backend.
 * Captures `session_id` from Home and Search responses, tracks per-resource session
 * bindings (`anime_id`, `season_id`, `episode_id`) so concurrent searches or Home/Search
 * switching never clobber active resource sessions, and attaches `X-PV-Session`
 * strictly to V3 backend requests. Never logs or persists raw session tokens.
 */
object PvSessionManager {
    const val HEADER_NAME: String = "X-PV-Session"
    private const val MAX_RESOURCE_BINDINGS = 2048

    private val activeSessionId = AtomicReference<String?>(null)
    private val resourceSessions = ConcurrentHashMap<String, String>()

    fun currentSessionId(): String? = activeSessionId.get()

    fun updateSessionId(sessionId: String?, allowOverwriteIfActive: Boolean = true) {
        val clean = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (allowOverwriteIfActive) {
            activeSessionId.set(clean)
        } else {
            activeSessionId.compareAndSet(null, clean)
        }
    }

    fun bindSession(resourceId: String?, sessionId: String?) {
        val cleanRes = resourceId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val cleanSid = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (resourceSessions.size >= MAX_RESOURCE_BINDINGS && !resourceSessions.containsKey(cleanRes)) {
            val iterator = resourceSessions.keys.iterator()
            var removed = 0
            while (iterator.hasNext() && removed < 256) {
                iterator.next()
                iterator.remove()
                removed++
            }
        }
        resourceSessions[cleanRes] = cleanSid
    }

    fun bindResources(resourceIds: Iterable<String?>, sessionId: String?) {
        val cleanSid = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        for (id in resourceIds) {
            bindSession(id, cleanSid)
        }
    }

    fun sessionFor(resourceId: String?): String? {
        val clean = resourceId?.trim()?.takeIf { it.isNotEmpty() }
        if (clean != null) {
            resourceSessions[clean]?.let { return it }
            // Derive parent anime_id (NP-A-XXXXXX) from NP-S-XXXXXX-NNN or NP-E-XXXXXX-NNNN
            val derivedAnimeId = deriveParentAnimeId(clean)
            if (derivedAnimeId != null) {
                resourceSessions[derivedAnimeId]?.let { return it }
            }
        }
        return activeSessionId.get()
    }

    fun sessionForPath(encodedPath: String?): String? {
        val resourceId = extractResourceIdFromPath(encodedPath)
        return sessionFor(resourceId)
    }

    internal fun extractResourceIdFromPath(encodedPath: String?): String? {
        val path = encodedPath?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val segments = path.split('/').filter { it.isNotBlank() }
        // Expected patterns:
        // /api/v1/anime/{anime_id}
        // /api/v1/anime/{anime_id}/seasons
        // /api/v1/seasons/{season_id}/episodes
        // /api/v1/episodes/{episode_id}/sources
        // /api/v1/episodes/{episode_id}/resolve
        if (segments.size < 4 || segments[0] != "api" || segments[1] != "v1") return null
        val collection = segments[2]
        val id = segments[3]
        if (collection == "anime" && id.equals("search", ignoreCase = true)) return null
        return when (collection) {
            "anime", "seasons", "episodes" -> id
            else -> null
        }
    }

    private fun deriveParentAnimeId(resourceId: String): String? {
        val match = Regex("""^NP-[SE]-([A-Za-z0-9]+)-""").find(resourceId) ?: return null
        val hex = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        return "NP-A-$hex"
    }

    fun clearSession() {
        activeSessionId.set(null)
        resourceSessions.clear()
    }

    fun isSessionError(httpCode: Int, errorCode: String?): Boolean {
        if (httpCode == 401) return true
        return errorCode in setOf("SESSION_REQUIRED", "SESSION_INVALID", "SESSION_EXPIRED")
    }
}
