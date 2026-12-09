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
import com.salva.ivy.classifier.Urgency
import com.salva.ivy.classifier.WorkType
import com.salva.ivy.fomo.CalendarWriter
import com.salva.ivy.fomo.EmailRelay
import com.salva.ivy.fomo.ShiftParser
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
        // With notification access, the messaging app's notification carries the contact's name (which the
        // watch list matches) and a reply action — give it a moment to arrive first; the SMS is the backup.
        if (com.salva.ivy.fomo.MessagesListener.isEnabled(context)) kotlinx.coroutines.delay(4_000)
        onIncoming(senderAddress, null, body, timestampMillis, fromNotification = false)
    }

    /**
     * One incoming message from either source: an SMS broadcast (address = phone number) or a
     * messaging-app notification (address = conversation name; this is how RCS chats arrive).
     * The same text can arrive both ways within seconds, so a short in-memory window drops the twin.
     */
    suspend fun onIncoming(senderAddress: String, displayName: String?, body: String, timestampMillis: Long, fromNotification: Boolean) {
        val settings = settingsRepository.settingsFlow.first()
        if (!recentlySeen(body)) return

        if (settings.workAlertsEnabled) {
            val contact = db.watchedDao().all().firstOrNull { it.matches(senderAddress, displayName) }
            if (contact != null) {
                handleWatched(contact, displayName ?: senderAddress, body, timestampMillis, settings)
                return
            }
        }
        // Default: only the people on the watch list can alert. Everyone else is left alone.
        if (settings.onlyWatched) return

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
        if (settings.emailCopies && result.tier == ConfidenceTier.HIGH) {
            EmailRelay.send(context, "work", "Work text: ${entity.spokenSummary}".take(160), senderRecord?.displayName ?: displayName ?: senderAddress, body, listOfNotNull(entity.date, entity.time).joinToString(" · ").ifBlank { null }, entity.location)
        }
    }

    /* ---------------- FOMO: watched people (e.g. a scheduler) ---------------- */

    private suspend fun handleWatched(contact: com.salva.ivy.data.db.WatchedContactEntity, conversation: String, body: String, ts: Long, settings: IvySettings) {
        val address = "contact:${contact.id}"
        val dedupeKey = DedupeKey.forSms(address, ts, body)
        val dao = db.workAlertDao()
        if (dao.findByDedupeKey(dedupeKey) != null) return
        val shift = ShiftParser.parse(body)
        val name = contact.name
        val first = name.substringBefore(' ').ifBlank { name }
        Log.d(TAG, "Watched contact message: ${shift.kind}")
        val base = WorkAlertEntity(
            dedupeKey = dedupeKey, senderAddress = address, senderDisplayName = conversation, timestampMillis = ts,
            type = WorkType.OTHER_WORK, urgency = Urgency.LOW, confidence = 1f, tier = ConfidenceTier.MEDIUM,
            date = shift.date, time = shift.time, location = null, spokenSummary = "",
            messageText = body.take(1000), contactId = contact.id,
            startMillis = shift.startMillis, endMillis = shift.endMillis, role = shift.role, venue = shift.venue, client = shift.client
        )
        when (shift.kind) {
            ShiftParser.Kind.OFFER -> {
                val summary = shift.summary().ifBlank { body.take(120) }
                val entity = base.copy(
                    type = WorkType.SHIFT_OFFER, urgency = if (shift.urgent) Urgency.HIGH else Urgency.MEDIUM, tier = ConfidenceTier.HIGH,
                    location = listOfNotNull(shift.venue, shift.client?.let { "for $it" }).joinToString(" ").ifBlank { null },
                    spokenSummary = spokenOffer(first, shift, body), status = WorkAlertEntity.Status.OFFERED
                )
                val id = dao.insert(entity); if (id <= 0) return
                if (contact.priority == 2) alertDispatcher.dispatchSoftAlert(id, entity, settings) else alertDispatcher.dispatchFullAlert(id, entity, settings)
                val conflict = com.salva.ivy.fomo.Conflicts.describe(context, entity.copy(id = id))?.second
                if (settings.emailCopies) EmailRelay.send(context, "shift offer",
                    (if (shift.urgent) "URGENT shift offer: " else "Shift offer: ") + summary, name,
                    body + (conflict?.let { "\n\nCalendar: $it" } ?: ""),
                    listOfNotNull(shift.date, shift.time).joinToString(" · ").ifBlank { null }, entity.location)
                com.salva.ivy.fomo.FomoWidget.update(context)
            }
            ShiftParser.Kind.CANCELLED -> {
                val offer = dao.openOfferFrom(address, ts - 48L * 3600 * 1000)
                if (offer != null) {
                    if (!offer.acknowledged) alertDispatcher.stopFullAlert(offer.id)
                    dao.setStatus(offer.id, WorkAlertEntity.Status.CANCELLED)
                    com.salva.ivy.fomo.Reminders.cancelFor(context, offer.id)
                    com.salva.ivy.fomo.FomoWidget.update(context)
                }
                val what = offer?.let { listOfNotNull(it.date, it.time).joinToString(" · ") }.orEmpty()
                dao.insert(base.copy(status = WorkAlertEntity.Status.TEXT, spokenSummary = "$first withdrew" + (if (what.isNotBlank()) " $what" else ""), acknowledged = true))
                notifyInfo("$first: never mind" + (if (what.isNotBlank()) " ($what)" else ""), body, ts)
                if (settings.emailCopies) EmailRelay.send(context, "cancelled", "Cancelled by $first" + (if (what.isNotBlank()) ": $what" else ""), name, body, what.ifBlank { null }, offer?.location)
            }
            ShiftParser.Kind.CONFIRMED -> {
                val offer = dao.offerToConfirm(address, ts - 7L * 24 * 3600 * 1000)
                if (offer != null) {
                    dao.confirm(offer.id, ts)
                    com.salva.ivy.fomo.Reminders.cancelFor(context, offer.id)
                    com.salva.ivy.fomo.Reminders.shift(context, offer, settings.reminderLeadMinutes)
                }
                val start = offer?.startMillis; val end = offer?.endMillis
                val title = "Work: " + listOfNotNull(offer?.role, offer?.venue?.let { "at $it" }).joinToString(" ").ifBlank { "shift for $first" } + (offer?.client?.let { " ($it)" } ?: "")
                var added = false
                if (start != null && end != null && offer?.calendarAdded != true) added = CalendarWriter.add(context, title, start, end, offer?.venue, "Booked by $name.\n\"${offer?.messageText ?: ""}\"")
                if (added && offer != null) dao.markCalendarAdded(offer.id)
                com.salva.ivy.fomo.FomoWidget.update(context)
                val what = offer?.let { listOfNotNull(it.date, it.time).joinToString(" · ") }.orEmpty()
                dao.insert(base.copy(status = WorkAlertEntity.Status.TEXT, spokenSummary = "$first confirmed" + (if (what.isNotBlank()) " $what" else ""), acknowledged = true))
                val line = "$first confirmed" + (if (what.isNotBlank()) " $what" else "") + if (added) " · added to calendar" else ""
                notifyInfo(line, body, ts, calendar = if (!added && start != null && end != null) CalendarWriter.insertIntent(title, start, end, offer?.venue, "Booked by $name") else null)
                if (settings.emailCopies) EmailRelay.send(context, "scheduled", "Scheduled: " + (what.ifBlank { "shift with $first" }), name, body, what.ifBlank { null }, offer?.venue)
            }
            ShiftParser.Kind.CHANGED -> {
                val offer = dao.latestLiveOfferFrom(address, ts - 14L * 24 * 3600 * 1000)
                // A change often gives only new times; keep the original date in that case.
                val merged = if (offer != null && shift.date == null && offer.date != null) ShiftParser.parse("${offer.date} ${shift.time ?: ""}") else shift
                if (offer != null && (merged.startMillis != null || merged.time != null)) {
                    dao.reschedule(offer.id, merged.startMillis ?: offer.startMillis, merged.endMillis ?: offer.endMillis, merged.date ?: offer.date, merged.time ?: offer.time)
                    dao.getById(offer.id)?.let { updated ->
                        if (updated.status == WorkAlertEntity.Status.SCHEDULED) {
                            com.salva.ivy.fomo.Reminders.cancelFor(context, offer.id)
                            com.salva.ivy.fomo.Reminders.shift(context, updated, settings.reminderLeadMinutes)
                        }
                    }
                }
                val what = listOfNotNull(merged.date, merged.time).joinToString(" · ")
                val entity = base.copy(status = WorkAlertEntity.Status.TEXT, spokenSummary = "$first changed the time" + (if (what.isNotBlank()) " to $what" else ""))
                val id = dao.insert(entity); if (id <= 0) return
                alertDispatcher.dispatchSoftAlert(id, entity, settings)
                notifyInfo("Time change from $first" + (if (what.isNotBlank()) ": $what" else ""), body + if (offer?.calendarAdded == true) "\nUpdate the calendar entry too." else "", ts)
                if (settings.emailCopies) EmailRelay.send(context, "time change", "Time change from $first" + (if (what.isNotBlank()) ": $what" else ""), name, body, what.ifBlank { null }, offer?.venue)
                com.salva.ivy.fomo.FomoWidget.update(context)
            }
            ShiftParser.Kind.OTHER -> {
                // Any other text from a watched person still gets noticed — one heads-up and one spoken line.
                val entity = base.copy(status = WorkAlertEntity.Status.TEXT, spokenSummary = "$first texted: " + body.take(140))
                val id = dao.insert(entity); if (id <= 0) return
                alertDispatcher.dispatchSoftAlert(id, entity, settings)
                if (settings.emailCopies) EmailRelay.send(context, "text", "Text from $first", name, body, null, null)
            }
        }
    }

    private fun spokenOffer(first: String, s: ShiftParser.Shift, body: String): String {
        val parts = listOfNotNull(
            if (s.urgent) "Urgent" else null,
            "$first asks if you're available",
            s.date, s.time?.let { spokenTime(it) }, s.role, s.venue?.let { "at $it" }, s.client?.let { "for $it" }
        )
        return if (s.date == null && s.time == null && s.venue == null) "$first: ${body.take(120)}" else parts.joinToString(", ")
    }

    /** "9a–2p" -> "9 AM to 2 PM" so text-to-speech reads it naturally. */
    private fun spokenTime(t: String): String = t.replace("–", " to ")
        .replace(Regex("(\\d)\\s*a\\.?m?\\.?\\b", RegexOption.IGNORE_CASE), "$1 AM")
        .replace(Regex("(\\d)\\s*p\\.?m?\\.?\\b", RegexOption.IGNORE_CASE), "$1 PM")

    private fun notifyInfo(title: String, text: String, ts: Long, calendar: android.content.Intent? = null) {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        val b = androidx.core.app.NotificationCompat.Builder(context, com.salva.ivy.alert.NotificationChannels.QUIET_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setWhen(ts).setAutoCancel(true)
        if (calendar != null) b.addAction(0, "ADD TO CALENDAR", android.app.PendingIntent.getActivity(context, (ts % 100000).toInt(), calendar, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
        try { nm.notify((ts % Int.MAX_VALUE).toInt(), b.build()) } catch (_: SecurityException) { }
    }

    private val seen = java.util.LinkedHashMap<Int, Long>()

    /** Returns false if the same text was handled in the last 3 minutes (SMS + notification twins, notification re-posts). */
    @Synchronized private fun recentlySeen(body: String): Boolean {
        val now = System.currentTimeMillis(); val h = body.trim().hashCode()
        seen.entries.removeIf { now - it.value > 180_000 }
        if (seen.containsKey(h)) return false
        seen[h] = now; return true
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
