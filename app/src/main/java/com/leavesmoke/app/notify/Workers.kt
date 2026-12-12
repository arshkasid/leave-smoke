package com.leavesmoke.app.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.leavesmoke.app.feature.achievements.AchievementEngine
import com.leavesmoke.app.ui.nav.Routes
import com.leavesmoke.app.widget.QuitWidget
import java.time.ZoneId

private const val TAG = "LeaveSmokeWork"

/** Daily check-in reminder. Re-enqueues itself for the next day. */
class CheckinWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = NotificationScheduler.containerOf(applicationContext) ?: return Result.success()
        try {
            val prefs = container.prefsStore.current()
            if (prefs.onboarded && prefs.dailyCheckinEnabled) {
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val alreadyCheckedIn = container.db.journalDao().all().any { ScheduleMath.isSameLocalDay(it.createdAt, now, zone) }
                if (!alreadyCheckedIn) {
                    val name = prefs.name.trim()
                    Notifier.post(
                        applicationContext,
                        id = Notifier.ID_CHECKIN,
                        channel = NotificationScheduler.CHANNEL_REMINDERS,
                        title = if (name.isNotEmpty()) "How was today, $name?" else "How was today?",
                        text = "Take a minute to check in. Noting your mood and cravings helps you spot what works.",
                        route = Routes.journalEdit(prompt = "daily"),
                    )
                }
            }
            NotificationScheduler.scheduleCheckin(applicationContext, prefs, fromWorker = true)
        } catch (e: Exception) {
            Log.w(TAG, "Check-in reminder failed", e)
        }
        return Result.success()
    }
}

/** Gentle nudge shortly before the hour the user most often has cravings. Re-enqueues itself. */
class RiskNudgeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = NotificationScheduler.containerOf(applicationContext) ?: return Result.success()
        try {
            val prefs = container.prefsStore.current()
            if (prefs.onboarded && prefs.riskTimeNotificationsEnabled) {
                val now = System.currentTimeMillis()
                val since = now - ScheduleMath.RISK_WINDOW_DAYS * 24L * 60 * 60 * 1000
                val hour = ScheduleMath.riskHour(container.db.cravingDao().since(since).map { it.timestamp }, now)
                val planned = inputData.getInt(NotificationScheduler.KEY_RISK_HOUR, -1)
                if (hour != null && hour == planned) {
                    Notifier.post(
                        applicationContext,
                        id = Notifier.ID_RISK_NUDGE,
                        channel = NotificationScheduler.CHANNEL_REMINDERS,
                        title = "A heads-up from Leave Smoke",
                        text = "Your tough time is coming up. Want to try a breathing exercise?",
                        route = Routes.SOS,
                    )
                }
            }
            NotificationScheduler.scheduleRiskNudge(applicationContext, container, prefs, fromWorker = true)
        } catch (e: Exception) {
            Log.w(TAG, "Risk nudge failed", e)
        }
        return Result.success()
    }
}

/**
 * Runs every couple of hours: announces new health milestones and achievements, keeps the other
 * reminders scheduled and refreshes the home-screen widget.
 */
class ProgressWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val container = NotificationScheduler.containerOf(ctx) ?: return Result.success()
        try {
            val prefs = container.prefsStore.current()
            if (prefs.onboarded) {
                // Health milestones
                val now = System.currentTimeMillis()
                val elapsedMinutes = if (prefs.quitDateMillis in 1..now) (now - prefs.quitDateMillis) / 60_000 else -1L
                val plan = ScheduleMath.planMilestones(elapsedMinutes, prefs.notifiedMilestones)
                if (plan.notified != prefs.notifiedMilestones) {
                    container.prefsStore.update { it.copy(notifiedMilestones = plan.notified) }
                }
                val m = plan.announce
                if (m != null && prefs.milestoneNotificationsEnabled) {
                    Notifier.post(
                        ctx,
                        id = Notifier.ID_MILESTONE,
                        channel = NotificationScheduler.CHANNEL_MILESTONES,
                        title = "${m.title} smoke-free",
                        text = "${m.description} Your body is healing.",
                        route = Routes.MILESTONES,
                    )
                }

                // Achievements
                val fresh = AchievementEngine.sync(container)
                if (fresh.isNotEmpty() && prefs.milestoneNotificationsEnabled) {
                    val (title, text) = if (fresh.size == 1) {
                        "Achievement unlocked: ${fresh[0].title}" to fresh[0].description
                    } else {
                        "${fresh.size} new achievements" to fresh.joinToString(", ") { it.title }
                    }
                    Notifier.post(
                        ctx,
                        id = Notifier.ID_ACHIEVEMENT,
                        channel = NotificationScheduler.CHANNEL_MILESTONES,
                        title = title,
                        text = text,
                        route = Routes.ACHIEVEMENTS,
                    )
                }

                NotificationScheduler.reschedule(ctx)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Progress check failed", e)
        }
        runCatching { QuitWidget.updateAll(ctx) }.onFailure { Log.w(TAG, "Widget update failed", it) }
        return Result.success()
    }
}
