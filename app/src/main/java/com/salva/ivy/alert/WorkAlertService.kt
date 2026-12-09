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

            val contact = entity.contactId?.let { db.watchedDao().get(it) }
            val volume = (contact?.volume ?: settings.alertVolumePercent) / 100f
            val urgent = contact == null || contact.priority == 0
            val deadline = System.currentTimeMillis() + settings.persistentMinutes * 60_000L
            val maxRepeats = if (contact != null && urgent) Int.MAX_VALUE else settings.alertMaxRepeats.coerceAtLeast(2)
            val interval = if (contact != null && urgent) 6_000L else settings.alertRepeatIntervalSeconds * 1000L
            val tone = toneFor(contact?.sound ?: 0)

            val vibrator = getVibrator()
            var repeats = 0
            while (repeats < maxRepeats && System.currentTimeMillis() < deadline) {
                if (db.workAlertDao().isAcknowledged(alertId) == true) break

                vibrator?.let {
                    val pattern = longArrayOf(0, 400, 200, 400, 200, 400)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        it.vibrate(VibrationEffect.createWaveform(pattern, -1))
                    }
                }
                tone?.let { playTone(it, volume) }
                if (db.workAlertDao().isAcknowledged(alertId) == true) break
                if (settings.voiceAlertsEnabled) {
                    ttsEngine.speakBlocking(dispatcher.spokenLine(entity, settings), volume).collect { }
                }

                repeats++
                if (db.workAlertDao().isAcknowledged(alertId) == true) break
                kotlinx.coroutines.delay(interval)
            }
            stopSelf()
        }
        return START_REDELIVER_INTENT
    }

    private var ringtone: android.media.Ringtone? = null

    private fun toneFor(sound: Int): android.net.Uri? = when (sound) {
        3 -> null
        1 -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
        2 -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        else -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
    }

    /** Plays the tone on the ALARM stream (audible on silent / vibrate) for about four seconds. */
    private suspend fun playTone(uri: android.net.Uri, volume: Float) {
        try {
            val r = android.media.RingtoneManager.getRingtone(applicationContext, uri) ?: return
            r.audioAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) { r.volume = volume.coerceIn(0.05f, 1f); r.isLooping = true }
            ringtone = r
            r.play()
            kotlinx.coroutines.delay(4_000)
            r.stop()
        } catch (_: Exception) { }
    }

    private suspend fun acknowledge(alertId: Long) {
        try { ringtone?.stop() } catch (_: Exception) { }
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
        try { ringtone?.stop() } catch (_: Exception) { }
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
