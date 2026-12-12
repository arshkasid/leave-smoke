package com.leavesmoke.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.leavesmoke.app.MainActivity
import com.leavesmoke.app.R

/** Posts notifications that open the app at a route. Silently does nothing without permission. */
internal object Notifier {
    const val ID_CHECKIN = 1001
    const val ID_RISK_NUDGE = 1002
    const val ID_MILESTONE = 1003
    const val ID_ACHIEVEMENT = 1004

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission")
    fun post(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        text: String,
        route: String?,
        actionLabel: String? = null,
        actionRoute: String? = null,
    ) {
        if (!canPost(context)) return
        NotificationScheduler.ensureChannels(context)
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent(context, id * 10, route))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Leave Smoke")
                    .setContentText("You have a new update")
                    .build()
            )
        if (actionLabel != null) {
            builder.addAction(0, actionLabel, pendingIntent(context, id * 10 + 1, actionRoute ?: route))
        }
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    private fun pendingIntent(context: Context, requestCode: Int, route: String?): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            MainActivity.intent(context, route),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
