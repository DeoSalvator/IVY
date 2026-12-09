package com.salva.ivy.fomo

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.TimeZone

/** Puts a confirmed shift into the phone's main calendar (with a 1-hour and a day-before reminder). */
object CalendarWriter {
    private const val TAG = "FOMO/Calendar"

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Returns true when the event was written straight into the calendar. */
    fun add(context: Context, title: String, start: Long, end: Long, location: String?, notes: String): Boolean {
        if (!hasPermission(context)) return false
        return try {
            val cr = context.contentResolver
            val calId = cr.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL),
                "${CalendarContract.Calendars.VISIBLE}=1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
                null, "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return false

            // Don't add the same shift twice.
            cr.query(
                CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events._ID),
                "${CalendarContract.Events.CALENDAR_ID}=? AND ${CalendarContract.Events.DTSTART}=? AND ${CalendarContract.Events.TITLE}=? AND ${CalendarContract.Events.DELETED}=0",
                arrayOf(calId.toString(), start.toString(), title), null
            )?.use { if (it.count > 0) return true }

            val uri = cr.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, start)
                put(CalendarContract.Events.DTEND, end)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
                put(CalendarContract.Events.DESCRIPTION, notes)
                put(CalendarContract.Events.HAS_ALARM, 1)
            }) ?: return false
            val eventId = uri.lastPathSegment?.toLongOrNull() ?: return true
            for (minutes in listOf(60, 24 * 60)) {
                cr.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, minutes)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
            }
            true
        } catch (t: Throwable) { Log.e(TAG, "Calendar insert failed", t); false }
    }

    /** Calendar app's own "new event" screen, prefilled — used when FOMO has no calendar permission. */
    fun insertIntent(title: String, start: Long, end: Long, location: String?, notes: String): Intent =
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, location ?: "")
            .putExtra(CalendarContract.Events.DESCRIPTION, notes)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
