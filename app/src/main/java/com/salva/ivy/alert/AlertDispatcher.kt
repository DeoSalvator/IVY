package com.salva.ivy.alert

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.settings.IvySettings
import com.salva.ivy.ui.MainActivity
import com.salva.ivy.ui.WorkAlertActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * The three alert shapes the pipeline can choose between, driven by
 * confidence tier + the user's MEDIUM-confidence setting.
 */
interface AlertDispatcher {
    /** HIGH confidence: full-screen intent + repeating TTS/vibration via WorkAlertService. */
    suspend fun dispatchFullAlert(alertId: Long, entity: WorkAlertEntity, settings: IvySettings)

    /** MEDIUM confidence, "soft alert": one heads-up notification + a single spoken line, no repeat. */
    suspend fun dispatchSoftAlert(alertId: Long, entity: WorkAlertEntity, settings: IvySettings)

    /** MEDIUM confidence, "quiet": a normal-priority notification only, no sound override, no speech. */
    suspend fun dispatchQuietNotification(alertId: Long, entity: WorkAlertEntity)

    /** Stops a ringing full alert (the sender withdrew the request). */
    fun stopFullAlert(alertId: Long)
}

class DefaultAlertDispatcher(private val context: Context) : AlertDispatcher {

    private val fireAndForgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override suspend fun dispatchFullAlert(alertId: Long, entity: WorkAlertEntity, settings: IvySettings) {
        val serviceIntent = Intent(context, WorkAlertService::class.java).apply {
            putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    override fun stopFullAlert(alertId: Long) {
        val i = Intent(context, WorkAlertService::class.java).apply {
            action = WorkAlertService.ACTION_ACKNOWLEDGE
            putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
        }
        try { context.startService(i) } catch (_: Exception) { }
        context.getSystemService<NotificationManager>()?.cancel(alertId.toInt())
    }

    override suspend fun dispatchSoftAlert(alertId: Long, entity: WorkAlertEntity, settings: IvySettings) {
        val notification = buildNotification(alertId, entity, full = false)
        context.getSystemService<NotificationManager>()?.notify(alertId.toInt(), notification)
        if (settings.voiceAlertsEnabled) {
            fireAndForgetScope.launch {
                val engine = TextToSpeechEngine(context)
                engine.speakBlocking(spokenLine(entity, settings, repeatOverride = 1), settings.alertVolumePercent / 100f)
                    .collect { }
                engine.shutdown()
            }
        }
    }

    override suspend fun dispatchQuietNotification(alertId: Long, entity: WorkAlertEntity) {
        val notification = NotificationCompat.Builder(context, NotificationChannels.QUIET_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Possible work message")
            .setContentText(entity.spokenSummary)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        context.getSystemService<NotificationManager>()?.notify(alertId.toInt(), notification)
    }

    /** Package-visible so WorkAlertService can rebuild/refresh the same notification on each repeat. */
    internal fun buildNotification(alertId: Long, entity: WorkAlertEntity, full: Boolean): android.app.Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ALERT_ID, alertId)
        }
        val openPending = PendingIntent.getActivity(
            context, alertId.toInt(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ackIntent = Intent(context, WorkAlertService::class.java).apply {
            action = WorkAlertService.ACTION_ACKNOWLEDGE
            putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
        }
        val ackPending = PendingIntent.getService(
            context, alertId.toInt() + 1_000_000, ackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozePending = PendingIntent.getService(
            context, alertId.toInt() + 6_000_000, WorkAlertService.intent(context, alertId, WorkAlertService.ACTION_SNOOZE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channel = if (full) NotificationChannels.WORK_ALERT_CHANNEL_ID else NotificationChannels.QUIET_CHANNEL_ID

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (entity.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) "New work opportunity · ${entity.senderDisplayName ?: entity.senderAddress}" else "WORK")
            .setContentText(entity.spokenSummary)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openPending)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(entity.spokenSummary, entity.messageText?.let { "“$it”" }).joinToString("\n")))
            .setVisibility(if (com.salva.ivy.IvyApplication.privacy) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("New work opportunity").setContentText("Unlock to see details").build())
            .setAutoCancel(false)
            .setOngoing(full)

        // Every alert gets the two simple buttons first: STOP (= "I got it") and SNOOZE.
        if (full) builder.addAction(0, "STOP", ackPending).addAction(0, "SNOOZE ${WorkAlertService.SNOOZE_MINUTES} MIN", snoozePending)

        if (entity.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER && entity.contactId != null && !full) {
            fun reply(action: String, code: Int) = PendingIntent.getBroadcast(
                context, alertId.toInt() + code,
                Intent(context, com.salva.ivy.fomo.ReplyReceiver::class.java).setAction(action).putExtra(com.salva.ivy.fomo.ReplyReceiver.EXTRA_ALERT_ID, alertId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val customPi = PendingIntent.getBroadcast(
                context, alertId.toInt() + 5_000_000,
                Intent(context, com.salva.ivy.fomo.ReplyReceiver::class.java).setAction(com.salva.ivy.fomo.ReplyReceiver.ACTION_CUSTOM).putExtra(com.salva.ivy.fomo.ReplyReceiver.EXTRA_ALERT_ID, alertId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val custom = NotificationCompat.Action.Builder(0, "REPLY…", customPi)
                .addRemoteInput(androidx.core.app.RemoteInput.Builder(com.salva.ivy.fomo.ReplyReceiver.KEY_TEXT).setLabel("Reply to ${entity.senderDisplayName?.substringBefore(' ') ?: "them"}").build())
                .setAllowGeneratedReplies(false).build()
            builder.addAction(0, "I'M AVAILABLE", reply(com.salva.ivy.fomo.ReplyReceiver.ACTION_YES, 3_000_000))
                .addAction(0, "CAN'T", reply(com.salva.ivy.fomo.ReplyReceiver.ACTION_NO, 4_000_000))
                .addAction(custom)
        } else if (full) {
            builder.addAction(0, "OPEN", openPending)
        } else {
            builder.addAction(0, "OPEN", openPending).addAction(0, "SILENCE", ackPending)
        }

        if (full) {
            val fullScreenIntent = Intent(context, WorkAlertActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(WorkAlertActivity.EXTRA_ALERT_ID, alertId)
            }
            val fullScreenPending = PendingIntent.getActivity(
                context, alertId.toInt() + 2_000_000, fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setFullScreenIntent(fullScreenPending, true)
        }

        return builder.build()
    }

    /** Quiet notification shown while an alert is snoozed: when it comes back, plus STOP. */
    internal fun buildSnoozedNotification(alertId: Long, entity: WorkAlertEntity, until: Long): android.app.Notification {
        val openPending = PendingIntent.getActivity(
            context, alertId.toInt(), Intent(context, WorkAlertActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK; putExtra(WorkAlertActivity.EXTRA_ALERT_ID, alertId)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val ackPending = PendingIntent.getService(
            context, alertId.toInt() + 1_000_000, WorkAlertService.intent(context, alertId, WorkAlertService.ACTION_ACKNOWLEDGE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val time = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date(until))
        val who = if (com.salva.ivy.IvyApplication.privacy) "Work message" else (entity.senderDisplayName ?: entity.senderAddress)
        return NotificationCompat.Builder(context, NotificationChannels.QUIET_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Snoozed · rings again at $time")
            .setContentText(who)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "STOP", ackPending)
            .build()
    }

    /** Package-visible so WorkAlertService can build the same spoken line on each repeat. */
    internal fun spokenLine(entity: WorkAlertEntity, settings: IvySettings, repeatOverride: Int? = null): String {
        if (entity.contactId != null) {
            val who = entity.senderDisplayName?.substringBefore(' ') ?: "your contact"
            if (settings.privacyMode) return "New work opportunity from $who."
            return if (entity.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) "New work opportunity. ${entity.spokenSummary}." else "${entity.spokenSummary}."
        }
        if (settings.privacyMode) return "New work message."
        val repeats = (repeatOverride ?: settings.workWordRepeatCount).coerceIn(1, 3)
        val parts = mutableListOf<String>()
        parts += List(repeats) { "WORK" }.joinToString(". ")
        val details = mutableListOf<String>()
        if (settings.includeSenderName) entity.senderDisplayName?.let { details += it }
        if (settings.includeDescription) details += entity.spokenSummary
        return (parts + details).joinToString(". ") + "."
    }

}
