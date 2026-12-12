package com.leavesmoke.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.LeaveSmokeApp
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Creates notification channels and (re)schedules all periodic reminders. */
object NotificationScheduler {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_MILESTONES = "milestones"
    const val CHANNEL_COACH = "coach"

    internal const val WORK_CHECKIN = "daily_checkin"
    internal const val WORK_RISK_NUDGE = "risk_nudge"
    internal const val WORK_PROGRESS = "progress_check"
    internal const val KEY_RISK_HOUR = "risk_hour"
    private const val PROGRESS_INTERVAL_HOURS = 2L
    private const val TAG = "NotificationScheduler"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Safe to call repeatedly. Creates channels and (re)schedules work based on current prefs. */
    fun init(context: Context) {
        val app = context.applicationContext
        ensureChannels(app)
        scope.launch {
            try {
                reschedule(app)
            } catch (e: Exception) {
                Log.w(TAG, "Could not schedule reminders", e)
            }
        }
    }

    /** Creates all notification channels (no-op if they exist). */
    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(CHANNEL_REMINDERS, "Check-ins and reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Your daily check-in and gentle nudges before your usual craving times"
            },
            NotificationChannel(CHANNEL_MILESTONES, "Milestones and achievements", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Health milestones reached and badges earned"
            },
            NotificationChannel(CHANNEL_COACH, "Coach", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Weekly reflections and messages from your on-device coach"
            },
        )
        nm.createNotificationChannels(channels)
    }

    internal fun containerOf(context: Context): AppContainer? =
        (context.applicationContext as? LeaveSmokeApp)?.container

    /** Suspending version of [init] used by workers. Brings scheduled work in line with prefs. */
    internal suspend fun reschedule(context: Context) = withContext(Dispatchers.IO) {
        val container = containerOf(context) ?: return@withContext
        val prefs = container.prefsStore.current()
        val wm = WorkManager.getInstance(context)
        if (!prefs.onboarded) {
            wm.cancelUniqueWork(WORK_CHECKIN)
            wm.cancelUniqueWork(WORK_RISK_NUDGE)
            wm.cancelUniqueWork(WORK_PROGRESS)
            return@withContext
        }
        wm.enqueueUniquePeriodicWork(
            WORK_PROGRESS,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProgressWorker>(PROGRESS_INTERVAL_HOURS, TimeUnit.HOURS).build(),
        )
        scheduleCheckin(context, prefs, fromWorker = false)
        scheduleRiskNudge(context, container, prefs, fromWorker = false)
    }

    /** Enqueues the next daily check-in. Keeps an already pending one at the same time. */
    internal fun scheduleCheckin(context: Context, prefs: UserPrefs, fromWorker: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!prefs.onboarded || !prefs.dailyCheckinEnabled) {
            if (!fromWorker) wm.cancelUniqueWork(WORK_CHECKIN)
            return
        }
        val tag = timeTag("checkin", prefs.checkinHour, prefs.checkinMinute)
        if (!fromWorker && hasPendingWithTag(wm, WORK_CHECKIN, tag)) return
        val delay = ScheduleMath.delayUntil(System.currentTimeMillis(), prefs.checkinHour, prefs.checkinMinute)
        val request = OneTimeWorkRequestBuilder<CheckinWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(tag)
            .build()
        wm.enqueueUniqueWork(
            WORK_CHECKIN,
            if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /** Schedules the daily nudge before the user's highest-risk hour, or cancels it if there is none. */
    internal suspend fun scheduleRiskNudge(context: Context, container: AppContainer, prefs: UserPrefs, fromWorker: Boolean) {
        val wm = WorkManager.getInstance(context)
        val now = System.currentTimeMillis()
        val hour = if (prefs.onboarded && prefs.riskTimeNotificationsEnabled) {
            val since = now - ScheduleMath.RISK_WINDOW_DAYS * 24L * 60 * 60 * 1000
            ScheduleMath.riskHour(container.db.cravingDao().since(since).map { it.timestamp }, now)
        } else null
        if (hour == null) {
            if (!fromWorker) wm.cancelUniqueWork(WORK_RISK_NUDGE)
            return
        }
        val (h, m) = ScheduleMath.nudgeTimeFor(hour)
        val tag = timeTag("nudge", h, m)
        if (!fromWorker && hasPendingWithTag(wm, WORK_RISK_NUDGE, tag)) return
        val request = OneTimeWorkRequestBuilder<RiskNudgeWorker>()
            .setInitialDelay(ScheduleMath.delayUntil(now, h, m), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_RISK_HOUR to hour))
            .addTag(tag)
            .build()
        wm.enqueueUniqueWork(
            WORK_RISK_NUDGE,
            if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun timeTag(prefix: String, hour: Int, minute: Int) = "%s_%02d%02d".format(prefix, hour, minute)

    private fun hasPendingWithTag(wm: WorkManager, uniqueName: String, tag: String): Boolean = runCatching {
        wm.getWorkInfosForUniqueWork(uniqueName).get().any {
            (it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED) && tag in it.tags
        }
    }.getOrDefault(false)
}
