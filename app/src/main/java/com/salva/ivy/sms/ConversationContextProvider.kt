package com.salva.ivy.sms

import android.content.Context
import android.provider.Telephony
import com.salva.ivy.classifier.ContextMessage
import com.salva.ivy.classifier.ThreadContext
import com.salva.ivy.util.PhoneNumberNormalizer

/**
 * Reads a *small, bounded* number of recent messages from the same SMS thread
 * to disambiguate a new message (spec example: "Can you do tomorrow?"). This
 * deliberately does NOT scan or retain the user's full SMS history — it reads
 * on demand, per spec ("use only enough recent context to classify the new
 * message"), and nothing it reads is persisted beyond the classifier call
 * (the DB only stores the derived alert, not these context messages).
 */
class ConversationContextProvider(private val context: Context) {

    /** @param maxMessages how many prior messages (both directions) to pull. Kept small on purpose. */
    fun getRecentContext(senderAddress: String, maxMessages: Int = 4): ThreadContext? {
        val normalized = PhoneNumberNormalizer.normalize(senderAddress)
        val uri = Telephony.Sms.CONTENT_URI
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE)
        val selection = "${Telephony.Sms.ADDRESS} = ?"
        val sortOrder = "${Telephony.Sms.DATE} DESC LIMIT $maxMessages"

        val messages = mutableListOf<ContextMessage>()
        runCatching {
            context.contentResolver.query(uri, projection, selection, arrayOf(senderAddress), sortOrder)
                ?.use { cursor ->
                    val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                    val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                    while (cursor.moveToNext()) {
                        val address = cursor.getString(addressIdx) ?: continue
                        if (PhoneNumberNormalizer.normalize(address) != normalized) continue
                        messages += ContextMessage(
                            body = cursor.getString(bodyIdx).orEmpty(),
                            isIncoming = cursor.getInt(typeIdx) == Telephony.Sms.MESSAGE_TYPE_INBOX,
                            timestampMillis = cursor.getLong(dateIdx)
                        )
                    }
                }
        } // Missing READ_SMS permission, or provider unavailable -> gracefully fall back to no context.

        if (messages.isEmpty()) return null
        return ThreadContext(senderAddress = senderAddress, recentMessages = messages.reversed())
    }
}
