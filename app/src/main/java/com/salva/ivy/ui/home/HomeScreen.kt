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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.fomo.CalendarWriter
import com.salva.ivy.fomo.Conflicts
import com.salva.ivy.fomo.EmailRelay
import com.salva.ivy.fomo.MessagesListener
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*
import com.salva.ivy.util.PermissionStatus

/** What still needs the owner's attention for FoMo\ to be reliable. */
data class Issue(val title: String, val body: String, val action: String, val fix: (Context) -> Unit)

fun healthIssues(ctx: Context, contacts: Int): List<Issue> = buildList {
    if (!MessagesListener.isEnabled(ctx)) add(Issue("Chat access is off", "Without it FoMo\\ can't see RCS chats and can't reply for you.", "Turn on") {
        it.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (contacts == 0) add(Issue("No one is watched yet", "Add the people who send you shifts.", "Open People") { })
    if (!PermissionStatus.hasNotifications(ctx)) add(Issue("Notifications are blocked", "Alerts can't show or ring.", "Allow") {
        it.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, it.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (!PermissionStatus.hasDndPolicyAccess(ctx)) add(Issue("Do Not Disturb can silence it", "Allow FoMo\\ to ring through Do Not Disturb.", "Allow") {
        it.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
    if (!PermissionStatus.isIgnoringBatteryOptimizations(ctx)) add(Issue("Battery saver may delay alerts", "Let FoMo\\ run unrestricted.", "Fix") {
        @Suppress("BatteryLife")
        it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + it.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    })
}

@Composable
fun HomeScreen(vm: MainViewModel, onOpenShifts: () -> Unit, onOpenPeople: () -> Unit, onOpenHealth: () -> Unit, onOpenShift: (Long) -> Unit) {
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
    val next = offers.filter { it.status == Status.SCHEDULED && (it.endMillis ?: 0) > now }.minByOrNull { it.startMillis ?: Long.MAX_VALUE }
    val awaiting = offers.filter { (it.status == Status.REPLIED_YES || it.status == Status.REPLIED_CUSTOM) && !it.isPast }
    val missed = offers.filter { it.isMissed && it.timestampMillis > now - 30L * 86_400_000 }
    val emailOn = settings.emailCopies && EmailRelay.config(ctx) != null
    val calOn = remember(tick) { CalendarWriter.hasPermission(ctx) }
    val armed = settings.workAlertsEnabled && issues.none { it.title.startsWith("Chat") }
    val income = vm.income(offers, contacts, settings)

    LazyColumn(Modifier.fillMaxSize().background(FomoBg), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box {
                WaveHeader("Never miss\na work text.", null, glyph = "🔔", height = 250.dp, dark = true)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp).offset(y = (-26).dp)) {
                ArmedCard(armed, settings.workAlertsEnabled, contacts.map { it.name }, vm::setWorkAlertsEnabled)
                Spacer(Modifier.height(12.dp))
                Row {
                    MiniToggleCard(Icons.Default.Email, "Email copies", emailOn, Modifier.weight(1f)) { onOpenHealth() }
                    Spacer(Modifier.width(12.dp))
                    MiniToggleCard(Icons.Default.DateRange, "Calendar sync", calOn, Modifier.weight(1f)) { onOpenHealth() }
                }

                if (issues.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Panel(color = Color(0xFF2B1416)) {
                        Text("NEEDS ATTENTION", color = IvyWorkRed, fontWeight = FontWeight.Black, letterSpacing = 1.sp, fontSize = 13.sp)
                        issues.forEach { i ->
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(i.title, fontWeight = FontWeight.Bold)
                                    Text(i.body, fontSize = 13.sp, color = FomoMuted)
                                }
                                FilledTonalButton(onClick = { if (i.action == "Open People") onOpenPeople() else i.fix(ctx) }) { Text(i.action) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (pending.isEmpty()) CaughtUpCard()
            }
        }
        if (pending.isNotEmpty()) {
            item { Box(Modifier.padding(horizontal = 18.dp)) { SectionHeader("Needs your answer", "${pending.size}") } }
            items(pending, key = { "p${it.id}" }) { a ->
                Box(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    ShiftCard(a, onYes = { vm.respond(a.id, true) }, onNo = { vm.respond(a.id, false) }, onOpen = { onOpenShift(a.id) },
                        conflict = remember(a.id, a.startMillis, tick) { Conflicts.describe(ctx, a) })
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(6.dp))
                Panel(onClick = { next?.let { onOpenShift(it.id) } ?: onOpenShifts() }) {
                    ListRow(Icons.Default.DateRange, "Next shift",
                        next?.let { listOfNotNull(it.date, timeRange(it), it.venue).joinToString(" · ") } ?: "Nothing booked.")
                }
                if (awaiting.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Panel(onClick = onOpenShifts) {
                        ListRow(null, "Awaiting confirmation · ${awaiting.size}", "You said yes — FoMo\\ will remind you if no one confirms.")
                    }
                }
                if (missed.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Panel(color = Color(0xFF2B1416), onClick = onOpenShifts) {
                        ListRow(null, "Missed opportunities · ${missed.size}", "Offers in the last 30 days that ended without your answer.")
                    }
                }
                Spacer(Modifier.height(14.dp))
                StatsRow(
                    Triple("${stats.offers30d}", "Offers", FomoYellow),
                    Triple("${stats.accepted30d}", "Taken", FomoYellow),
                    Triple("${stats.scheduledUpcoming}", "Upcoming", FomoYellow)
                )
                if (income.expected > 0 || income.paid > 0) {
                    Spacer(Modifier.height(12.dp))
                    Panel(onClick = onOpenShifts) {
                        Text("THIS MONTH", color = FomoMuted, fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 1.sp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(money(income.expected), fontSize = 32.sp, fontWeight = FontWeight.Black, color = FomoYellow)
                            Spacer(Modifier.width(8.dp))
                            Text("expected · ${money(income.paid)} paid · ${"%.1f".format(income.hours)} h", color = FomoMuted, modifier = Modifier.padding(bottom = 6.dp))
                        }
                    }
                }
                SectionHeader("Recent")
                if (activity.isEmpty()) Text("Nothing yet. Texts from people you watch show up here.", color = FomoMuted)
            }
        }
        items(activity.take(10), key = { "a${it.id}" }) { a -> Box(Modifier.padding(horizontal = 18.dp)) { ActivityRow(a) { if (a.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) onOpenShift(a.id) } } }
    }
}

@Composable
private fun ArmedCard(armed: Boolean, enabled: Boolean, watching: List<String>, onToggle: (Boolean) -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(0.55f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "a")
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(FomoCardHi).border(1.5.dp, if (armed) FomoYellow else FomoLine, CardShape).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(if (armed) FomoYellow.copy(alpha = .16f) else FomoCard).alpha(if (enabled) pulse.value else 1f), contentAlignment = Alignment.Center) {
            Text(if (armed) "✓" else if (enabled) "!" else "❚❚", color = if (armed) FomoYellow else FomoAmber, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(when { !enabled -> "Paused"; armed -> "Armed"; else -> "Partly armed" }, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(
                when {
                    !enabled -> "Texts arrive normally."
                    watching.isEmpty() -> "Watching for work texts."
                    else -> "Monitoring ${watching.joinToString(", ") { it.substringBefore(' ') }} — every text rings, even on silent."
                }, fontSize = 14.sp, color = IvyPaper.copy(alpha = .85f)
            )
        }
        YellowSwitch(enabled, onToggle)
    }
}

@Composable
private fun MiniToggleCard(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(CardShape).background(FomoCard).border(1.dp, FomoLine, CardShape).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = IvyPaper, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp)
            Text(if (on) "On" else "Off", color = if (on) FomoYellow else FomoMuted, fontWeight = FontWeight.Black, fontSize = 17.sp)
        }
        Text("›", fontSize = 24.sp, color = FomoMuted)
    }
}

@Composable
private fun CaughtUpCard() {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(Brush.linearGradient(listOf(FomoYellow, FomoYellowDeep))).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(OnYellow.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Text("✓", color = OnYellow, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("You're all caught up", color = OnYellow, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Text("New offers appear here with I'm available / Can't make it buttons.", color = OnYellow.copy(alpha = .8f), fontSize = 14.sp)
        }
        Text("📅", fontSize = 40.sp)
    }
}

@Composable
private fun ActivityRow(a: WorkAlertEntity, onClick: () -> Unit) {
    val look = statusLook(a)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(look.color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (a.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) "Offer · " + listOfNotNull(a.date, timeRange(a), a.venue).joinToString(" · ") else a.spokenSummary,
                fontSize = 15.sp, maxLines = 2
            )
            Text(listOfNotNull(a.senderDisplayName, ago(a.timestampMillis)).joinToString(" · "), fontSize = 13.sp, color = FomoMuted)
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
