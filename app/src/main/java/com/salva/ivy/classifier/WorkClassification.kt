package com.salva.ivy.classifier

/**
 * Structured result of classifying one inbound SMS (optionally with recent
 * thread context). Mirrors the shape in the product spec so it can be
 * persisted, shown in the UI, and logged (redacted) without change.
 */
data class WorkClassification(
    val work: Boolean,
    val actionable: Boolean,
    /** 0.0..1.0 */
    val confidence: Float,
    val urgency: Urgency,
    val type: WorkType,
    val organizationOrSender: String?,
    val date: String?,
    val time: String?,
    val location: String?,
    /** Short, TTS-friendly summary. Never the full message body. */
    val spokenSummary: String,
    /** Which confidence tier this landed in, given current thresholds. */
    val tier: ConfidenceTier
)

enum class Urgency { LOW, MEDIUM, HIGH }

enum class WorkType {
    SHIFT_OFFER,
    CALL_TIME_CHANGE,
    CANCELLATION,
    COVERAGE_REQUEST,
    BOOKING_INQUIRY,
    RATE_OR_AVAILABILITY_REQUEST,
    SCHEDULE_CHANGE,
    OTHER_WORK,
    NOT_WORK
}

enum class ConfidenceTier { HIGH, MEDIUM, LOW }

/** A handful of recent messages from the same thread, used only to disambiguate. */
data class ThreadContext(
    val senderAddress: String,
    val recentMessages: List<ContextMessage>
)

data class ContextMessage(
    val body: String,
    val isIncoming: Boolean,
    val timestampMillis: Long
)

/** How the user has tagged a given sender, learned or explicit. */
enum class SenderClassification { WORK_SOURCE, NORMAL, NEVER_TRIGGER, UNKNOWN }
