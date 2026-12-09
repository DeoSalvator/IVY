package com.salva.ivy.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.DefaultAlertDispatcher
import com.salva.ivy.classifier.ConfidenceTier
import com.salva.ivy.classifier.Urgency
import com.salva.ivy.classifier.WorkType
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.FeedbackEntity
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.settings.IvySettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(private val app: IvyApplication) : ViewModel() {

    private val db = AppDatabase.get(app)
    private val dispatcher = DefaultAlertDispatcher(app)

    val settings: StateFlow<IvySettings> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IvySettings())

    val alerts: StateFlow<List<WorkAlertEntity>> = db.workAlertDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val latestAlert: StateFlow<WorkAlertEntity?> = db.workAlertDao().observeLatest()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setWorkAlertsEnabled(enabled: Boolean) = viewModelScope.launch {
        app.settingsRepository.setWorkAlertsEnabled(enabled)
    }

    fun acknowledge(alertId: Long) = viewModelScope.launch {
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis())
        androidx.core.app.NotificationManagerCompat.from(app).cancel(alertId.toInt())
    }

    fun submitFeedback(alertId: Long, wasCorrect: Boolean) = viewModelScope.launch {
        db.feedbackDao().insert(
            FeedbackEntity(alertId = alertId, wasCorrect = wasCorrect, timestampMillis = System.currentTimeMillis())
        )
        // If the user says "NOT WORK", nudge that sender toward NORMAL so an
        // isolated false positive doesn't need repeated correction. This mirrors
        // the spec: sender history informs, but never single-handedly decides.
        if (!wasCorrect) {
            val alert = db.workAlertDao().getById(alertId) ?: return@launch
            db.senderDao().get(alert.senderAddress)?.let {
                if (it.classification == com.salva.ivy.classifier.SenderClassification.UNKNOWN) {
                    db.senderDao().setClassification(alert.senderAddress, com.salva.ivy.classifier.SenderClassification.NORMAL)
                }
            }
        }
    }

    /** TEST WORK ALERT: simulates a qualifying HIGH-confidence message end to end
     *  (volume, speech, vibration, notification, lock-screen, DND behavior) without
     *  needing a real SMS to arrive. */
    fun triggerTestAlert() = viewModelScope.launch {
        val entity = WorkAlertEntity(
            dedupeKey = "test-${System.currentTimeMillis()}",
            senderAddress = "TEST",
            senderDisplayName = "FOMO Test",
            timestampMillis = System.currentTimeMillis(),
            type = WorkType.SHIFT_OFFER,
            urgency = Urgency.HIGH,
            confidence = 0.97f,
            tier = ConfidenceTier.HIGH,
            date = "today",
            time = "3 PM",
            location = "Test Venue",
            spokenSummary = "Shift available today at 3 PM. Test Venue."
        )
        val id = db.workAlertDao().insert(entity)
        val currentSettings = app.settingsRepository.settingsFlow.first()
        dispatcher.dispatchFullAlert(id, entity, currentSettings)
    }

    /** Runs a realistic text from the first watched person through the whole FOMO path
     *  (parse, alarm, email copy). Replies can't be sent from a test — there's no real chat. */
    fun triggerWatchedTest() = viewModelScope.launch {
        val s = app.settingsRepository.settingsFlow.first()
        val who = s.watchList().firstOrNull() ?: "Shawn Hayes"
        val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, 2) }
        val day = java.text.SimpleDateFormat("MMM d", java.util.Locale.US).format(c.time)
        val n = (System.currentTimeMillis() / 1000 % 60).toInt()
        app.smsPipeline.onIncoming(who, who, "TEST $n: are you available $day, 9a-2p av tech at Loews for Encore?", System.currentTimeMillis(), fromNotification = true)
    }
}

class MainViewModelFactory(private val app: IvyApplication) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(app) as T
}
