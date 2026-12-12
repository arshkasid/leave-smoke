package com.leavesmoke.app.coach

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.leavesmoke.app.MainActivity
import com.leavesmoke.app.R
import com.leavesmoke.app.coach.agent.CheckinScheduler
import com.leavesmoke.app.notify.NotificationScheduler
import com.leavesmoke.app.ui.nav.Routes
import java.util.concurrent.TimeUnit

/** One-time "coach check-in" notification the user asked for in chat. */
class CoachCheckinWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val message = inputData.getString(KEY_MESSAGE) ?: DEFAULT_MESSAGE
        post(applicationContext, message)
        return Result.success()
    }

    companion object {
        private const val KEY_MESSAGE = "message"
        private const val UNIQUE_NAME = "coach_checkin"
        private const val NOTIFICATION_ID = 4301
        private const val DEFAULT_MESSAGE = "How are you doing? Tap to chat with your coach."

        fun schedule(context: Context, minutes: Int, message: String) {
            val request = OneTimeWorkRequestBuilder<CoachCheckinWorker>()
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_MESSAGE to message))
                .addTag(UNIQUE_NAME)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun notificationsAllowed(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        private fun ensureChannel(context: Context) {
            NotificationScheduler.ensureChannels(context)
            // Defensive: make sure the coach channel exists even if the shared scheduler changes.
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(NotificationScheduler.CHANNEL_COACH) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(NotificationScheduler.CHANNEL_COACH, "Coach check-ins", NotificationManager.IMPORTANCE_DEFAULT)
                        .apply { description = "Check-ins you ask the coach for" }
                )
            }
        }

        fun post(context: Context, message: String) {
            if (!notificationsAllowed(context)) return
            ensureChannel(context)
            val pending = PendingIntent.getActivity(
                context, NOTIFICATION_ID, MainActivity.intent(context, Routes.COACH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, NotificationScheduler.CHANNEL_COACH)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Your coach is checking in")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
            } catch (_: SecurityException) {
            }
        }
    }
}

/** [CheckinScheduler] using WorkManager. */
class WorkManagerCheckinScheduler(private val context: Context) : CheckinScheduler {
    override suspend fun schedule(minutes: Int, message: String): Boolean {
        CoachCheckinWorker.schedule(context, minutes, message)
        return CoachCheckinWorker.notificationsAllowed(context)
    }
}
