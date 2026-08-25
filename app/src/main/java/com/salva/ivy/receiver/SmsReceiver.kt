package com.salva.ivy.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.salva.ivy.IvyApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manifest-registered receiver for android.provider.Telephony.SMS_RECEIVED.
 *
 * This is delivered to IVY even though it is not the default SMS app, as long
 * as the user has granted RECEIVE_SMS/READ_SMS — Android's background-execution
 * limits (Android 8+) exempt a small set of implicit broadcasts, and SMS_RECEIVED
 * sent to an app holding the SMS permission is one of the ones the platform still
 * delivers via a manifest-declared receiver. See README "SMS ingestion" for the
 * versions/limits this depends on.
 *
 * Multipart SMS: Telephony.Sms.Intents.getMessagesFromIntent already reassembles
 * multi-part messages into one array we concatenate below, so IVY classifies the
 * complete message rather than a fragment.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val sender = messages[0].originatingAddress ?: return
        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val timestamp = messages[0].timestampMillis

        val pendingResult = goAsync()
        val app = context.applicationContext as IvyApplication
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(TIMEOUT_MILLIS) {
                    app.smsPipeline.onSmsReceived(sender, body, timestamp)
                } ?: Log.w(TAG, "SMS processing timed out; leaving message as normal SMS")
            } catch (t: Throwable) {
                Log.e(TAG, "SMS processing failed; falling back to normal SMS behavior", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "IVY/SmsReceiver"
        private const val TIMEOUT_MILLIS = 8_000L
    }
}
