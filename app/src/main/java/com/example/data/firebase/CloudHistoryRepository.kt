package com.example.data.firebase

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.data.cloudflare.CloudflareApiClient
import com.example.data.local.AppDatabase
import com.example.data.local.PlaybackHistory
import com.example.data.local.WatchlistEntry
import com.example.data.repository.AnimeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class CloudHistoryRepository private constructor(private val context: Context) {
    private val database: AppDatabase by lazy { AppDatabase.getInstance(context) }
    private val animeRepository: AnimeRepository by lazy { AnimeRepository.getInstance(context) }
    private val tombstonePrefs by lazy {
        context.getSharedPreferences("pv_history_tombstones", Context.MODE_PRIVATE)
    }
    private val scope = CoroutineScope(Dispatchers.IO)
    private val pullMutex = Mutex()
    private val lastCloudSyncByMedia = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Long, Long>>()

    @Volatile
    private var lastPullAtMs: Long = 0L

    private fun ownerTombstoneKey(): String =
        "tombstones_${CloudflareApiClient.currentOwnerId(context)}"

    private fun ownerPendingDeletesKey(): String =
        "pending_deletes_${CloudflareApiClient.currentOwnerId(context)}"

    private fun recordLocalTombstone(mediaId: String?, clearAll: Boolean, deletedAtMs: Long) {
        val tKey = ownerTombstoneKey()
        val pKey = ownerPendingDeletesKey()
        val obj = runCatching {
            JSONObject(tombstonePrefs.getString(tKey, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        if (clearAll) {
            obj.put("__ALL__", deletedAtMs)
        } else if (!mediaId.isNullOrBlank()) {
            obj.put(mediaId, deletedAtMs)
        }
        val queue = runCatching {
            org.json.JSONArray(tombstonePrefs.getString(pKey, "[]") ?: "[]")
        }.getOrElse { org.json.JSONArray() }
        queue.put(
            JSONObject().apply {
                if (clearAll) put("all", true) else put("mediaId", mediaId)
                put("deletedAt", deletedAtMs)
            }
        )
        tombstonePrefs.edit()
            .putString(tKey, obj.toString())
            .putString(pKey, queue.toString())
            .apply()
    }

    private fun clearLocalTombstone(mediaId: String) {
        val tKey = ownerTombstoneKey()
        val obj = runCatching {
            JSONObject(tombstonePrefs.getString(tKey, "{}") ?: "{}")
        }.getOrElse { return }
        if (obj.has(mediaId)) {
            obj.remove(mediaId)
            tombstonePrefs.edit().putString(tKey, obj.toString()).apply()
        }
    }

    private fun isTombstoned(mediaId: String, itemUpdatedAtMs: Long): Boolean {
        val tKey = ownerTombstoneKey()
        val obj = runCatching {
            JSONObject(tombstonePrefs.getString(tKey, "{}") ?: "{}")
        }.getOrElse { return false }
        val allAt = obj.optLong("__ALL__", 0L)
        if (allAt > 0L && allAt >= itemUpdatedAtMs) return true
        val itemAt = obj.optLong(mediaId, 0L)
        return itemAt > 0L && itemAt >= itemUpdatedAtMs
    }

    suspend fun flushPendingDeletes() {
        val pKey = ownerPendingDeletesKey()
        val raw = tombstonePrefs.getString(pKey, "[]") ?: "[]"
        val queue = runCatching { org.json.JSONArray(raw) }.getOrElse { return }
        if (queue.length() == 0) return

        val remaining = org.json.JSONArray()
        for (i in 0 until queue.length()) {
            val op = queue.optJSONObject(i) ?: continue
            val isAll = op.optBoolean("all", false)
            val mediaId = op.optString("mediaId")
            val res = if (isAll) {
                CloudflareApiClient.delete(context, "/v1/history?all=1")
            } else if (mediaId.isNotBlank()) {
                val enc = java.net.URLEncoder.encode(mediaId, "UTF-8")
                CloudflareApiClient.delete(context, "/v1/history?mediaId=$enc")
            } else {
                continue
            }
            if (!res.optBoolean("ok", false)) {
                remaining.put(op)
            }
        }
        tombstonePrefs.edit().putString(pKey, remaining.toString()).apply()
    }

    fun deleteHistoryForContent(animeId: String) {
        scope.launch {
            val now = System.currentTimeMillis()
            val ownerId = CloudflareApiClient.currentOwnerId(context)
            val canonicalId = runCatching { animeRepository.resolveCanonicalRoute(animeId).animeId }.getOrDefault(animeId)
            recordLocalTombstone(canonicalId, clearAll = false, deletedAtMs = now)
            runCatching { database.playbackHistoryDao().deleteHistoryForAnimeAndOwner(ownerId, canonicalId) }
            flushPendingDeletes()
        }
    }

    fun clearAllHistory() {
        scope.launch {
            val now = System.currentTimeMillis()
            val ownerId = CloudflareApiClient.currentOwnerId(context)
            recordLocalTombstone(mediaId = null, clearAll = true, deletedAtMs = now)
            runCatching { database.playbackHistoryDao().clearAllHistoryForOwner(ownerId) }
            flushPendingDeletes()
        }
    }

    fun syncPlaybackProgress(
        animeId: String,
        episodeId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String?,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
        animeTitle: String? = null,
        posterUrl: String? = null,
        mediaType: String? = null
    ) {
        scope.launch {
            try {
                val ownerId = CloudflareApiClient.currentOwnerId(context)
                val canonicalId = animeRepository.resolveCanonicalRoute(animeId).animeId
                val canonicalHistoryId = "history_${ownerId}_$canonicalId"
                val now = System.currentTimeMillis()
                val anime = database.animeDao().getAnimeById(canonicalId)
                var resolvedTitle = animeTitle?.takeIf { it.isNotBlank() }
                var resolvedPoster = posterUrl?.takeIf { it.isNotBlank() }

                database.withTransaction {
                    val dao = database.playbackHistoryDao()
                    val local = dao.getHistoryForEpisode(canonicalId, episodeId)
                    resolvedTitle = resolvedTitle ?: local?.animeTitle ?: anime?.preferredTitle ?: anime?.titleEnglish ?: ""
                    resolvedPoster = resolvedPoster ?: local?.posterUrl ?: anime?.posterUrl
                    val resolvedType = mediaType?.takeIf { it.isNotBlank() } ?: local?.mediaType ?: anime?.format ?: "TV"
                    dao.upsertHistory(
                        PlaybackHistory(
                            id = canonicalHistoryId,
                            animeId = canonicalId,
                            episodeId = episodeId,
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                            episodeTitle = episodeTitle ?: local?.episodeTitle,
                            animeTitle = resolvedTitle,
                            posterUrl = resolvedPoster,
                            mediaType = resolvedType,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            completed = completed || (local?.completed == true),
                            lastPlayedAt = now,
                            ownerId = ownerId
                        )
                    )
                }

                // Active watch clears any previous deletion tombstone for this title
                clearLocalTombstone(canonicalId)
                val prevSync = lastCloudSyncByMedia[canonicalId]
                if (!completed && prevSync != null && prevSync.first == episodeId &&
                    kotlin.math.abs(positionMs - prevSync.second) < 10_000L &&
                    (now - prevSync.third) < 20_000L
                ) {
                    return@launch
                }
                lastCloudSyncByMedia[canonicalId] = Triple(episodeId, positionMs, now)

                val watchedCount = runCatching {
                    database.playbackHistoryDao().getAllHistoryForAnime(canonicalId).distinctBy { it.episodeId }.size
                }.getOrDefault(1).coerceAtLeast(1)

                // Always persist to Cloudflare D1 (even in Guest mode)
                val body = JSONObject().apply {
                    put("mediaId", canonicalId)
                    put("episodeId", episodeId)
                    put("seasonNumber", seasonNumber)
                    put("episodeNumber", episodeNumber)
                    put("mediaTitle", resolvedTitle.orEmpty())
                    if (!resolvedPoster.isNullOrBlank()) put("posterUrl", resolvedPoster)
                    put("positionMs", positionMs)
                    put("durationMs", durationMs)
                    put("completed", completed)
                    put("contentType", (mediaType ?: anime?.format ?: "ANIME").uppercase())
                    put("totalWatchedEpisodes", watchedCount)
                    put("updatedAt", now)
                }
                CloudflareApiClient.post(context, "/v1/history", body)
            } catch (e: Exception) {
                Log.w(TAG, "syncPlaybackProgress failed: ${e.message}")
            }
        }
    }

    fun syncWatchlistStatus(animeId: String, status: String, isFavorite: Boolean) {
        scope.launch {
            try {
                val canonicalId = animeRepository.resolveCanonicalRoute(animeId).animeId
                val anime = database.animeDao().getAnimeById(canonicalId)
                val now = System.currentTimeMillis()
                database.watchlistDao().upsertWatchlistEntry(
                    WatchlistEntry(
                        animeId = canonicalId,
                        status = status,
                        isFavorite = isFavorite,
                        updatedAt = now
                    )
                )
                val body = JSONObject().apply {
                    put("mediaId", canonicalId)
                    put("title", anime?.preferredTitle ?: anime?.titleEnglish ?: canonicalId)
                    if (!anime?.posterUrl.isNullOrBlank()) put("posterUrl", anime?.posterUrl)
                    put("format", anime?.format ?: "TV")
                }
                CloudflareApiClient.post(context, "/v1/watchlist", body)
            } catch (e: Exception) {
                Log.w(TAG, "syncWatchlistStatus failed: ${e.message}")
            }
        }
    }

    fun deleteWatchlistStatus(animeId: String) {
        scope.launch {
            try {
                val canonicalId = animeRepository.resolveCanonicalRoute(animeId).animeId
                database.watchlistDao().deleteWatchlistEntry(canonicalId)
                CloudflareApiClient.delete(
                    context,
                    "/v1/watchlist?mediaId=${java.net.URLEncoder.encode(canonicalId, "UTF-8")}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "deleteWatchlistStatus failed: ${e.message}")
            }
        }
    }

    suspend fun pullCloudHistoryAndWatchlist(force: Boolean = false): Boolean = pullMutex.withLock {
        val now = System.currentTimeMillis()
        if (!force && (now - lastPullAtMs) < 30_000L) return@withLock true
        return@withLock try {
            val ownerId = CloudflareApiClient.currentOwnerId(context)
            val tKey = ownerTombstoneKey()
            flushPendingDeletes()
            val histRes = CloudflareApiClient.get(context, "/v1/history")
            val wlRes = CloudflareApiClient.get(context, "/v1/watchlist")

            // Apply server-side tombstones locally so deletions on another device propagate cleanly
            val deletedArr = histRes.optJSONArray("deletedItems")
            if (deletedArr != null) {
                val dao = database.playbackHistoryDao()
                val tombObj = runCatching {
                    JSONObject(tombstonePrefs.getString(tKey, "{}") ?: "{}")
                }.getOrElse { JSONObject() }
                for (i in 0 until deletedArr.length()) {
                    val d = deletedArr.optJSONObject(i) ?: continue
                    val mediaId = d.optString("media_id").takeIf { it.isNotBlank() } ?: continue
                    val deletedAt = d.optLong("deleted_at", now)
                    val prev = tombObj.optLong(mediaId, 0L)
                    if (deletedAt > prev) tombObj.put(mediaId, deletedAt)
                    val localRows = dao.getAllHistoryForAnime(mediaId).filter { it.ownerId == ownerId }
                    val newestLocal = localRows.maxOfOrNull { it.lastPlayedAt } ?: 0L
                    if (deletedAt >= newestLocal) {
                        dao.deleteHistoryForAnimeAndOwner(ownerId, mediaId)
                    }
                }
                tombstonePrefs.edit().putString(tKey, tombObj.toString()).apply()
            }

            val histArr = histRes.optJSONArray("items")
            if (histArr != null) {
                val dao = database.playbackHistoryDao()
                database.withTransaction {
                    for (i in 0 until histArr.length()) {
                        val h = histArr.optJSONObject(i) ?: continue
                        val mediaId = h.optString("media_id").takeIf { it.isNotBlank() } ?: continue
                        val epId = h.optString("episode_id").takeIf { it.isNotBlank() } ?: continue
                        val updatedAt = h.optLong("updated_at", now)
                        if (isTombstoned(mediaId, updatedAt)) continue
                        val existing = dao.getHistoryForEpisode(mediaId, epId)
                        if (existing == null || existing.ownerId != ownerId || updatedAt > existing.lastPlayedAt) {
                            dao.upsertHistory(
                                PlaybackHistory(
                                    id = "history_${ownerId}_$mediaId",
                                    animeId = mediaId,
                                    episodeId = epId,
                                    seasonNumber = h.optInt("season_number", 1),
                                    episodeNumber = h.optInt("episode_number", 1),
                                    episodeTitle = existing?.episodeTitle,
                                    animeTitle = h.optString("media_title").takeIf { it.isNotBlank() } ?: existing?.animeTitle,
                                    posterUrl = h.optString("poster_url").takeIf { it.isNotBlank() && it != "null" } ?: existing?.posterUrl,
                                    mediaType = h.optString("content_type").takeIf { it.isNotBlank() && it != "null" } ?: existing?.mediaType ?: "TV",
                                    positionMs = h.optLong("position_ms", 0L),
                                    durationMs = h.optLong("duration_ms", 0L),
                                    completed = h.optInt("completed", 0) == 1,
                                    lastPlayedAt = updatedAt,
                                    ownerId = ownerId
                                )
                            )
                        }
                    }
                }
            }
            val wlArr = wlRes.optJSONArray("items")
            if (wlArr != null) {
                val wlDao = database.watchlistDao()
                for (i in 0 until wlArr.length()) {
                    val w = wlArr.optJSONObject(i) ?: continue
                    val mediaId = w.optString("media_id").takeIf { it.isNotBlank() } ?: continue
                    val addedAt = w.optLong("added_at", now)
                    wlDao.upsertWatchlistEntry(
                        WatchlistEntry(
                            animeId = mediaId,
                            status = "PLAN_TO_WATCH",
                            isFavorite = false,
                            updatedAt = addedAt,
                            ownerId = ownerId
                        )
                    )
                }
            }
            lastPullAtMs = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.w(TAG, "pullCloudHistoryAndWatchlist failed: ${e.message}")
            false
        }
    }

    companion object {
        private const val TAG = "CloudHistoryRepository"

        @Volatile
        private var instance: CloudHistoryRepository? = null

        fun getInstance(context: Context): CloudHistoryRepository {
            return instance ?: synchronized(this) {
                instance ?: CloudHistoryRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
