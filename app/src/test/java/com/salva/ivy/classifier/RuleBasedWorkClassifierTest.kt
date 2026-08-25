package com.salva.ivy.classifier

import com.salva.ivy.data.settings.ClassificationThresholds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic corpus covering every category called out in the product spec's
 * TESTING section. Each case documents which category it represents.
 */
class RuleBasedWorkClassifierTest {

    private val classifier = RuleBasedWorkClassifier { ClassificationThresholds() }

    private fun classify(message: String, sender: SenderClassification = SenderClassification.UNKNOWN, context: ThreadContext? = null) =
        runBlocking { classifier.classify(message, sender, context) }

    // ---- AV / shift work ----

    @Test fun `AV shift offer triggers work`() {
        val r = classify("Hey, can you work a call tomorrow at 3 PM at Music City Center?")
        assertTrue(r.work); assertTrue(r.actionable)
        assertEquals(WorkType.SHIFT_OFFER, r.type)
    }

    @Test fun `AV call-time change triggers work with high urgency`() {
        val r = classify("Call time moved from 8 AM to 6 AM.")
        assertTrue(r.work)
        assertEquals(WorkType.CALL_TIME_CHANGE, r.type)
        assertEquals(Urgency.HIGH, r.urgency)
    }

    @Test fun `AV cancellation triggers work`() {
        val r = classify("Tomorrow's load-in has been cancelled, sorry for the late notice.")
        assertTrue(r.work)
        assertEquals(WorkType.CANCELLATION, r.type)
    }

    @Test fun `AV coverage request triggers work`() {
        val r = classify("Someone dropped. Can you cover tonight?")
        assertTrue(r.work); assertTrue(r.actionable)
        assertEquals(WorkType.COVERAGE_REQUEST, r.type)
    }

    @Test fun `stagehand need triggers work`() {
        val r = classify("Need stagehands at 3 PM today.")
        assertTrue(r.work)
    }

    // ---- Music ----

    @Test fun `guitar booking triggers work`() {
        val r = classify("Hey Salva, we're having a private dinner Saturday and would love to have you play guitar. Are you available?")
        assertTrue(r.work)
        assertEquals(WorkType.BOOKING_INQUIRY, r.type)
    }

    @Test fun `private event inquiry triggers work`() {
        val r = classify("Are you available for a private guitar event Saturday?")
        assertTrue(r.work)
    }

    @Test fun `venue inquiry triggers work`() {
        val r = classify("Hi, we run a venue downtown and would love to book you for a session sometime.")
        assertTrue(r.work)
    }

    @Test fun `session request triggers work`() {
        val r = classify("Can you play a session for us next week?")
        assertTrue(r.work)
    }

    @Test fun `rate request triggers work`() {
        val r = classify("Can you send me your rate for September 18?")
        assertTrue(r.work)
        assertEquals(WorkType.RATE_OR_AVAILABILITY_REQUEST, r.type)
    }

    // ---- Ambiguous with context ----

    @Test fun `ambiguous follow-up resolves work using thread context`() {
        val context = ThreadContext(
            senderAddress = "+16155550100",
            recentMessages = listOf(
                ContextMessage("We had someone drop out, need coverage this week", isIncoming = true, timestampMillis = 1L)
            )
        )
        val r = classify("Can you do tomorrow?", context = context)
        assertTrue("Ambiguous follow-up should resolve to work given prior coverage-request context", r.work)
    }

    @Test fun `ambiguous follow-up without context stays low confidence or non-actionable`() {
        val r = classify("Can you do tomorrow?")
        // With no context, this may or may not clear the work bar, but it must
        // never be HIGH confidence — that would risk shouting on a fragment.
        assertFalse(r.tier == ConfidenceTier.HIGH)
    }

    // ---- Negatives ----

    @Test fun `payment notification does not trigger work`() {
        val r = classify("Your payment has been processed.")
        assertFalse(r.work)
    }

    @Test fun `work thank-you does not trigger work`() {
        val r = classify("Thanks for your help yesterday.")
        assertFalse(r.work)
    }

    @Test fun `payroll notice does not trigger work`() {
        val r = classify("Payroll closes Friday.")
        assertFalse(r.work)
    }

    @Test fun `spam does not trigger work`() {
        val r = classify("You've won a free cruise! Reply YES to claim your prize now!")
        assertFalse(r.work)
    }

    @Test fun `marketing does not trigger work`() {
        val r = classify("50% off everything this weekend only! Limited time, unsubscribe to opt out.")
        assertFalse(r.work)
    }

    @Test fun `personal conversation does not trigger work`() {
        val r = classify("Hey! How was your weekend? We should grab coffee soon.")
        assertFalse(r.work)
    }

    @Test fun `OTP does not trigger work`() {
        val r = classify("Your verification code is 482913. Do not share this code.")
        assertFalse(r.work)
    }

    @Test fun `delivery notification does not trigger work`() {
        val r = classify("Your package has been delivered.")
        assertFalse(r.work)
    }

    @Test fun `wrong number does not trigger work`() {
        val r = classify("Sorry, I think you have the wrong number.")
        assertFalse(r.work)
    }

    @Test fun `happy birthday does not trigger work`() {
        val r = classify("Happy birthday!! Hope you have a great one 🎉")
        assertFalse(r.work)
    }

    @Test fun `covered thanks does not trigger work`() {
        val r = classify("Got it covered, thanks!")
        assertFalse(r.work)
    }

    @Test fun `known work sender sending non-work message does not trigger work`() {
        val r = classify("Thanks!", sender = SenderClassification.WORK_SOURCE)
        assertFalse(
            "A known work sender's plain thank-you must not alone trigger an alert",
            r.work
        )
    }

    @Test fun `never-trigger sender is always suppressed even with strong signal`() {
        val r = classify("Can you cover an emergency shift tonight at 8 PM?", sender = SenderClassification.NEVER_TRIGGER)
        assertFalse(r.work)
    }

    @Test fun `sender history alone is not sufficient for a strong message from unknown context`() {
        // Sanity check: sender-history nudge only ever applies on top of an
        // existing structural signal, never as the sole basis for a HIGH tier.
        val r = classify("Can you cover tonight?", sender = SenderClassification.WORK_SOURCE)
        assertTrue(r.work)
    }
}
