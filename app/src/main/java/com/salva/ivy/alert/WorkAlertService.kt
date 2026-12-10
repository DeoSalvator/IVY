package com.salva.ivy.alert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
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
    private var currentAlertId = -1L
    private var ringingSince = 0L
    private var screenReceiver: BroadcastReceiver? = null
    private var wakeLock: PowerManager.WakeLock? = null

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
        if (intent?.action == ACTION_SNOOZE) {
            snooze(alertId)
            return START_NOT_STICKY
        }
        startRinging(alertId, delayFirst = 0L)
        return START_REDELIVER_INTENT
    }

    /** Rings (after an optional snooze delay) until acknowledged, snoozed again, or out of time. */
    private fun startRinging(alertId: Long, delayFirst: Long) {

        val db = AppDatabase.get(applicationContext)
        val settingsRepo = (applicationContext as IvyApplication).settingsRepository

        job?.cancel()
        currentAlertId = alertId
        job = scope.launch {
            val entity = db.workAlertDao().getById(alertId) ?: run { stopSelf(); return@launch }
            val settings = settingsRepo.settingsFlow.first()

            if (delayFirst > 0) {
                startForeground(alertId.toInt(), dispatcher.buildSnoozedNotification(alertId, entity, System.currentTimeMillis() + delayFirst))
                kotlinx.coroutines.delay(delayFirst)
                if (db.workAlertDao().isAcknowledged(alertId) == true) { stopSelf(); return@launch }
            }
            startForeground(alertId.toInt(), dispatcher.buildNotification(alertId, entity, full = true))
            beginPowerButtonWatch()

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
            endPowerButtonWatch()
            stopSelf()
        }
    }

    /**
     * While ringing: keep the screen lit and treat a power-button press (screen turning off)
     * as "I got the message". A short grace period ignores the screen flicker of the alert itself.
     */
    private fun beginPowerButtonWatch() {
        ringingSince = System.currentTimeMillis()
        if (wakeLock == null) {
            @Suppress("DEPRECATION")
            wakeLock = getSystemService<PowerManager>()?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "fomo:ringing"
            )?.apply { setReferenceCounted(false); acquire(30 * 60_000L) }
        }
        if (screenReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action != Intent.ACTION_SCREEN_OFF) return
                if (System.currentTimeMillis() - ringingSince < 1_500) return
                val id = currentAlertId
                if (id >= 0) scope.launch { acknowledge(id) }
            }
        }
        screenReceiver = r
        registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    private fun endPowerButtonWatch() {
        screenReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        screenReceiver = null
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
        wakeLock = null
    }

    private fun stopSound() {
        try { ringtone?.stop() } catch (_: Exception) { }
        ttsEngine.stopNow()
        val v = getVibrator(); try { v?.cancel() } catch (_: Exception) { }
    }

    private fun snooze(alertId: Long) {
        job?.cancel()
        stopSound()
        endPowerButtonWatch()
        startRinging(alertId, delayFirst = SNOOZE_MINUTES * 60_000L)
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
        job?.cancel()
        stopSound()
        endPowerButtonWatch()
        val db = AppDatabase.get(applicationContext)
        db.workAlertDao().acknowledge(alertId, System.currentTimeMillis())
        stopForeground(STOP_FOREGROUND_REMOVE)
        val nm = NotificationManagerCompat.from(applicationContext)
        nm.cancel(alertId.toInt())
        // An offer still needs an answer: leave a quiet notification with the reply buttons.
        val e = db.workAlertDao().getById(alertId)
        if (e != null && e.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER && e.contactId != null && e.isOpenOffer) {
            try { nm.notify(alertId.toInt(), dispatcher.buildNotification(alertId, e, full = false)) } catch (_: SecurityException) { }
        }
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
        stopSound()
        endPowerButtonWatch()
        ttsEngine.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_ALERT_ID = "extra_alert_id"
        const val ACTION_ACKNOWLEDGE = "com.salva.ivy.action.ACKNOWLEDGE"
        const val ACTION_SNOOZE = "com.salva.ivy.action.SNOOZE"
        const val SNOOZE_MINUTES = 5L

        fun intent(context: Context, alertId: Long, action: String) =
            Intent(context, WorkAlertService::class.java).setAction(action).putExtra(EXTRA_ALERT_ID, alertId)
    }
}
