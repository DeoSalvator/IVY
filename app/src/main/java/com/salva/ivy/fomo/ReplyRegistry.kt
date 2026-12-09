package com.salva.ivy.fomo

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers the messaging app's own "Reply" action for each conversation, captured from its
 * notification. Firing it sends the answer through that app — RCS or SMS, whichever the thread
 * uses — without FOMO needing SEND_SMS or being the default messaging app.
 */
object ReplyRegistry {
    private const val TAG = "FOMO/Reply"

    data class Entry(val action: Notification.Action, val pkg: String, val at: Long)

    private val entries = ConcurrentHashMap<String, Entry>()

    fun key(name: String?): String = (name ?: "").lowercase(Locale.US).replace(Regex("[^a-z0-9+]"), "")

    fun put(conversation: String, action: Notification.Action, pkg: String) {
        entries[key(conversation)] = Entry(action, pkg, System.currentTimeMillis())
    }

    fun has(conversation: String): Boolean = entries.containsKey(key(conversation))

    /** Sends [text] into the conversation. Returns false if no live reply action is known. */
    fun reply(context: Context, conversation: String, text: String): Boolean {
        val e = entries[key(conversation)] ?: return false
        val inputs = e.action.remoteInputs ?: return false
        return try {
            val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
            val fill = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            RemoteInput.addResultsToIntent(inputs, fill, results)
            e.action.actionIntent.send(context, 0, fill)
            true
        } catch (t: PendingIntent.CanceledException) {
            Log.w(TAG, "Reply action expired"); entries.remove(key(conversation)); false
        } catch (t: Throwable) {
            Log.e(TAG, "Reply failed", t); false
        }
    }

    /** Opens the messaging app the conversation came from (fallback when a reply can't be sent). */
    fun openApp(context: Context, conversation: String): Boolean {
        val pkg = entries[key(conversation)]?.pkg ?: "com.google.android.apps.messaging"
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        return true
    }
}
