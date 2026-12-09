package com.salva.ivy.fomo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.salva.ivy.IvyApplication
import com.salva.ivy.R
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FomoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = FomoWidget.update(context)
}

/** Fills the home-screen widget: armed/paused, pending offers, next confirmed shift. */
object FomoWidget {
    fun update(context: Context) {
        val app = context.applicationContext as? IvyApplication ?: return
        app.applicationScope.launch {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, FomoWidgetProvider::class.java))
                if (ids.isEmpty()) return@launch
                val dao = AppDatabase.get(context).workAlertDao()
                val settings = app.settingsRepository.settingsFlow.first()
                val now = System.currentTimeMillis()
                val next = dao.nextScheduled(now)
                val pending = dao.observeOffers().first().count { it.isOpenOffer }
                val armed = settings.workAlertsEnabled && MessagesListener.isEnabled(context)

                val v = RemoteViews(context.packageName, R.layout.widget_fomo)
                v.setTextViewText(R.id.widget_status, when { !settings.workAlertsEnabled -> "PAUSED"; armed -> "ARMED"; else -> "CHECK SETUP" })
                if (pending > 0) {
                    v.setTextViewText(R.id.widget_label, "NEEDS YOUR ANSWER")
                    v.setTextViewText(R.id.widget_when, "$pending open offer${if (pending > 1) "s" else ""}")
                    v.setTextViewText(R.id.widget_where, "Tap to answer")
                } else if (next != null) {
                    val day = next.startMillis?.let { SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(it)) } ?: next.date
                    v.setTextViewText(R.id.widget_label, "NEXT SHIFT")
                    v.setTextViewText(R.id.widget_when, listOfNotNull(day, next.time).joinToString(" · "))
                    v.setTextViewText(R.id.widget_where, listOfNotNull(next.role, next.venue?.let { "at $it" }, next.client?.let { "($it)" }).joinToString(" "))
                } else {
                    v.setTextViewText(R.id.widget_label, "NEXT SHIFT")
                    v.setTextViewText(R.id.widget_when, "Nothing booked")
                    v.setTextViewText(R.id.widget_where, if (armed) "Watching for offers" else "Open FoMo\\ to finish setup")
                }
                v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                mgr.updateAppWidget(ids, v)
            } catch (_: Exception) { }
        }
    }
}
