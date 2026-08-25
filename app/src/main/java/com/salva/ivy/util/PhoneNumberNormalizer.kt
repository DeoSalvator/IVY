package com.salva.ivy.util

/** Best-effort normalization so "(615) 555-0100" and "+16155550100" match the same sender record. */
object PhoneNumberNormalizer {
    fun normalize(raw: String): String {
        val digitsOnly = raw.filter { it.isDigit() || it == '+' }
        return if (digitsOnly.length == 10) "+1$digitsOnly" else digitsOnly
    }
}
