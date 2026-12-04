package com.example.data.membership

import android.content.Context
import android.os.SystemClock
import com.example.data.cloudflare.CloudflareApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WatchMilestoneItem(
    val id: String,
    val title: String,
    val requiredMinutes: Int,
    val rewardPv: Int,
    val tierBonusPct: Int,
    val rewardType: String,
    val sortOrder: Int = 0,
    val configVersion: Int = 1,
    val claimDeadlineMs: Long? = null,
    val expired: Boolean = false,
    val status: String = "UPCOMING",
    val claimed: Boolean,
    val unlocked: Boolean,
    val claimable: Boolean
)

data class WatchMilestoneState(
    val enabled: Boolean = true,
    val mode: String = "PROGRESSIVE",
    val watchedSecondsToday: Long = 0L,
    val serverClockOffsetMs: Long = 0L,
    val rewards: List<WatchMilestoneItem> = emptyList(),
    val loading: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null
)

/**
 * Tracks active playback time using monotonic [SystemClock.elapsedRealtime].
 * Accumulates ONLY while video is actively playing (stops on pause, buffering, background, or close).
 * Persists locally in SharedPreferences and syncs to D1 only at >= 60s checkpoints.
 */
class WatchTimeTracker private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy {
        context.getSharedPreferences("pv_watch_time_tracker", Context.MODE_PRIVATE)
    }

    private val _state = MutableStateFlow(WatchMilestoneState(watchedSecondsToday = loadTodaySeconds()))
    val state: StateFlow<WatchMilestoneState> = _state.asStateFlow()

    @Volatile
    private var activeStartElapsedMs: Long? = null

    private fun currentDayKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("Asia/Dhaka")
        return fmt.format(Date())
    }

    private fun loadTodaySeconds(): Long {
        val today = currentDayKey()
        val storedDay = prefs.getString("day_key", "")
        return if (storedDay == today) prefs.getLong("watched_seconds", 0L) else 0L
    }

    private fun loadUnsyncedSeconds(): Long {
        val today = currentDayKey()
        val storedDay = prefs.getString("day_key", "")
        return if (storedDay == today) prefs.getLong("unsynced_seconds", 0L) else 0L
    }

    private fun persistSeconds(totalSec: Long, unsyncedSec: Long) {
        prefs.edit()
            .putString("day_key", currentDayKey())
            .putLong("watched_seconds", totalSec)
            .putLong("unsynced_seconds", unsyncedSec)
            .apply()
        _state.value = _state.value.copy(watchedSecondsToday = totalSec)
    }

    /**
     * Call whenever ExoPlayer's `isPlaying` changes (true only when actively rendering frames, false on pause/buffering/stop).
     */
    @Synchronized
    fun onPlayingChanged(isPlaying: Boolean) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (isPlaying) {
            if (activeStartElapsedMs == null) {
                activeStartElapsedMs = nowElapsed
            }
        } else {
            flushElapsedLocked(nowElapsed, forceSync = false)
            activeStartElapsedMs = null
        }
    }

    /**
     * Call periodically (e.g. every 15s during playback) or on player exit (`forceSync = true`).
     */
    @Synchronized
    fun tickOrFlush(isCurrentlyPlaying: Boolean, forceSync: Boolean = false) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (activeStartElapsedMs != null) {
            flushElapsedLocked(nowElapsed, forceSync = forceSync)
            activeStartElapsedMs = if (isCurrentlyPlaying) nowElapsed else null
        } else if (isCurrentlyPlaying) {
            activeStartElapsedMs = nowElapsed
        } else if (forceSync) {
            maybeSyncCheckpoint(forceSync = true)
        }
    }

    private fun flushElapsedLocked(nowElapsed: Long, forceSync: Boolean) {
        val started = activeStartElapsedMs ?: return
        val deltaSec = ((nowElapsed - started) / 1000L).coerceIn(0L, 120L)
        if (deltaSec <= 0L) {
            if (forceSync) maybeSyncCheckpoint(forceSync = true)
            return
        }
        val prevTotal = loadTodaySeconds()
        val prevUnsynced = loadUnsyncedSeconds()
        val nextTotal = prevTotal + deltaSec
        val nextUnsynced = prevUnsynced + deltaSec
        persistSeconds(nextTotal, nextUnsynced)
        activeStartElapsedMs = nowElapsed
        if (nextUnsynced >= 60L || (forceSync && nextUnsynced >= 10L)) {
            maybeSyncCheckpoint(forceSync)
        }
    }

    private fun maybeSyncCheckpoint(forceSync: Boolean) {
        val unsynced = loadUnsyncedSeconds()
        val total = loadTodaySeconds()
        if (unsynced < 60L && !(forceSync && unsynced >= 10L)) return

        scope.launch {
            val res = CloudflareApiClient.post(
                context,
                "/v1/rewards/watch/checkpoint",
                JSONObject().apply {
                    put("deltaSeconds", unsynced)
                    put("totalTodaySeconds", total)
                    put("dayKey", currentDayKey())
                }
            )
            if (res.optBoolean("ok", false)) {
                val serverWatched = res.optLong("watchedSeconds", total).coerceAtLeast(total)
                persistSeconds(serverWatched, 0L)
                refreshMilestones()
            }
        }
    }

    fun refreshMilestones() {
        scope.launch {
            _state.value = _state.value.copy(loading = true, errorMessage = null)
            val res = CloudflareApiClient.get(context, "/v1/rewards/watch/status")
            if (!res.optBoolean("ok", false)) {
                _state.value = _state.value.copy(
                    loading = false,
                    errorMessage = res.optString("error").takeIf { it.isNotBlank() } ?: "Unable to load packages."
                )
                return@launch
            }
            val serverSeconds = res.optLong("watchedSeconds", 0L)
            val mergedSeconds = maxOf(serverSeconds, loadTodaySeconds())
            if (mergedSeconds > loadTodaySeconds()) {
                persistSeconds(mergedSeconds, loadUnsyncedSeconds())
            }
            val serverNowMs = res.optLong("serverNowMs", System.currentTimeMillis())
            val offsetMs = serverNowMs - System.currentTimeMillis()
            val arr = res.optJSONArray("rewards")
            val items = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val reqMin = o.optInt("requiredMinutes", 10)
                        val claimed = o.optBoolean("claimed", false)
                        val unlocked = o.optBoolean("unlocked", false) || mergedSeconds >= reqMin * 60L
                        val deadline = if (o.has("claimDeadlineMs") && !o.isNull("claimDeadlineMs")) o.optLong("claimDeadlineMs") else null
                        val expired = o.optBoolean("expired", false) || (!claimed && deadline != null && serverNowMs > deadline)
                        val claimable = o.optBoolean("claimable", unlocked && !claimed && !expired)
                        val status = o.optString("status").takeIf { it.isNotBlank() } ?: when {
                            claimed -> "CLAIMED"
                            expired -> "EXPIRED"
                            claimable -> "READY_TO_CLAIM"
                            mergedSeconds > 0L -> "IN_PROGRESS"
                            else -> "UPCOMING"
                        }
                        add(
                            WatchMilestoneItem(
                                id = o.optString("id"),
                                title = o.optString("title"),
                                requiredMinutes = reqMin,
                                rewardPv = o.optInt("rewardPv", 0),
                                tierBonusPct = o.optInt("tierBonusPct", 0),
                                rewardType = o.optString("rewardType", "PV"),
                                sortOrder = o.optInt("sortOrder", i),
                                configVersion = o.optInt("configVersion", 1),
                                claimDeadlineMs = deadline,
                                expired = expired,
                                status = status,
                                claimed = claimed,
                                unlocked = unlocked,
                                claimable = claimable
                            )
                        )
                    }
                }
            }
            _state.value = _state.value.copy(
                enabled = res.optBoolean("enabled", true),
                mode = res.optString("mode", "PROGRESSIVE"),
                watchedSecondsToday = mergedSeconds,
                serverClockOffsetMs = offsetMs,
                rewards = items,
                loading = false,
                message = null,
                errorMessage = null
            )
        }
    }

    fun claimMilestone(rewardId: String) {
        scope.launch {
            _state.value = _state.value.copy(loading = true, message = null)
            // Flush any local >=10s progress before claiming
            val unsynced = loadUnsyncedSeconds()
            if (unsynced > 0L) {
                CloudflareApiClient.post(
                    context,
                    "/v1/rewards/watch/checkpoint",
                    JSONObject().apply {
                        put("deltaSeconds", unsynced)
                        put("totalTodaySeconds", loadTodaySeconds())
                        put("dayKey", currentDayKey())
                    }
                )
                persistSeconds(loadTodaySeconds(), 0L)
            }

            val res = CloudflareApiClient.post(
                context,
                "/v1/rewards/watch/claim",
                JSONObject().put("rewardId", rewardId)
            )
            if (res.optBoolean("ok", false)) {
                val msg = res.optString("message", "Claimed!")
                MembershipRepository.getInstance(context).refreshAll(forceConfigRefresh = true)
                refreshMilestones()
                _state.value = _state.value.copy(loading = false, message = msg)
            } else {
                _state.value = _state.value.copy(
                    loading = false,
                    message = res.optString("error", "Unable to claim reward.")
                )
            }
        }
    }

    companion object {
        @Volatile
        private var instance: WatchTimeTracker? = null

        fun getInstance(context: Context): WatchTimeTracker =
            instance ?: synchronized(this) {
                instance ?: WatchTimeTracker(context.applicationContext).also { instance = it }
            }
    }
}
