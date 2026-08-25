package com.salva.ivy.util

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService

object PermissionStatus {
    fun hasReceiveSms(context: Context) = granted(context, android.Manifest.permission.RECEIVE_SMS)
    fun hasReadSms(context: Context) = granted(context, android.Manifest.permission.READ_SMS)

    fun hasNotifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            granted(context, android.Manifest.permission.POST_NOTIFICATIONS)
        } else true // no runtime permission needed pre-33

    fun hasDndPolicyAccess(context: Context): Boolean {
        val nm = context.getSystemService<NotificationManager>() ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService<PowerManager>() ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
