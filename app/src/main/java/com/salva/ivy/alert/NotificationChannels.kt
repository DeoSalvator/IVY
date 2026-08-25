package com.salva.ivy.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import androidx.core.content.getSystemService

object NotificationChannels {
    const val WORK_ALERT_CHANNEL_ID = "ivy_work_alert"
    const val QUIET_CHANNEL_ID = "ivy_quiet"

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return

        val alertAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val workChannel = NotificationChannel(
            WORK_ALERT_CHANNEL_ID,
            "Work alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Loud alerts for actionable work SMS (shifts, bookings, schedule changes)."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
            setBypassDnd(true) // only effective if the user granted Notification Policy Access
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI, alertAttrs)
        }

        val quietChannel = NotificationChannel(
            QUIET_CHANNEL_ID,
            "Work alerts (quiet)",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Normal-priority notification for lower-confidence possible work messages."
        }

        manager.createNotificationChannel(workChannel)
        manager.createNotificationChannel(quietChannel)
    }
}
