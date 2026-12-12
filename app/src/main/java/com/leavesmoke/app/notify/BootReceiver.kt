package com.leavesmoke.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-schedules reminders after a reboot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificationScheduler.init(context)
    }
}
