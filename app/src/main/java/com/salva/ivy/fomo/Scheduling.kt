package com.salva.ivy.fomo

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.salva.ivy.alert.NotificationChannels
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Busy events in the phone's calendars that overlap a shift. */
object Conflicts {
    data class Busy(val title: String, val start: Long, val end: Long)

    fun find(context: Context, start: Long?, end: Long?): List<Busy>? {
        if (start == null || end == null || !CalendarWriter.hasPermission(context)) return null
        return try {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                android.content.ContentUris.appendId(it, start - 1); android.content.ContentUris.appendId(it, end + 1)
            }.build()
            val out = mutableListOf<Busy>()
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.AVAILABILITY),
                null, null, CalendarContract.Instances.BEGIN
            )?.use { c ->
                while (c.moveToNext()) {
                    val b = c.getLong(1); val e = c.getLong(2)
                    val allDay = c.getInt(3) == 1; val free = c.getInt(4) == CalendarContract.Events.AVAILABILITY_FREE
                    if (allDay || free || b >= end || e <= start) continue
                    out += Busy(c.getString(0) ?: "Busy", b, e)
                }
            }
            out
        } catch (_: Exception) { null }
    }

    /** "No calendar conflicts" / "Conflicts with Rehearsal (2–4 PM)" / null when the time or calendar is unknown. */
    fun describe(context: Context, a: WorkAlertEntity): Pair<Boolean, String>? {
        val list = find(context, a.startMillis, a.endMillis) ?: return null
        // Don't count the shift's own calendar entry once it's been added.
        val others = list.filterNot { it.start == a.startMillis && it.title.startsWith("Work:") }
        if (others.isEmpty()) return true to "No calendar conflicts"
        val f = SimpleDateFormat("h:mm a", Locale.US)
        val first = others.first()
        return false to "Conflicts with ${first.title} (${f.format(Date(first.start))}–${f.format(Date(first.end))})" + if (others.size > 1) " +${others.size - 1} more" else ""
    }
}

/** Follow-up and shift reminders, scheduled with WorkManager so they survive restarts. */
object Reminders {
    fun followUp(context: Context, alertId: Long, hours: Int) {
        if (hours <= 0) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "followup-$alertId", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                .setInputData(workDataOf("id" to alertId, "kind" to "followup")).build()
        )
    }

    fun shift(context: Context, a: WorkAlertEntity, leadMinutes: Int) {
        val start = a.startMillis ?: return
        if (leadMinutes <= 0) return
        val wm = WorkManager.getInstance(context)
        for ((tag, lead) in listOf("lead" to leadMinutes.toLong(), "soon" to 30L).distinctBy { it.second }) {
            val at = start - lead * 60_000
            val delay = at - System.currentTimeMillis()
            if (delay <= 0) continue
            wm.enqueueUniqueWork(
                "shift-${a.id}-$tag", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf("id" to a.id, "kind" to "shift", "lead" to lead)).build()
            )
        }
    }

    fun cancelFor(context: Context, alertId: Long) {
        val wm = WorkManager.getInstance(context)
        listOf("followup-$alertId", "shift-$alertId-lead", "shift-$alertId-soon").forEach { wm.cancelUniqueWork(it) }
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong("id", -1); if (id < 0) return Result.success()
        val a = AppDatabase.get(applicationContext).workAlertDao().getById(id) ?: return Result.success()
        val who = a.senderDisplayName?.substringBefore(' ') ?: "They"
        val whenTxt = listOfNotNull(a.date, a.time).joinToString(" · ")
        val (title, text) = when (inputData.getString("kind")) {
            "followup" -> {
                if (a.status != Status.REPLIED_YES && a.status != Status.REPLIED_CUSTOM) return Result.success()
                "No confirmation yet" to "$who hasn't confirmed $whenTxt. You said yes — check in so the slot isn't lost."
            }
            else -> {
                if (a.status != Status.SCHEDULED) return Result.success()
                val lead = inputData.getLong("lead", 0)
                "Shift in ${if (lead >= 60) "${lead / 60} h${if (lead % 60 > 0) " ${lead % 60} min" else ""}" else "$lead min"}" to
                    listOfNotNull(a.role, a.venue?.let { "at $it" }, a.time).joinToString(" · ")
            }
        }
        val open = PendingIntent.getActivity(applicationContext, (id % 100000).toInt() + 7_000_000,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_ALERT_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(applicationContext, NotificationChannels.QUIET_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH).build()
        try { applicationContext.getSystemService(NotificationManager::class.java)?.notify((id % 100000).toInt() + 50_000, n) } catch (_: SecurityException) { }
        return Result.success()
    }
}
