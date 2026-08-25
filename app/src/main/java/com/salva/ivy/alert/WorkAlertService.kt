package com.salva.ivy.alert

import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import com.salva.ivy.IvyApplication
import com.salva.ivy.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Runs ONLY while a HIGH-confidence work alert is actively ringing/speaking and
 * unacknowledged. Starts itself as a foreground service (mediaPlayback type) so
 * Android does not kill audio/TTS mid-alert; stops itself the moment the alert
 * is acknowledged, hits its repeat cap, or the user opens the message. This is
 * not a persistent background service — it has no reason to run between alerts.
 */
class WorkAlertService : Service() {

    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var dispatcher: DefaultAlertDispatcher
    private lateinit var ttsEngine: TextToSpeechEngine

    override fun onCreate() {
        super.onCreate()
        dispatcher = DefaultAlertDispatcher(applicationContext)
        ttsEngine = TextToSpeechEngine(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alertId = intent?.getLongExtra(EXTRA_ALERT_ID, -1L) ?: -1L
        if (alertId < 0) { stopSelf(); return START_NOT_STICKY }

        if (intent?.action == ACTION_ACKNOWLEDGE) {
            scope.launch { acknowledge(alertId) }
            return START_NOT_STICKY
        }

        val db = AppDatabase.get(applicationContext)
        val settingsRepo = (applicationContext as IvyApplication).settingsRepository

        job?.cancel()
        job = scope.launch {
            val entity = db.workAlertDao().getById(alertId) ?: run { stopSelf(); return@launch }
            val settings = settingsRepo.settingsFlow.first()

            startForeground(alertId.toInt(), dispatcher.buildNotification(alertId, entity, full = true))

            val vibrator = getVibrator()
            var repeats = 0
            while (repeats < settings.alertMaxRepeats) {
                if (db.workAlertDao().isAcknowledged(alertId) == true) break

                vibrator?.let {
                    val pattern = longArrayOf(0, 400, 200, 400, 200, 400)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        it.vibrate(VibrationEffect.createWaveform(pattern, -1))
                    }
                }
                if (settings.voiceAlertsEnabled) {
                    ttsEngine.speakBlocking(
                        dispatcher.spokenLine(entity, settings),
                        settings.alertVolumePercent / 100f
                    ).collect { }
                }

                repeats++
                if (db.workAlertDao().isAcknowledged(alertId) == true) break
                kotlinx.coroutines.delay(settings.alertRepeatIntervalSeconds * 1000L)
            }
            stopSelf()
        }
        return START_REDELIVER_INTENT
    }

    private suspend fun acknowledge(alertId: Long) {
        val db = AppDatabase.get(applicationContext)
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis())
        NotificationManagerCompat.from(applicationContext).cancel(alertId.toInt())
        stopSelf()
    }

    private fun getVibrator(): Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (getSystemService<VibratorManager>())?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        getSystemService<Vibrator>()
    }

    override fun onDestroy() {
        job?.cancel()
        ttsEngine.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_ALERT_ID = "extra_alert_id"
        const val ACTION_ACKNOWLEDGE = "com.salva.ivy.action.ACKNOWLEDGE"
    }
}
