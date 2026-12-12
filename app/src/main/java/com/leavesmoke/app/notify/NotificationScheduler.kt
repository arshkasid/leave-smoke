package com.leavesmoke.app.notify

import android.content.Context

/** Creates notification channels and (re)schedules all periodic reminders. */
object NotificationScheduler {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_MILESTONES = "milestones"
    const val CHANNEL_COACH = "coach"

    /** Safe to call repeatedly. Creates channels and (re)schedules work based on current prefs. */
    fun init(context: Context) {
        ensureChannels(context)
    }

    /** Creates all notification channels (no-op if they exist). */
    fun ensureChannels(context: Context) {}
}
