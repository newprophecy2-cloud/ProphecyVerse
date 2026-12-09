package com.example.feature.musicsports.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.feature.musicsports.data.SportsReminder
import java.util.concurrent.TimeUnit

class SportsReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val matchId = inputData.getString("matchId").orEmpty()
        val title = inputData.getString("title") ?: "Match Starting Soon"
        val competition = inputData.getString("competition").orEmpty()
        val remindBefore = inputData.getInt("remindBeforeMinutes", 15)
        if (matchId.isBlank()) return Result.success()

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sports Match Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts before your scheduled sports matches begin"
            }
            nm.createNotificationChannel(channel)
        }

        val body = if (competition.isNotBlank()) {
            "$competition • Starts in $remindBefore min"
        } else {
            "Starts in $remindBefore min"
        }

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        nm.notify(matchId.hashCode(), notif)
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "prophecy_sports_reminders"
    }
}

object SportsReminderManager {
    private fun uniqueWorkName(matchId: String, remindBeforeMin: Int): String =
        "sports_reminder_${matchId}_$remindBeforeMin"

    fun scheduleReminder(context: Context, reminder: SportsReminder) {
        val kickoffMs = SportsCountdown.parseUtcMillis(reminder.kickoffUtc) ?: return
        val triggerMs = kickoffMs - reminder.remindBeforeMinutes * 60_000L
        val delayMs = (triggerMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        if (kickoffMs < System.currentTimeMillis()) return

        val data = Data.Builder()
            .putString("matchId", reminder.matchId)
            .putString("title", reminder.title)
            .putString("competition", reminder.competition)
            .putInt("remindBeforeMinutes", reminder.remindBeforeMinutes)
            .build()

        val req = OneTimeWorkRequestBuilder<SportsReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(reminder.matchId, reminder.remindBeforeMinutes),
            ExistingWorkPolicy.REPLACE,
            req
        )
    }

    fun cancelReminder(context: Context, matchId: String, remindBeforeMin: Int) {
        WorkManager.getInstance(context)
            .cancelUniqueWork(uniqueWorkName(matchId, remindBeforeMin))
    }
}
