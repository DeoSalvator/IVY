package com.salva.ivy.util

import java.security.MessageDigest

/**
 * Builds a stable key for an inbound SMS so the same message never triggers
 * two work alarms — including across duplicate SMS_RECEIVED broadcasts (which
 * Android/carriers occasionally deliver twice) and across process death.
 */
object DedupeKey {
    fun forSms(senderAddress: String, timestampMillis: Long, body: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$senderAddress|$timestampMillis|$body".toByteArray(Charsets.UTF_8)
        val hash = digest.digest(input)
        return hash.joinToString("") { "%02x".format(it) }
    }
}
