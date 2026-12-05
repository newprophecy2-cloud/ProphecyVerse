package com.example.data.notice

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class CloudflarePushWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val channelId = "pv_push_sync"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.getNotificationChannel(channelId) == null) {
                nm?.createNotificationChannel(
                    NotificationChannel(channelId, "Background Sync", NotificationManager.IMPORTANCE_MIN)
                )
            }
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(com.example.R.mipmap.ic_launcher)
            .setContentTitle("Prophecy Verse")
            .setContentText("Checking updates")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
        return ForegroundInfo(44110, notification)
    }

    override suspend fun doWork(): Result {
        return try {
            NoticeManager.getInstance(applicationContext).checkPendingPushNotifications(applicationContext)
            Result.success()
        } catch (t: Throwable) {
            if (t is java.io.IOException) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "pv_cloudflare_push_poll"
        private const val ALARM_REQUEST_CODE = 44109
        private const val ALARM_INTERVAL_MS = 3 * 60 * 1000L

        fun schedule(context: Context) {
            val appCtx = context.applicationContext
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<CloudflarePushWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
            scheduleIdleWakeupAlarm(appCtx)
            triggerImmediateCheck(appCtx)
        }

        fun scheduleIdleWakeupAlarm(context: Context) {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, CloudflarePushAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = SystemClock.elapsedRealtime() + ALARM_INTERVAL_MS
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                } else {
                    alarmManager.set(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            }
        }

        fun triggerImmediateCheck(context: Context) {
            val appCtx = context.applicationContext
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val oneTime = OneTimeWorkRequestBuilder<CloudflarePushWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                "pv_cloudflare_push_now",
                ExistingWorkPolicy.REPLACE,
                oneTime
            )
        }
    }
}

class CloudflarePushAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        // Reschedule the next idle-safe alarm immediately so background checks persist even when APK is closed.
        CloudflarePushWorker.scheduleIdleWakeupAlarm(appCtx)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NoticeManager.getInstance(appCtx).checkPendingPushNotifications(appCtx)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
