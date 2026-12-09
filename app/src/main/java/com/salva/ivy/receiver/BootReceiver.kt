package com.salva.ivy.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.salva.ivy.alert.NotificationChannels

/**
 * IVY needs no persistent process or scheduled work to keep receiving SMS —
 * the manifest-registered SmsReceiver is re-registered by the OS automatically
 * after boot, same as any other manifest receiver. This receiver's only job is
 * to make sure notification channels exist again post-reboot/app-update (they
 * are otherwise created lazily by IvyApplication.onCreate, which also runs on
 * first launch after boot — this just avoids depending on that ordering).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        NotificationChannels.ensureCreated(context)
        // Recover monitoring after a restart.
        try { android.service.notification.NotificationListenerService.requestRebind(android.content.ComponentName(context, com.salva.ivy.fomo.MessagesListener::class.java)) } catch (_: Exception) { }
        com.salva.ivy.fomo.FomoWidget.update(context)
    }
}
