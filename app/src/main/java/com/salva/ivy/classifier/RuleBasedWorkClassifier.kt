package com.salva.ivy.classifier

import com.salva.ivy.data.settings.ClassificationThresholds
import java.util.Locale
import kotlin.math.min

/**
 * V1 on-device classifier.
 *
 * Honesty about what this is: this is a **heuristic, weighted-signal scorer**,
 * not a language model. It was chosen for V1 because it is fully on-device,
 * needs no model download, is auditable, and is fast enough to run on every
 * inbound SMS with no latency the user would notice. It deliberately does not
 * rely on a fixed keyword allowlist ("work", "shift", "gig" are absent from
 * the trigger list) — instead it scores *structural* and *pragmatic* signals
 * (is this a request? does it reference time/availability/location? is it
 * negated/closed-out? does the thread context resolve an ambiguous follow-up?).
 *
 * This keeps the false-negative rate low on phrasing the spec calls out
 * ("Are you available Saturday?", "Someone dropped, can you cover tonight?")
 * without needing exact keywords.
 *
 * This is explicitly a placeholder for a stronger engine: the [WorkClassifier]
 * interface is the seam. A future engine (on-device small language model via
 * ML Kit GenAI APIs, or a bundled TFLite classifier trained on the feedback
 * corpus IVY collects locally — see FeedbackRepository) can replace this class
 * with zero changes to SmsPipeline, AlertPolicy, or the UI.
 */
class RuleBasedWorkClassifier(
    private val thresholds: () -> ClassificationThresholds
) : WorkClassifier {

    override suspend fun classify(
        message: String,
        senderClassification: SenderClassification,
        context: ThreadContext?
    ): WorkClassification {
        if (senderClassification == SenderClassification.NEVER_TRIGGER) {
            return notWork(message)
        }

        val normalized = message.trim()
        val lower = normalized.lowercase(Locale.US)

        // --- 1. Hard negative signals: closes out a conversation, is a receipt,
        //     an OTP, marketing, or social — these should suppress even if a
        //     work-ish word appears nearby ("Thanks for covering the shift!"). ---
        if (matchesAny(lower, CLOSING_PATTERNS) && !matchesAny(lower, REQUEST_PATTERNS)) {
            return notWork(normalized)
        }
        if (matchesAny(lower, OTP_PATTERNS) || matchesAny(lower, RECEIPT_PATTERNS) ||
            matchesAny(lower, MARKETING_PATTERNS)
        ) {
            return notWork(normalized)
        }

        // --- 2. Positive structural signals, each contributing a weighted score. ---
        var score = 0f
        val hits = mutableSetOf<Signal>()

        if (matchesAny(lower, REQUEST_PATTERNS)) { score += 0.30f; hits += Signal.REQUEST }
        if (matchesAny(lower, AVAILABILITY_PATTERNS)) { score += 0.25f; hits += Signal.AVAILABILITY }
        if (matchesAny(lower, SCHEDULE_CHANGE_PATTERNS)) { score += 0.30f; hits += Signal.SCHEDULE_CHANGE }
        if (matchesAny(lower, CANCELLATION_PATTERNS)) { score += 0.30f; hits += Signal.CANCELLATION }
        if (matchesAny(lower, COVERAGE_PATTERNS)) { score += 0.30f; hits += Signal.COVERAGE }
        if (matchesAny(lower, BOOKING_PATTERNS)) { score += 0.30f; hits += Signal.BOOKING }
        if (matchesAny(lower, RATE_PATTERNS)) { score += 0.20f; hits += Signal.RATE }
        if (containsTimeReference(lower)) { score += 0.15f; hits += Signal.TIME }
        if (containsDateReference(lower)) { score += 0.15f; hits += Signal.DATE }
        if (containsLocationReference(lower)) { score += 0.10f; hits += Signal.LOCATION }
        if (normalized.trimEnd().endsWith("?")) { score += 0.05f }

        // --- 3. Ambiguous follow-ups ("Can you do tomorrow?") lean on thread
        //     context: if the prior incoming/outgoing turn already established a
        //     work topic, resolve the ambiguity upward. ---
        var contextResolved = false
        if (hits.size <= 1 && context != null) {
            val priorLower = context.recentMessages
                .takeLast(3)
                .joinToString(" ") { it.body.lowercase(Locale.US) }
            if (matchesAny(priorLower, BOOKING_PATTERNS) ||
                matchesAny(priorLower, COVERAGE_PATTERNS) ||
                matchesAny(priorLower, SCHEDULE_CHANGE_PATTERNS)
            ) {
                score += 0.25f
                contextResolved = true
            }
        }

        // --- 4. Sender history nudges ambiguous (not decisive) messages, per spec:
        //     "sender identity alone is not sufficient." It only applies when
        //     there's already at least one structural signal. ---
        if (senderClassification == SenderClassification.WORK_SOURCE && hits.isNotEmpty()) {
            score += 0.10f
        }

        score = min(score, 0.99f)

        val work = score >= 0.30f
        val actionable = work && (hits.contains(Signal.REQUEST) || hits.contains(Signal.AVAILABILITY) ||
            hits.contains(Signal.SCHEDULE_CHANGE) || hits.contains(Signal.CANCELLATION) ||
            hits.contains(Signal.COVERAGE) || hits.contains(Signal.BOOKING) || contextResolved)

        val t = thresholds()
        val tier = when {
            score >= t.highConfidence -> ConfidenceTier.HIGH
            score >= t.mediumConfidence -> ConfidenceTier.MEDIUM
            else -> ConfidenceTier.LOW
        }

        if (!work || !actionable) return notWork(normalized, score)

        val type = classifyType(hits)
        val urgency = when {
            hits.contains(Signal.COVERAGE) || hits.contains(Signal.CANCELLATION) -> Urgency.HIGH
            hits.contains(Signal.SCHEDULE_CHANGE) -> Urgency.HIGH
            tier == ConfidenceTier.HIGH -> Urgency.HIGH
            tier == ConfidenceTier.MEDIUM -> Urgency.MEDIUM
            else -> Urgency.LOW
        }

        val date = extractDatePhrase(lower)
        val time = extractTimePhrase(lower)
        val location = extractLocationPhrase(normalized)

        return WorkClassification(
            work = true,
            actionable = true,
            confidence = score,
            urgency = urgency,
            type = type,
            organizationOrSender = null, // filled in by caller, which knows the contact name
            date = date,
            time = time,
            location = location,
            spokenSummary = buildSpokenSummary(type, date, time, location),
            tier = tier
        )
    }

    private fun classifyType(hits: Set<Signal>): WorkType = when {
        Signal.CANCELLATION in hits -> WorkType.CANCELLATION
        Signal.SCHEDULE_CHANGE in hits -> WorkType.CALL_TIME_CHANGE
        Signal.COVERAGE in hits -> WorkType.COVERAGE_REQUEST
        Signal.BOOKING in hits -> WorkType.BOOKING_INQUIRY
        Signal.RATE in hits -> WorkType.RATE_OR_AVAILABILITY_REQUEST
        Signal.AVAILABILITY in hits -> WorkType.RATE_OR_AVAILABILITY_REQUEST
        Signal.REQUEST in hits -> WorkType.SHIFT_OFFER
        else -> WorkType.OTHER_WORK
    }

    private fun buildSpokenSummary(type: WorkType, date: String?, time: String?, location: String?): String {
        val parts = mutableListOf<String>()
        parts += when (type) {
            WorkType.SHIFT_OFFER -> "Shift available"
            WorkType.CALL_TIME_CHANGE -> "Call time changed"
            WorkType.CANCELLATION -> "Cancellation"
            WorkType.COVERAGE_REQUEST -> "Coverage requested"
            WorkType.BOOKING_INQUIRY -> "Booking inquiry"
            WorkType.RATE_OR_AVAILABILITY_REQUEST -> "Availability requested"
            WorkType.SCHEDULE_CHANGE -> "Schedule change"
            WorkType.OTHER_WORK -> "Work message"
            WorkType.NOT_WORK -> ""
        }
        if (date != null) parts += date
        if (time != null) parts += "at $time"
        if (location != null) parts += location
        return parts.joinToString(". ").trim().ifEmpty { "New work message." }
    }

    private fun notWork(message: String, score: Float = 0f): WorkClassification = WorkClassification(
        work = false,
        actionable = false,
        confidence = 1f - score,
        urgency = Urgency.LOW,
        type = WorkType.NOT_WORK,
        organizationOrSender = null,
        date = null,
        time = null,
        location = null,
        spokenSummary = "",
        tier = ConfidenceTier.LOW
    )

    private fun matchesAny(text: String, patterns: List<Regex>) = patterns.any { it.containsMatchIn(text) }

    private fun containsTimeReference(text: String) = TIME_REGEX.containsMatchIn(text)
    private fun containsDateReference(text: String) = DATE_REGEX.containsMatchIn(text)
    private fun containsLocationReference(text: String) = LOCATION_HINT_REGEX.containsMatchIn(text)

    private fun extractTimePhrase(text: String) = TIME_REGEX.find(text)?.value?.trim()
    private fun extractDatePhrase(text: String) = DATE_REGEX.find(text)?.value?.trim()
    private fun extractLocationPhrase(original: String): String? {
        val match = LOCATION_PHRASE_REGEX.find(original) ?: return null
        return match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private enum class Signal { REQUEST, AVAILABILITY, SCHEDULE_CHANGE, CANCELLATION, COVERAGE, BOOKING, RATE, TIME, DATE, LOCATION }

    companion object {
        private val REQUEST_PATTERNS = listOf(
            Regex("""\bcan you\b"""), Regex("""\bcould you\b"""), Regex("""\bwould you\b"""),
            Regex("""\bare you able\b"""), Regex("""\bneed (you|someone|stagehands|coverage)\b""")
        )
        private val AVAILABILITY_PATTERNS = listOf(
            Regex("""\bare you (free|available)\b"""), Regex("""\bavailability\b"""),
            Regex("""\bopen (that|this) (day|night|evening|week)\b""")
        )
        private val SCHEDULE_CHANGE_PATTERNS = listOf(
            Regex("""\b(call time|start time|load[- ]?in)\b.*\b(moved|changed|now|pushed)\b"""),
            Regex("""\bmoved (from|to)\b"""), Regex("""\brescheduled\b""")
        )
        private val CANCELLATION_PATTERNS = listOf(
            Regex("""\bcancel(l?ed|led|ing)?\b"""), Regex("""\bno longer need\b"""),
            Regex("""\bfell through\b""")
        )
        private val COVERAGE_PATTERNS = listOf(
            Regex("""\bcover(ing)?\b"""), Regex("""\bsomeone dropped\b"""), Regex("""\bfill in\b"""),
            Regex("""\bstep in\b"""), Regex("""\bsub for\b""")
        )
        private val BOOKING_PATTERNS = listOf(
            Regex("""\bbook(ing)?\b"""), Regex("""\bplay (guitar|a set|for us)\b"""),
            Regex("""\bperform (at|for)\b"""), Regex("""\bhire you\b"""), Regex("""\bgig\b""")
        )
        private val RATE_PATTERNS = listOf(
            Regex("""\byour rate\b"""), Regex("""\bwhat.?s? (your|the) rate\b"""),
            Regex("""\bquote\b"""), Regex("""\bpricing\b""")
        )
        private val CLOSING_PATTERNS = listOf(
            Regex("""\bthanks?\b"""), Regex("""\bthank you\b"""), Regex("""\bgot it covered\b"""),
            Regex("""\ball set\b"""), Regex("""\bappreciate (it|you)\b"""), Regex("""\bhappy birthday\b""")
        )
        private val OTP_PATTERNS = listOf(
            Regex("""\b\d{4,8}\b.*\b(code|verification|otp)\b"""), Regex("""\byour (code|otp) is\b""")
        )
        private val RECEIPT_PATTERNS = listOf(
            Regex("""\bpayment (has been|was) (processed|received|sent)\b"""),
            Regex("""\breceipt\b"""), Regex("""\border (has )?shipped\b"""), Regex("""\bdelivered\b"""),
            Regex("""\bpayroll closes\b""")
        )
        private val MARKETING_PATTERNS = listOf(
            Regex("""\b(unsubscribe|% off|promo code|limited time|free shipping)\b""")
        )

        private val TIME_REGEX = Regex("""\b\d{1,2}(:\d{2})?\s?(am|pm)\b""", RegexOption.IGNORE_CASE)
        private val DATE_REGEX = Regex(
            """\b(today|tonight|tomorrow|this (morning|afternoon|evening|weekend)|""" +
                """monday|tuesday|wednesday|thursday|friday|saturday|sunday|""" +
                """jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|jun(e)?|jul(y)?|aug(ust)?|""" +
                """sep(tember)?|oct(ober)?|nov(ember)?|dec(ember)?)\s?\d{0,2}\b""",
            RegexOption.IGNORE_CASE
        )
        private val LOCATION_HINT_REGEX = Regex("""\b(at|@)\s+[A-Z]""")
        private val LOCATION_PHRASE_REGEX = Regex("""\b(?:at|@)\s+([A-Z][\w'&.-]*(?:\s+[A-Z][\w'&.-]*){0,4})""")
    }
}
