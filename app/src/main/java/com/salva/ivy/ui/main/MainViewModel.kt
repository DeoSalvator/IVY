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
