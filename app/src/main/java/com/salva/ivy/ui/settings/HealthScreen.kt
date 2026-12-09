package com.salva.ivy.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.fomo.CalendarWriter
import com.salva.ivy.fomo.EmailRelay
import com.salva.ivy.fomo.MessagesListener
import com.salva.ivy.fomo.ReplyRegistry
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.home.rememberResumeTick
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*
import com.salva.ivy.util.PermissionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private enum class Level { READY, WARN, FAIL, CHECKING }
private data class Check(val name: String, val level: Level, val detail: String, val fix: ((Context) -> Unit)? = null)

@Composable
fun HealthScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val contacts by vm.contacts.collectAsState()
    val settings by vm.settings.collectAsState()
    var email by remember { mutableStateOf(Level.CHECKING to "Checking…") }
    var voice by remember { mutableStateOf(Level.CHECKING to "Checking…") }

    LaunchedEffect(tick) {
        email = withContext(Dispatchers.IO) {
            val cfg = EmailRelay.config(ctx)
            when {
                !settings.emailCopies -> Level.WARN to "Turned off in Settings"
                cfg == null -> Level.FAIL to "Not set up in this build"
                else -> try {
                    val base = cfg.endpoint.substringBefore("/api/")
                    val c = (java.net.URL("$base/api/v1/health/live").openConnection() as java.net.HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
                    val code = c.responseCode; c.disconnect()
                    if (code == 200) Level.READY to "Server reachable · copies go to your inbox" else Level.WARN to "Server answered $code — copies will retry"
                } catch (_: Exception) { Level.WARN to "Offline right now — copies wait and send later" }
            }
        }
        voice = suspendCancellableCoroutine { cont ->
            var tts: TextToSpeech? = null
            tts = TextToSpeech(ctx.applicationContext) { status ->
                val r = if (status == TextToSpeech.SUCCESS) Level.READY to "Speech engine ready (plays on the alarm stream)" else Level.FAIL to "No speech engine — install Speech Services by Google"
                tts?.shutdown()
                if (cont.isActive) cont.resume(r)
            }
        }
    }

    val checks = remember(tick, email, voice, contacts, settings) {
        listOf(
            if (MessagesListener.isEnabled(ctx)) Check("Notification access", if (MessagesListener.connected) Level.READY else Level.WARN,
                if (MessagesListener.connected) "Reading chats (SMS, RCS, WhatsApp, Messenger, Teams…)" else "Granted — waiting for Android to connect it")
            else Check("Notification access", Level.FAIL, "Off — chats (RCS) are missed and one-tap replies can't work") { it.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            if (PermissionStatus.hasDndPolicyAccess(ctx)) Check("Do Not Disturb access", Level.READY, "Urgent alarms ring through DND")
            else Check("Do Not Disturb access", Level.FAIL, "DND can silence alarms") { it.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            if (PermissionStatus.hasNotifications(ctx)) Check("Notifications", Level.READY, "Alerts and reminders can show")
            else Check("Notifications", Level.FAIL, "Blocked") { it.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, it.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            if (settings.workAlertsEnabled) Check("Background monitoring", Level.READY, "Armed · recovers automatically after a restart")
            else Check("Background monitoring", Level.WARN, "Paused from the Home screen"),
            email.let { (l, d) -> Check("Email connection", l, d) },
            if (CalendarWriter.hasPermission(ctx)) Check("Calendar connection", Level.READY, "Conflict checks and confirmed shifts")
            else Check("Calendar connection", Level.FAIL, "No access — no conflict check, no calendar entries") {
                it.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + it.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            voice.let { (l, d) -> Check("Voice engine", l, d) },
            if (PermissionStatus.isIgnoringBatteryOptimizations(ctx)) Check("Battery configuration", Level.READY, "Unrestricted — alerts aren't delayed")
            else Check("Battery configuration", Level.WARN, "Optimized — Android may delay alerts") {
                @Suppress("BatteryLife")
                it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + it.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            run {
                val live = contacts.count { ReplyRegistry.has(it.name) }
                val numbers = contacts.count { it.phoneList().isNotEmpty() }
                when {
                    contacts.isEmpty() -> Check("Reply service", Level.WARN, "Add someone in People first")
                    live > 0 -> Check("Reply service", Level.READY, "In-chat replies ready for $live of ${contacts.size}")
                    numbers > 0 -> Check("Reply service", Level.READY, "Ready — replies open a prefilled text until their next message arrives")
                    else -> Check("Reply service", Level.WARN, "Ready after their next message (no number saved)")
                }
            }
        )
    }
    val bad = checks.count { it.level == Level.FAIL }
    val warn = checks.count { it.level == Level.WARN }

    Column(Modifier.fillMaxSize().background(FomoBg).verticalScroll(rememberScrollState())) {
        Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", color = IvyPaper, fontSize = 16.sp) }
            Spacer(Modifier.weight(1f)); Wordmark(22); Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("System Health", fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text(
                when { bad > 0 -> "$bad problem${if (bad > 1) "s" else ""} can make you miss work"; warn > 0 -> "Working, with $warn thing${if (warn > 1) "s" else ""} to improve"; else -> "Everything is ready" },
                color = when { bad > 0 -> IvyWorkRed; warn > 0 -> FomoAmber; else -> FomoGreen }, fontWeight = FontWeight.Bold, fontSize = 16.sp
            )
            Spacer(Modifier.height(16.dp))
            Panel {
                checks.forEachIndexed { i, c ->
                    if (i > 0) HorizontalDivider(color = FomoLine)
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(c.detail, color = FomoMuted, fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (c.fix != null && c.level != Level.READY) TextButton(onClick = { c.fix.invoke(ctx) }) { Text("Fix", color = FomoYellow, fontWeight = FontWeight.Black) }
                        Pill(c.level)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Android controls chat access, direct replies and Do Not Disturb. Use Settings → Try it to test on this phone — a green list means the permissions are in place, not that every app's notification format has been seen yet.",
                color = FomoMuted, fontSize = 12.sp)
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Pill(l: Level) {
    val (t, c) = when (l) { Level.READY -> "Ready" to FomoGreen; Level.WARN -> "Check" to FomoAmber; Level.FAIL -> "Off" to IvyWorkRed; Level.CHECKING -> "…" to FomoMuted }
    Row(Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = .14f)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(t, color = c, fontWeight = FontWeight.Black, fontSize = 12.sp)
    }
}
