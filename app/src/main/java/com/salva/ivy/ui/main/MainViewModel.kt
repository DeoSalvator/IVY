package com.salva.ivy.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.DefaultAlertDispatcher
import com.salva.ivy.classifier.ConfidenceTier
import com.salva.ivy.classifier.Urgency
import com.salva.ivy.classifier.WorkType
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WatchedContactEntity
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.settings.IvySettings
import com.salva.ivy.fomo.ReplyActions
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Income(val expected: Double, val paid: Double, val hours: Double)

data class Stats(val offers30d: Int, val accepted30d: Int, val scheduledUpcoming: Int, val cancelled30d: Int)

class MainViewModel(private val app: IvyApplication) : ViewModel() {

    private val db = AppDatabase.get(app)
    private val dispatcher = DefaultAlertDispatcher(app)

    val settings: StateFlow<IvySettings> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IvySettings())

    /** Every shift offer, oldest start first. */
    val offers: StateFlow<List<WorkAlertEntity>> = db.workAlertDao().observeOffers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Everything from watched people plus offers, newest first. */
    val activity: StateFlow<List<WorkAlertEntity>> = db.workAlertDao().observeActivity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val alerts: StateFlow<List<WorkAlertEntity>> = db.workAlertDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val contacts: StateFlow<List<WatchedContactEntity>> = db.watchedDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val stats: StateFlow<Stats> = db.workAlertDao().observeOffers().map { list ->
        val since = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
        val now = System.currentTimeMillis()
        val recent = list.filter { it.timestampMillis >= since }
        Stats(
            offers30d = recent.size,
            accepted30d = recent.count { it.status == WorkAlertEntity.Status.REPLIED_YES || it.status == WorkAlertEntity.Status.SCHEDULED },
            scheduledUpcoming = list.count { it.status == WorkAlertEntity.Status.SCHEDULED && (it.endMillis ?: 0) > now },
            cancelled30d = recent.count { it.status == WorkAlertEntity.Status.CANCELLED }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Stats(0, 0, 0, 0))

    fun setWorkAlertsEnabled(enabled: Boolean) = viewModelScope.launch { app.settingsRepository.setWorkAlertsEnabled(enabled) }

    fun respond(alertId: Long, yes: Boolean) = viewModelScope.launch { ReplyActions.respond(app, alertId, yes) }

    fun setStatus(alertId: Long, status: String) = viewModelScope.launch {
        if (status == WorkAlertEntity.Status.CANCELLED || status == WorkAlertEntity.Status.REPLIED_NO) com.salva.ivy.fomo.Reminders.cancelFor(app, alertId)
        db.workAlertDao().setStatus(alertId, status)
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis())
        androidx.core.app.NotificationManagerCompat.from(app).cancel(alertId.toInt())
    }

    fun acknowledge(alertId: Long) = viewModelScope.launch {
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis())
        androidx.core.app.NotificationManagerCompat.from(app).cancel(alertId.toInt())
    }

    fun addContact(name: String, phones: List<String>, lookupKey: String?) = viewModelScope.launch {
        val clean = phones.map { p -> p.filter { it.isDigit() }.takeLast(10) }.filter { it.length >= 7 }.distinct()
        val existing = db.watchedDao().all().firstOrNull { (lookupKey != null && it.lookupKey == lookupKey) || it.name.equals(name.trim(), ignoreCase = true) }
        if (existing != null) db.watchedDao().update(existing.copy(name = name.trim(), phones = (existing.phoneList() + clean).distinct().joinToString(","), lookupKey = lookupKey ?: existing.lookupKey))
        else db.watchedDao().insert(WatchedContactEntity(name = name.trim(), phones = clean.joinToString(","), lookupKey = lookupKey))
    }

    fun removeContact(id: Long) = viewModelScope.launch { db.watchedDao().delete(id) }

    fun updateContact(c: WatchedContactEntity) = viewModelScope.launch { db.watchedDao().update(c) }

    fun observeShift(id: Long) = db.workAlertDao().observeById(id)

    fun historyFor(c: WatchedContactEntity) = db.workAlertDao().observeFrom(c.id, "contact:${c.id}")

    fun setPaid(id: Long, paid: Boolean) = viewModelScope.launch { db.workAlertDao().setPaid(id, paid); com.salva.ivy.fomo.FomoWidget.update(app) }

    fun setRate(id: Long, rate: Double?) = viewModelScope.launch { db.workAlertDao().setRate(id, rate) }

    fun respondCustom(id: Long, text: String) = viewModelScope.launch {
        ReplyActions.respondWith(app, id, text, WorkAlertEntity.Status.REPLIED_CUSTOM)
    }

    fun confirm(id: Long) = viewModelScope.launch {
        db.workAlertDao().confirm(id, System.currentTimeMillis())
        db.workAlertDao().getById(id)?.let { com.salva.ivy.fomo.Reminders.shift(app, it, settings.value.reminderLeadMinutes) }
        com.salva.ivy.fomo.FomoWidget.update(app)
    }

    fun addToCalendar(id: Long) = viewModelScope.launch {
        val a = db.workAlertDao().getById(id) ?: return@launch
        val s = a.startMillis ?: return@launch; val e = a.endMillis ?: return@launch
        val title = "Work: " + listOfNotNull(a.role, a.venue?.let { "at $it" }).joinToString(" ").ifBlank { "shift" } + (a.client?.let { " ($it)" } ?: "")
        if (com.salva.ivy.fomo.CalendarWriter.add(app, title, s, e, a.venue, a.messageText ?: "")) db.workAlertDao().markCalendarAdded(id)
        else app.startActivity(com.salva.ivy.fomo.CalendarWriter.insertIntent(title, s, e, a.venue, a.messageText ?: ""))
    }

    /** Hourly rate for a shift: its own, else its person's, else the default (0 = untracked). */
    fun rateFor(a: WorkAlertEntity, contacts: List<WatchedContactEntity>, s: IvySettings): Double =
        a.rate ?: contacts.firstOrNull { it.id == a.contactId }?.rate ?: s.defaultRate.toDouble()

    fun payFor(a: WorkAlertEntity, contacts: List<WatchedContactEntity>, s: IvySettings): Double? =
        a.hours?.let { h -> rateFor(a, contacts, s).takeIf { it > 0 }?.let { it * h } }

    /** Confirmed shifts that start this calendar month. */
    fun income(offers: List<WorkAlertEntity>, contacts: List<WatchedContactEntity>, s: IvySettings): Income {
        val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }
        val from = c.timeInMillis; c.add(java.util.Calendar.MONTH, 1); val to = c.timeInMillis
        val month = offers.filter { it.status == WorkAlertEntity.Status.SCHEDULED && (it.startMillis ?: 0) in from until to }
        return Income(
            expected = month.sumOf { payFor(it, contacts, s) ?: 0.0 },
            paid = month.filter { it.paid }.sumOf { payFor(it, contacts, s) ?: 0.0 },
            hours = month.sumOf { it.hours ?: 0.0 }
        )
    }

    /** Simulates a plain work alert end to end (volume, speech, vibration, lock screen, DND). */
    fun triggerTestAlert() = viewModelScope.launch {
        val entity = WorkAlertEntity(
            dedupeKey = "test-${System.currentTimeMillis()}", senderAddress = "TEST", senderDisplayName = "FOMO Test",
            timestampMillis = System.currentTimeMillis(), type = WorkType.OTHER_WORK, urgency = Urgency.HIGH,
            confidence = 0.97f, tier = ConfidenceTier.HIGH, date = "today", time = "3 PM", location = "Test Venue",
            spokenSummary = "This is a test. FOMO can wake you up.", status = WorkAlertEntity.Status.TEXT
        )
        val id = db.workAlertDao().insert(entity)
        dispatcher.dispatchFullAlert(id, entity, app.settingsRepository.settingsFlow.first())
    }

    /** Runs a realistic offer from the first watched person through the whole path (parse, alarm, email). */
    fun triggerWatchedTest() = viewModelScope.launch {
        val who = db.watchedDao().all().firstOrNull()?.name ?: return@launch
        val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, 2) }
        val day = java.text.SimpleDateFormat("MMM d", java.util.Locale.US).format(c.time)
        val n = (System.currentTimeMillis() / 1000 % 100).toInt()
        app.smsPipeline.onIncoming(who, who, "TEST $n: are you available $day, 9a-2p av tech at Loews for Encore?", System.currentTimeMillis(), fromNotification = true)
    }
}

class MainViewModelFactory(private val app: IvyApplication) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(app) as T
}
