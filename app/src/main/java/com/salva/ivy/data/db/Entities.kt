package com.salva.ivy.data.db

import androidx.room.ColumnInfo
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
    val acknowledgedAtMillis: Long? = null,
    /* ---- FOMO (v2) ---- */
    /** NEW · OFFERED · REPLIED_YES · REPLIED_NO · SCHEDULED · CANCELLED · TEXT */
    @ColumnInfo(defaultValue = "NEW") val status: String = Status.NEW,
    val replyText: String? = null,
    val repliedAtMillis: Long? = null,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val role: String? = null,
    val venue: String? = null,
    val client: String? = null,
    /** The text itself, kept only for watched contacts (it's what the offer card shows). */
    val messageText: String? = null,
    val contactId: Long? = null,
    /* ---- v3 ---- */
    /** Hourly rate for this shift (falls back to the contact's, then the default). */
    val rate: Double? = null,
    @ColumnInfo(defaultValue = "0") val paid: Boolean = false,
    val confirmedAtMillis: Long? = null,
    @ColumnInfo(defaultValue = "0") val calendarAdded: Boolean = false
) {
    object Status {
        const val NEW = "NEW"; const val OFFERED = "OFFERED"; const val REPLIED_YES = "REPLIED_YES"; const val REPLIED_NO = "REPLIED_NO"
        const val SCHEDULED = "SCHEDULED"; const val CANCELLED = "CANCELLED"; const val TEXT = "TEXT"
        /** Answered with a custom message. */
        const val REPLIED_CUSTOM = "REPLIED_CUSTOM"
    }
    val hours: Double? get() = if (startMillis != null && endMillis != null) (endMillis - startMillis) / 3_600_000.0 else null
    val isPast: Boolean get() = (endMillis ?: Long.MAX_VALUE) < System.currentTimeMillis()
    /** An offer that ended without an answer from you. */
    val isMissed: Boolean get() = status == Status.OFFERED && isPast
    val isOpenOffer: Boolean get() = status == Status.OFFERED && (endMillis ?: Long.MAX_VALUE) > System.currentTimeMillis()
}

/** A person whose every text FOMO watches (picked from contacts, or typed). */
@Entity(tableName = "watched_contacts")
data class WatchedContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Comma-separated digits, last 10 of each number. */
    val phones: String,
    val lookupKey: String? = null,
    val addedAtMillis: Long = System.currentTimeMillis(),
    /* ---- v3: per-person alert rules ---- */
    /** 0 = urgent (rings until you answer), 1 = normal (rings a few times), 2 = quiet (one heads-up). */
    @ColumnInfo(defaultValue = "0") val priority: Int = 0,
    /** Alarm volume 0..100. */
    @ColumnInfo(defaultValue = "90") val volume: Int = 90,
    /** 0 = alarm tone, 1 = ringtone, 2 = notification sound, 3 = voice only. */
    @ColumnInfo(defaultValue = "0") val sound: Int = 0,
    val rate: Double? = null
) {
    fun phoneList(): List<String> = phones.split(',').map { it.trim() }.filter { it.length >= 7 }

    fun matches(vararg ids: String?): Boolean = ids.filterNotNull().any { id ->
        val digits = id.filter { it.isDigit() }.takeLast(10)
        (digits.length >= 7 && phoneList().any { it.takeLast(10) == digits }) ||
            (name.length >= 3 && (id.contains(name, ignoreCase = true) || name.contains(id.trim(), ignoreCase = true) && id.trim().length >= 5))
    }
}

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
