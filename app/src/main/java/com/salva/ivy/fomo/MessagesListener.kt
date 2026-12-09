package com.salva.ivy.fomo

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.salva.ivy.IvyApplication
import kotlinx.coroutines.launch

/**
 * Reads incoming chats from the messaging app's notifications. This is what catches RCS ("chat")
 * messages — they never arrive as an SMS broadcast, so the SMS receiver alone misses them.
 * It also captures that notification's Reply action so FOMO's alert can answer in one tap.
 */
class MessagesListener : NotificationListenerService() {

    override fun onListenerConnected() { connected = true }
    override fun onListenerDisconnected() {
        connected = false
        // Ask Android to bring us back (it can unbind after updates or low memory).
        try { requestRebind(ComponentName(this, MessagesListener::class.java)) } catch (_: Exception) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in MESSAGING_APPS) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val last = style?.messages?.lastOrNull()
        val extras = n.extras
        val title = (style?.conversationTitle ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
        val group = style?.isGroupConversation == true
        // In MessagingStyle a null person means the phone's owner wrote it (e.g. a sent reply echoed back).
        if (style != null && last != null && last.person == null) return
        val who = (last?.person?.name?.toString() ?: title).trim()
        val text = (last?.text ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (who.isEmpty() || text.isEmpty()) return
        val ts = last?.timestamp?.takeIf { it > 0 } ?: sbn.postTime
        val conversation = if (group && title.isNotEmpty()) title else who

        n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
            ?.let { ReplyRegistry.put(conversation, it, sbn.packageName) }

        val app = applicationContext as IvyApplication
        app.applicationScope.launch {
            try { app.smsPipeline.onIncoming(conversation, who, text, ts, fromNotification = true) }
            catch (t: Throwable) { Log.e(TAG, "Processing failed; message left alone", t) }
        }
    }

    companion object {
        private const val TAG = "FOMO/Listener"
        @Volatile var connected = false
        val MESSAGING_APPS = setOf(
            "com.google.android.apps.messaging", // Google Messages (SMS + RCS)
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.whatsapp", "com.whatsapp.w4b",
            "org.thoughtcrime.securesms", // Signal
            "com.facebook.orca", // Messenger
            "com.microsoft.teams", "org.telegram.messenger", "com.instagram.android"
        )

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, MessagesListener::class.java)
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
