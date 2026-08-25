package com.salva.ivy.sms

import android.content.Context
import android.util.Log
import com.salva.ivy.alert.AlertDispatcher
import com.salva.ivy.classifier.ConfidenceTier
import com.salva.ivy.classifier.SenderClassification
import com.salva.ivy.classifier.WorkClassifier
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.SenderEntity
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.settings.IvySettings
import com.salva.ivy.data.settings.MediumConfidenceBehavior
import com.salva.ivy.data.settings.SettingsRepository
import com.salva.ivy.util.DedupeKey
import kotlinx.coroutines.flow.first

/**
 * One incoming SMS, end to end: resolve sender history -> gather bounded thread
 * context -> classify -> persist a redacted record -> decide + dispatch an alert.
 *
 * Never logs the full message body — see [redactForLog].
 */
class SmsPipeline(
    private val context: Context,
    private val classifier: WorkClassifier,
    private val contextProvider: ConversationContextProvider,
    private val settingsRepository: SettingsRepository,
    private val alertDispatcher: AlertDispatcher
) {
    private val db = AppDatabase.get(context)

    suspend fun onSmsReceived(senderAddress: String, body: String, timestampMillis: Long) {
        val settings = settingsRepository.settingsFlow.first()

        val dedupeKey = DedupeKey.forSms(senderAddress, timestampMillis, body)
        if (db.workAlertDao().findByDedupeKey(dedupeKey) != null) {
            Log.d(TAG, "Duplicate SMS broadcast suppressed for existing dedupe key")
            return
        }

        val senderRecord = db.senderDao().get(senderAddress)
        val senderClassification = senderRecord?.classification ?: SenderClassification.UNKNOWN

        if (!settings.workAlertsEnabled || senderClassification == SenderClassification.NEVER_TRIGGER) {
            recordSenderStats(senderAddress, wasWork = false)
            return
        }

        val threadContext = if (needsContext(body)) {
            contextProvider.getRecentContext(senderAddress)
        } else null

        val result = classifier.classify(body, senderClassification, threadContext)
        Log.d(TAG, "Classified message from ${redact(senderAddress)}: ${result.tier} work=${result.work}")

        recordSenderStats(senderAddress, wasWork = result.work)

        if (!result.work || !result.actionable) return

        val entity = WorkAlertEntity(
            dedupeKey = dedupeKey,
            senderAddress = senderAddress,
            senderDisplayName = senderRecord?.displayName,
            timestampMillis = timestampMillis,
            type = result.type,
            urgency = result.urgency,
            confidence = result.confidence,
            tier = result.tier,
            date = result.date,
            time = result.time,
            location = result.location,
            spokenSummary = result.spokenSummary
        )
        val id = db.workAlertDao().insert(entity)
        if (id <= 0) return // insert was ignored (race with another dedupe-key match)

        dispatchAlert(id, entity, result.tier, settings)
    }

    private suspend fun dispatchAlert(
        id: Long,
        entity: WorkAlertEntity,
        tier: ConfidenceTier,
        settings: IvySettings
    ) {
        when (tier) {
            ConfidenceTier.HIGH -> alertDispatcher.dispatchFullAlert(id, entity, settings)
            ConfidenceTier.MEDIUM -> when (settings.mediumConfidenceBehavior) {
                MediumConfidenceBehavior.FULL_ALERT -> alertDispatcher.dispatchFullAlert(id, entity, settings)
                MediumConfidenceBehavior.SOFT_ALERT -> alertDispatcher.dispatchSoftAlert(id, entity, settings)
                MediumConfidenceBehavior.QUIET_NOTIFICATION -> alertDispatcher.dispatchQuietNotification(id, entity)
            }
            ConfidenceTier.LOW -> Unit // normal SMS behavior — IVY does nothing
        }
    }

    private suspend fun recordSenderStats(senderAddress: String, wasWork: Boolean) {
        val existing = db.senderDao().get(senderAddress)
        if (existing == null) {
            db.senderDao().upsert(
                SenderEntity(
                    address = senderAddress,
                    displayName = null,
                    workMessageCount = if (wasWork) 1 else 0,
                    totalMessageCount = 1
                )
            )
        } else {
            db.senderDao().recordMessage(senderAddress, if (wasWork) 1 else 0)
        }
    }

    /** Short/ambiguous messages benefit from thread context; clearly self-contained ones don't need the extra read. */
    private fun needsContext(body: String): Boolean = body.trim().split(Regex("\\s+")).size <= 8

    private fun redact(address: String) = address.takeLast(4).padStart(address.length, '*')

    companion object {
        private const val TAG = "IVY/SmsPipeline"
    }
}
