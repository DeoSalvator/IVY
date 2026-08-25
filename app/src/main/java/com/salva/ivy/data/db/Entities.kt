package com.salva.ivy.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.salva.ivy.classifier.ConfidenceTier
import com.salva.ivy.classifier.SenderClassification
import com.salva.ivy.classifier.Urgency
import com.salva.ivy.classifier.WorkType

/**
 * One classified alert. Deliberately does NOT store the full raw SMS body —
 * only the derived, already-short spoken summary plus the structured fields
 * needed for the history UI. This bounds what a database leak/backup could
 * expose. See PRIVACY.md.
 */
@Entity(tableName = "work_alerts")
data class WorkAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Stable key derived from (sender, sms timestamp, sms body hash) — used to
     *  suppress duplicate alarms for the same inbound SMS across process restarts. */
    val dedupeKey: String,
    val senderAddress: String,
    val senderDisplayName: String?,
    val timestampMillis: Long,
    val type: WorkType,
    val urgency: Urgency,
    val confidence: Float,
    val tier: ConfidenceTier,
    val date: String?,
    val time: String?,
    val location: String?,
    val spokenSummary: String,
    val acknowledged: Boolean = false,
    val acknowledgedAtMillis: Long? = null
)

@Entity(tableName = "senders")
data class SenderEntity(
    @PrimaryKey val address: String,
    val displayName: String?,
    val classification: SenderClassification = SenderClassification.UNKNOWN,
    val workMessageCount: Int = 0,
    val totalMessageCount: Int = 0
)

/** User correction on a past alert: "WORK ✓" or "NOT WORK". Stored locally only,
 *  used as a local audit trail / future personalization corpus — never uploaded. */
@Entity(tableName = "feedback")
data class FeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alertId: Long,
    val wasCorrect: Boolean,
    val timestampMillis: Long
)
