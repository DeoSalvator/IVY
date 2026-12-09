package com.salva.ivy.fomo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.WorkAlertService
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WorkAlertEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Answers an offer. Order of attempts:
 *  1. The messaging app's own Reply action for that chat (sends inside the same RCS/SMS thread).
 *  2. A text to the watched contact's number, opened in Messages with the answer already typed.
 * Either way the alert stops and the offer's status is recorded.
 */
object ReplyActions {

    enum class Outcome { SENT, OPENED_MESSAGES, FAILED }

    suspend fun respond(context: Context, alertId: Long, yes: Boolean): Outcome {
        val settings = (context.applicationContext as IvyApplication).settingsRepository.settingsFlow.first()
        return respondWith(context, alertId, if (yes) settings.replyYes else settings.replyNo,
            if (yes) WorkAlertEntity.Status.REPLIED_YES else WorkAlertEntity.Status.REPLIED_NO)
    }

    /** Sends [text] and records the offer as [status] (REPLIED_YES / REPLIED_NO / REPLIED_CUSTOM). */
    suspend fun respondWith(context: Context, alertId: Long, text: String, status: String): Outcome {
        val app = context.applicationContext as IvyApplication
        val db = AppDatabase.get(context)
        val alert = db.workAlertDao().getById(alertId) ?: return Outcome.FAILED
        val settings = app.settingsRepository.settingsFlow.first()
        val yes = status != WorkAlertEntity.Status.REPLIED_NO
        val contact = alert.contactId?.let { id -> db.watchedDao().all().firstOrNull { it.id == id } }

        if (alert.messageText?.startsWith("TEST ") == true) {
            // Test offers never reach the real person.
            db.workAlertDao().setReply(alertId, status, text, System.currentTimeMillis())
            androidx.core.app.NotificationManagerCompat.from(context).cancel(alertId.toInt())
            withContext(Dispatchers.Main) { Toast.makeText(context, "Test offer — nothing was sent", Toast.LENGTH_SHORT).show() }
            return Outcome.SENT
        }
        val outcome = withContext(Dispatchers.Main) {
            val conv = alert.senderDisplayName ?: alert.senderAddress
            when {
                ReplyRegistry.reply(context, conv, text) -> Outcome.SENT
                contact != null && ReplyRegistry.reply(context, contact.name, text) -> Outcome.SENT
                else -> {
                    val number = contact?.phoneList()?.firstOrNull()
                        ?: alert.senderAddress.takeIf { a -> a.count { it.isDigit() } >= 7 }
                    if (number != null) {
                        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
                            .putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { context.startActivity(i); Outcome.OPENED_MESSAGES } catch (_: Exception) { Outcome.FAILED }
                    } else if (ReplyRegistry.openApp(context, conv)) Outcome.OPENED_MESSAGES else Outcome.FAILED
                }
            }
        }
        if (outcome != Outcome.FAILED) {
            db.workAlertDao().setReply(alertId, status, text, System.currentTimeMillis())
            if (yes && alert.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) Reminders.followUp(context, alertId, settings.followUpHours)
            FomoWidget.update(context)
        }
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis()) // the ringing loop checks this and stops
        try {
            context.startService(Intent(context, WorkAlertService::class.java).apply {
                action = WorkAlertService.ACTION_ACKNOWLEDGE
                putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
            })
        } catch (_: Exception) { }
        androidx.core.app.NotificationManagerCompat.from(context).cancel(alertId.toInt())
        withContext(Dispatchers.Main) {
            val who = contact?.name?.substringBefore(' ') ?: "them"
            Toast.makeText(context, when (outcome) {
                Outcome.SENT -> "Sent to $who: \"$text\""
                Outcome.OPENED_MESSAGES -> "Tap send in Messages to answer $who"
                Outcome.FAILED -> "Couldn't reply from FOMO — open the chat to answer"
            }, Toast.LENGTH_LONG).show()
        }
        return outcome
    }
}

/** Notification buttons ("I'm available" / "Can't make it") on the lock screen land here. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ALERT_ID, -1L); if (id < 0) return
        val custom = if (intent.action == ACTION_CUSTOM) android.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString()?.trim() else null
        if (intent.action == ACTION_CUSTOM && custom.isNullOrEmpty()) return
        val pending = goAsync()
        val app = context.applicationContext as IvyApplication
        app.applicationScope.launch {
            try {
                if (custom != null) ReplyActions.respondWith(context, id, custom, WorkAlertEntity.Status.REPLIED_CUSTOM)
                else ReplyActions.respond(context, id, intent.action == ACTION_YES)
            } finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_YES = "com.salva.fomo.action.REPLY_YES"
        const val ACTION_NO = "com.salva.fomo.action.REPLY_NO"
        const val ACTION_CUSTOM = "com.salva.fomo.action.REPLY_CUSTOM"
        const val KEY_TEXT = "reply_text"
        const val EXTRA_ALERT_ID = "alert_id"
    }
}
