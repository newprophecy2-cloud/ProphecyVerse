package com.example.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps user-initiated downloads running while the app is
 * backgrounded, minimized, or the screen is locked.
 *
 * - Type: `dataSync` (correct type for user-initiated data transfer on Android 14+).
 * - Started from active-download entry points only (never from background boot).
 * - Shows one ongoing notification per service instance with aggregate progress
 *   and a Cancel action that cancels all active downloads.
 * - Holds a partial wake lock only while at least one download is active.
 * - Stops itself when no download is active.
 *
 * Honest limits: if the user force-stops the app or the OS kills the process,
 * downloads cannot continue — the partial file is preserved and the row is
 * reconciled to resumable PAUSED on next launch (see DownloadManager).
 * This service does not bypass battery-optimization policies.
 */
class DownloadForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        acquireWakeLock()
        observeJob = scope.launch {
            val videoManager = DownloadManager.getInstance(this@DownloadForegroundService)
            val musicManager = com.example.feature.musicsports.data.MusicDownloadManager.getInstance(this@DownloadForegroundService)
            kotlinx.coroutines.flow.combine(
                videoManager.liveProgressMap,
                musicManager.downloadStates
            ) { liveVideo, musicStates ->
                liveVideo to musicStates
            }.collectLatest { (liveVideo, musicStates) ->
                val activeVideo = liveVideo.values
                val activeMusic = musicStates.values.filter {
                    it.status == com.example.feature.musicsports.data.MusicDownloadStatus.DOWNLOADING
                }
                val hasVideoJobs = videoManager.hasActiveDownloads()
                val hasMusicJobs = musicManager.hasActiveDownloads()

                if (shouldStopService(activeVideo.isNotEmpty(), activeMusic.isNotEmpty(), hasVideoJobs, hasMusicJobs)) {
                    synchronized(stateLock) {
                        // Re-check inside lock before stopping so a concurrent startIfNeeded()
                        // cannot be dropped while the service is tearing down.
                        if (!videoManager.hasActiveDownloads() && !musicManager.hasActiveDownloads()) {
                            running = false
                            stopForegroundCompat()
                            stopSelf()
                        }
                    }
                    return@collectLatest
                }

                if (activeVideo.isNotEmpty()) {
                    val total = activeVideo.size
                    val doneCount = activeVideo.count { it.totalBytes > 0L && it.downloadedBytes >= it.totalBytes }
                    val overallPct = if (activeVideo.all { it.totalBytes > 0L }) {
                        val sumDl = activeVideo.sumOf { it.downloadedBytes }
                        val sumTotal = activeVideo.sumOf { it.totalBytes }
                        if (sumTotal > 0L) ((sumDl * 100L) / sumTotal).toInt().coerceIn(0, 99) else null
                    } else null
                    val fastest = activeVideo.maxOfOrNull { it.speedBytesPerSec } ?: 0L
                    val notification = buildNotification(
                        title = if (total == 1) "Downloading video…" else "Downloading $total videos…",
                        text = buildString {
                            overallPct?.let { append("$it%") }
                            if (fastest > 0L) {
                                if (isNotEmpty()) append(" • ")
                                append(formatSpeed(fastest))
                            }
                            if (doneCount > 0) {
                                if (isNotEmpty()) append(" • ")
                                append("$doneCount finishing…")
                            }
                            if (isEmpty()) append("In progress")
                        },
                        progressPercent = overallPct
                    )
                    startForegroundCompat(notification)
                } else if (activeMusic.isNotEmpty()) {
                    val total = activeMusic.size
                    val pct = activeMusic.firstOrNull()?.progressPercent?.coerceIn(0, 99)
                    val fastest = activeMusic.maxOfOrNull { it.speedBytesPerSec } ?: 0L
                    val notification = buildNotification(
                        title = if (total == 1) "Downloading audio…" else "Downloading $total tracks…",
                        text = buildString {
                            pct?.let { append("$it%") }
                            if (fastest > 0L) {
                                if (isNotEmpty()) append(" • ")
                                append(formatSpeed(fastest))
                            }
                            if (isEmpty()) append("In progress")
                        },
                        progressPercent = pct
                    )
                    startForegroundCompat(notification)
                } else {
                    // No live progress yet (e.g. still resolving source in PREPARING):
                    // keep foreground service alive while a job is actually active.
                    startForegroundCompat(
                        buildNotification("Preparing download…", "In progress", null)
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_ALL) {
            val manager = DownloadManager.getInstance(this)
            manager.cancelAllActiveDownloads()
            synchronized(stateLock) {
                running = false
            }
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        synchronized(stateLock) {
            running = true
        }
        // Ensure foreground promptly (required within ~5s of startForegroundService).
        startForegroundCompat(
            buildNotification("Downloading…", "In progress", null)
        )
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        releaseWakeLock()
        scope.cancel()
        synchronized(stateLock) {
            running = false
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Do NOT stop downloads just because the task was swiped away while the
        // process is still alive — the service keeps them running. If the OS
        // later kills the process, partial files are preserved + reconciled.
        Log.i(TAG, "Task removed; downloads continue in foreground service while process lives")
        super.onTaskRemoved(rootIntent)
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed: ${e.message}")
        }
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(title: String, text: String, progressPercent: Int?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadForegroundService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .apply {
                if (progressPercent != null) {
                    setProgress(100, progressPercent, false)
                } else {
                    setProgress(0, 0, true)
                }
            }
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress of downloads running in the background"
                setShowBadge(false)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ProphecyVerse:Download").apply {
                setReferenceCounted(false)
                acquire(MAX_WAKE_LOCK_MS)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec >= 1024L * 1024L -> String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        bytesPerSec >= 1024L -> String.format("%.1f KB/s", bytesPerSec / 1024.0)
        else -> "$bytesPerSec B/s"
    }

    companion object {
        private const val TAG = "DownloadFgService"
        private const val CHANNEL_ID = "prophecy_downloads"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_CANCEL_ALL = "com.prophecy.verse.action.CANCEL_ALL_DOWNLOADS"
        private const val MAX_WAKE_LOCK_MS = 12L * 60L * 60L * 1000L

        private val stateLock = Any()

        @Volatile
        private var running = false

        internal fun shouldStopService(
            hasVideoLive: Boolean,
            hasMusicLive: Boolean,
            hasActiveVideoJobs: Boolean,
            hasActiveMusicJobs: Boolean
        ): Boolean = !hasVideoLive && !hasMusicLive && !hasActiveVideoJobs && !hasActiveMusicJobs

        /** Starts the service if not already running. Safe to call repeatedly. */
        fun startIfNeeded(context: Context) {
            synchronized(stateLock) {
                if (running) return
                running = true
            }
            try {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, DownloadForegroundService::class.java)
                )
            } catch (e: Exception) {
                synchronized(stateLock) {
                    running = false
                }
                Log.w(TAG, "Could not start download foreground service: ${e.message}")
            }
        }

        internal fun markStopped() {
            synchronized(stateLock) {
                running = false
            }
        }

        internal fun isRunningForTesting(): Boolean = running
    }
}
