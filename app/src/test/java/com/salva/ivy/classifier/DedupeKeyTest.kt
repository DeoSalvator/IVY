package com.salva.ivy.classifier

import com.salva.ivy.util.DedupeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DedupeKeyTest {

    @Test fun `identical sms produces identical key`() {
        val a = DedupeKey.forSms("+16155550100", 1_700_000_000_000L, "Can you cover tonight?")
        val b = DedupeKey.forSms("+16155550100", 1_700_000_000_000L, "Can you cover tonight?")
        assertEquals(a, b)
    }

    @Test fun `different timestamp produces different key`() {
        val a = DedupeKey.forSms("+16155550100", 1_700_000_000_000L, "Can you cover tonight?")
        val b = DedupeKey.forSms("+16155550100", 1_700_000_000_001L, "Can you cover tonight?")
        assertNotEquals(a, b)
    }

    @Test fun `different sender produces different key`() {
        val a = DedupeKey.forSms("+16155550100", 1_700_000_000_000L, "Can you cover tonight?")
        val b = DedupeKey.forSms("+16155550199", 1_700_000_000_000L, "Can you cover tonight?")
        assertNotEquals(a, b)
    }
}
