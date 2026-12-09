package com.salva.ivy.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.fomo.EmailRelay
import com.salva.ivy.fomo.MessagesListener
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*
import com.salva.ivy.util.PermissionStatus

/** What still needs the owner's attention for FOMO to be reliable. */
data class Issue(val title: String, val body: String, val action: String, val fix: (Context) -> Unit)

fun healthIssues(ctx: Context, contacts: Int): List<Issue> = buildList {
    if (!MessagesListener.isEnabled(ctx)) add(Issue("Chat access is off", "Without it FOMO can't see RCS chats — Shawn's texts would be missed — and can't reply for you.", "Turn on") {
        it.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (contacts == 0) add(Issue("No one is watched yet", "Add the people who send you shifts. Every text from them will ring.", "Open People") { })
    if (!PermissionStatus.hasNotifications(ctx)) add(Issue("Notifications are blocked", "Alerts can't show or ring.", "Allow") {
        it.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, it.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (!PermissionStatus.hasDndPolicyAccess(ctx)) add(Issue("Do Not Disturb can silence it", "Allow FOMO to ring through Do Not Disturb.", "Allow") {
        it.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (!PermissionStatus.isIgnoringBatteryOptimizations(ctx)) add(Issue("Battery saver may delay alerts", "Let FOMO run unrestricted so a text at 6 AM still rings.", "Fix") {
        @Suppress("BatteryLife")
        it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + it.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
}

@Composable
fun HomeScreen(vm: MainViewModel, onOpenShifts: () -> Unit, onOpenPeople: () -> Unit) {
    val ctx = LocalContext.current
    val settings by vm.settings.collectAsState()
    val offers by vm.offers.collectAsState()
    val activity by vm.activity.collectAsState()
    val contacts by vm.contacts.collectAsState()
    val stats by vm.stats.collectAsState()
    val tick = rememberResumeTick()
    val issues = remember(tick, contacts.size) { healthIssues(ctx, contacts.size) }
    val now = remember(tick, offers) { System.currentTimeMillis() }
    val pending = offers.filter { it.isOpenOffer }.sortedBy { it.startMillis ?: it.timestampMillis }
    val next = offers.filter { (it.status == Status.SCHEDULED || it.status == Status.REPLIED_YES) && (it.endMillis ?: 0) > now }.minByOrNull { it.startMillis ?: Long.MAX_VALUE }

    LazyColumn(Modifier.fillMaxSize().background(FomoBg), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        item { StatusHero(armed = settings.workAlertsEnabled && issues.none { it.title.startsWith("Chat") }, enabled = settings.workAlertsEnabled, watching = contacts.map { it.name }, emailOn = settings.emailCopies && EmailRelay.config(ctx) != null, onToggle = vm::setWorkAlertsEnabled) }

        if (issues.isNotEmpty()) item {
            Spacer(Modifier.height(16.dp))
            Panel(color = Color(0xFF1E1114)) {
                Text("NEEDS ATTENTION", style = MaterialTheme.typography.labelLarge, color = IvyWorkRed)
                issues.forEach { i ->
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(i.title, fontWeight = FontWeight.Bold)
                            Text(i.body, style = MaterialTheme.typography.bodyMedium, color = FomoMuted)
                        }
                        Spacer(Modifier.width(10.dp))
                        FilledTonalButton(onClick = { if (i.action == "Open People") onOpenPeople() else i.fix(ctx) }) { Text(i.action) }
                    }
                }
            }
        }

        item { SectionHeader("Needs your answer", if (pending.isNotEmpty()) "${pending.size}" else null) }
        if (pending.isEmpty()) item { EmptyState("You're all caught up", "New offers appear here with I'm available / Can't buttons. They also ring, even on silent.") }
        items(pending, key = { "p${it.id}" }) { a ->
            ShiftCard(a, onYes = { vm.respond(a.id, true) }, onNo = { vm.respond(a.id, false) })
            Spacer(Modifier.height(12.dp))
        }

        item {
            SectionHeader("Next shift")
            if (next != null) ShiftCard(next, null, null) else EmptyState("Nothing booked", "When a scheduler says \"scheduled\", the shift lands here and in your calendar.")
        }

        item {
            SectionHeader("Last 30 days")
            Row {
                StatTile("${stats.offers30d}", "Offers", IvyPaper, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                StatTile("${stats.accepted30d}", "Taken", FomoGreen, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                StatTile("${stats.scheduledUpcoming}", "Upcoming", FomoBlue, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onOpenShifts) { Text("All shifts →", color = FomoMuted) }
        }

        item { SectionHeader("Recent", null) }
        if (activity.isEmpty()) item { Text("Nothing yet. Texts from people you watch show up here.", color = FomoMuted, style = MaterialTheme.typography.bodyMedium) }
        items(activity.take(12), key = { "a${it.id}" }) { a -> ActivityRow(a) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatusHero(armed: Boolean, enabled: Boolean, watching: List<String>, emailOn: Boolean, onToggle: (Boolean) -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "a")
    val color = when { !enabled -> FomoMuted; armed -> FomoGreen; else -> FomoAmber }
    Panel(color = FomoCardHi) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color).alpha(if (enabled) pulse.value else 1f))
            Spacer(Modifier.width(10.dp))
            Text(when { !enabled -> "PAUSED"; armed -> "ARMED"; else -> "PARTLY ARMED" }, color = color, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedTrackColor = IvyWorkRed))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (!enabled) "Alerts are off. Texts arrive normally."
            else if (watching.isEmpty()) "Watching for work texts."
            else "Every text from ${watching.joinToString(", ") { it.substringBefore(' ') }} rings — even on silent.",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, lineHeight = 34.sp
        )
        Spacer(Modifier.height(10.dp))
        Row {
            Pill(if (emailOn) "Email copies on" else "Email copies off", if (emailOn) FomoGreen else FomoMuted)
            Spacer(Modifier.width(8.dp))
            Pill("Calendar sync", if (com.salva.ivy.fomo.CalendarWriter.hasPermission(LocalContext.current)) FomoGreen else FomoMuted)
        }
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
private fun ActivityRow(a: WorkAlertEntity) {
    val look = statusLook(a)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(look.color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    a.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER -> "Offer · " + listOfNotNull(a.date, timeRange(a), a.venue).joinToString(" · ")
                    else -> a.spokenSummary
                },
                style = MaterialTheme.typography.bodyLarge, maxLines = 2
            )
            Text(listOfNotNull(a.senderDisplayName, ago(a.timestampMillis)).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = FomoMuted)
        }
        if (a.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) StatusChip(look)
    }
    HorizontalDivider(color = FomoLine)
}

/** Increments whenever the screen comes back to the foreground (after visiting system settings). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }
    return tick
}
