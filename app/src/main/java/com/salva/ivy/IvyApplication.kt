package com.salva.ivy

import android.app.Application
import com.salva.ivy.alert.DefaultAlertDispatcher
import com.salva.ivy.alert.NotificationChannels
import com.salva.ivy.classifier.RuleBasedWorkClassifier
import com.salva.ivy.classifier.WorkClassifier
import com.salva.ivy.data.settings.SettingsRepository
import com.salva.ivy.sms.ConversationContextProvider
import com.salva.ivy.sms.SmsPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Deliberately no DI framework (Hilt/Koin): IVY has a handful of singletons
 * with simple, acyclic dependencies, so a hand-rolled container keeps the
 * build simpler with no behavioral difference. If the object graph grows,
 * Hilt is the natural next step — nothing here fights against adding it.
 */
class IvyApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }

    private val classifier: WorkClassifier by lazy {
        RuleBasedWorkClassifier(thresholds = {
            // Cheap sync read of current thresholds; classification happens on
            // every SMS so we avoid a suspend hop here via a cached value.
            runBlocking { settingsRepository.settingsFlow.first().thresholds }
        })
    }

    private val contextProvider by lazy { ConversationContextProvider(this) }
    private val alertDispatcher by lazy { DefaultAlertDispatcher(this) }

    val smsPipeline: SmsPipeline by lazy {
        SmsPipeline(this, classifier, contextProvider, settingsRepository, alertDispatcher)
    }

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
    }
}
