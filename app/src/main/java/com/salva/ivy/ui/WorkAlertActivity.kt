package com.salva.ivy.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.WorkAlertService
import com.salva.ivy.classifier.WorkType
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.fomo.Conflicts
import com.salva.ivy.fomo.ReplyActions
import com.salva.ivy.fomo.ReplyRegistry
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.shifts.CustomReplyDialog
import com.salva.ivy.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen incoming-offer screen (shown over the lock screen via setFullScreenIntent):
 * who, the original text, the shift, a calendar conflict check, and one-tap answers.
 */
class WorkAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val alertId = intent.getLongExtra(EXTRA_ALERT_ID, -1L)
        val db = AppDatabase.get(this)
        val app = application as IvyApplication

        setContent {
            IvyTheme {
                var entity by remember { mutableStateOf<WorkAlertEntity?>(null) }
                var conflict by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
                var busy by remember { mutableStateOf(false) }
                var custom by remember { mutableStateOf(false) }
                var stopped by remember { mutableStateOf(false) }
                LaunchedEffect(alertId) {
                    entity = db.workAlertDao().getById(alertId)
                    entity?.let { conflict = Conflicts.describe(this@WorkAlertActivity, it) }
                }
                val scope = rememberCoroutineScope()
                val settings by app.settingsRepository.settingsFlow.collectAsState(initial = com.salva.ivy.data.settings.IvySettings())

                fun silence() {
                    startService(Intent(this@WorkAlertActivity, WorkAlertService::class.java).apply {
                        action = WorkAlertService.ACTION_ACKNOWLEDGE
                        putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
                    })
                }
                fun snooze() {
                    startService(WorkAlertService.intent(this@WorkAlertActivity, alertId, WorkAlertService.ACTION_SNOOZE))
                }
                fun answer(yes: Boolean) {
                    if (busy) return; busy = true
                    scope.launch { ReplyActions.respond(this@WorkAlertActivity, alertId, yes); finish() }
                }

                OfferScreen(
                    a = entity, conflict = conflict, yesLabel = settings.replyYes, privacy = settings.privacyMode,
                    canReply = entity?.let { it.type == WorkType.SHIFT_OFFER && it.contactId != null } == true, busy = busy,
                    onYes = { answer(true) }, onNo = { answer(false) }, onCustom = { custom = true },
                    onSilence = { silence(); finish() },
                    stopped = stopped,
                    onStop = {
                        silence(); stopped = true
                        // Nothing left to answer: close. An offer stays open for the reply buttons.
                        if (entity?.let { it.type == WorkType.SHIFT_OFFER && it.contactId != null } != true) finish()
                    },
                    onSnooze = { snooze(); finish() },
                    onOpenChat = {
                        silence()
                        val conv = entity?.senderDisplayName ?: ""
                        if (!ReplyRegistry.openApp(this@WorkAlertActivity, conv))
                            startActivity(Intent(this@WorkAlertActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                )
                if (custom) CustomReplyDialog(entity?.senderDisplayName?.substringBefore(' ') ?: "them", onDismiss = { custom = false }) { text ->
                    custom = false; busy = true
                    scope.launch { ReplyActions.respondWith(this@WorkAlertActivity, alertId, text, WorkAlertEntity.Status.REPLIED_CUSTOM); finish() }
                }
            }
        }
    }

    companion object {
        const val EXTRA_ALERT_ID = "extra_alert_id"
    }
}

@Composable
private fun OfferScreen(
    a: WorkAlertEntity?, conflict: Pair<Boolean, String>?, yesLabel: String, privacy: Boolean, canReply: Boolean, busy: Boolean,
    onYes: () -> Unit, onNo: () -> Unit, onCustom: () -> Unit, onSilence: () -> Unit, onOpenChat: () -> Unit,
    stopped: Boolean, onStop: () -> Unit, onSnooze: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "p").animateFloat(0.45f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "a")
    val offer = a?.type == WorkType.SHIFT_OFFER
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3A3105), FomoBg, FomoBg)))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wordmark(28)
                Spacer(Modifier.weight(1f))
                Text(SimpleDateFormat("h:mm a", Locale.US).format(Date()), color = FomoMuted)
            }
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(FomoYellow).alpha(pulse.value))
                Spacer(Modifier.width(10.dp))
                Text(
                    when { offer && a?.urgency == com.salva.ivy.classifier.Urgency.HIGH -> "URGENT WORK OPPORTUNITY"; offer -> "NEW WORK OPPORTUNITY"; else -> "WORK MESSAGE" },
                    color = FomoYellow, fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(16.dp))
            if (!stopped) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    YellowButton("STOP", Modifier.weight(1.4f), 76.dp, onClick = onStop)
                    GhostButton("SNOOZE", Modifier.weight(1f), 76.dp, onClick = onSnooze)
                }
                Spacer(Modifier.height(6.dp))
                Text("Or press the power button — that counts as “got it”.", color = FomoMuted, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            } else {
                Text("✓  Got it — alarm stopped", color = FomoGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(18.dp))
            if (a == null) { Text("Loading…", color = FomoMuted); return@Column }

            Text(a.senderDisplayName ?: a.senderAddress, fontSize = 34.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp)
            Text("Received " + ago(a.timestampMillis), color = FomoMuted, fontSize = 15.sp)
            Spacer(Modifier.height(18.dp))

            if (!privacy && a.messageText != null) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp)).background(FomoCardHi).padding(16.dp)) {
                    Text(a.messageText, fontSize = 18.sp, lineHeight = 25.sp)
                }
                Spacer(Modifier.height(18.dp))
            }

            if (offer) {
                Column(Modifier.fillMaxWidth().clip(CardShape).background(FomoCard).border(1.5.dp, FomoYellow.copy(alpha = .5f), CardShape).padding(18.dp)) {
                    Text(a.startMillis?.let { SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date(it)) } ?: a.date ?: "Date not given", fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Text(timeRange(a) ?: "Time not given", fontSize = 24.sp, fontWeight = FontWeight.Black, color = FomoYellow)
                    val job = listOfNotNull(a.role?.replaceFirstChar { it.uppercase() }, a.venue?.let { "at $it" }, a.client?.let { "for $it" }, hoursOf(a)).joinToString(" · ")
                    if (job.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(job, fontSize = 16.sp) }
                    Spacer(Modifier.height(12.dp))
                    when {
                        conflict == null -> Text("Calendar not checked (no time or no calendar access)", color = FomoMuted, fontSize = 14.sp)
                        conflict.first -> Text("✓  " + conflict.second, color = FomoGreen, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        else -> Text("⚠  " + conflict.second, color = FomoAmber, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            } else {
                Text(a.spokenSummary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.weight(1f, fill = false))
            Spacer(Modifier.height(26.dp))
            if (canReply) {
                YellowButton(yesLabel, Modifier.fillMaxWidth(), 66.dp, enabled = !busy, onClick = onYes)
                Spacer(Modifier.height(10.dp))
                GhostButton("Can't make it", Modifier.fillMaxWidth(), 56.dp, onClick = onNo)
                Spacer(Modifier.height(10.dp))
                GhostButton("Custom reply", Modifier.fillMaxWidth(), 56.dp, onClick = onCustom)
                Spacer(Modifier.height(8.dp))
                Text("Your answer goes into the same chat.", color = FomoMuted, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (stopped) Text("Close", color = IvyPaper, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onSilence).padding(12.dp))
                if (stopped) Text("·", color = FomoMuted)
                Text("Open conversation", color = IvyPaper, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onOpenChat).padding(12.dp))
            }
        }
    }
}
