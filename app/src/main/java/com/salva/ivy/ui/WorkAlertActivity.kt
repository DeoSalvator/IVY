package com.salva.ivy.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.WorkAlertService
import com.salva.ivy.classifier.WorkType
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.fomo.ReplyActions
import com.salva.ivy.ui.components.hoursOf
import com.salva.ivy.ui.components.timeRange
import com.salva.ivy.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen alert shown over the lock screen (via setFullScreenIntent). For a shift offer from a
 * watched person it's an answer screen: the offer in large type and two big buttons that reply in the
 * same chat.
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
                var busy by remember { mutableStateOf(false) }
                LaunchedEffect(alertId) { entity = db.workAlertDao().getById(alertId) }
                val scope = rememberCoroutineScope()
                val settings by app.settingsRepository.settingsFlow.collectAsState(initial = com.salva.ivy.data.settings.IvySettings())

                fun silence() {
                    startService(Intent(this@WorkAlertActivity, WorkAlertService::class.java).apply {
                        action = WorkAlertService.ACTION_ACKNOWLEDGE
                        putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
                    })
                    finish()
                }
                fun answer(yes: Boolean) {
                    if (busy) return; busy = true
                    scope.launch { ReplyActions.respond(this@WorkAlertActivity, alertId, yes); finish() }
                }

                AlertScreen(
                    a = entity,
                    yesLabel = settings.replyYes,
                    canReply = entity?.let { it.type == WorkType.SHIFT_OFFER && it.contactId != null } == true,
                    busy = busy,
                    onYes = { answer(true) }, onNo = { answer(false) }, onSilence = { silence() },
                    onOpen = {
                        startActivity(Intent(this@WorkAlertActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        silence()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ALERT_ID = "extra_alert_id"
    }
}

@Composable
private fun AlertScreen(
    a: WorkAlertEntity?, yesLabel: String, canReply: Boolean, busy: Boolean,
    onYes: () -> Unit, onNo: () -> Unit, onSilence: () -> Unit, onOpen: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "p").animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    val offer = a?.type == WorkType.SHIFT_OFFER
    val urgent = a?.urgency == com.salva.ivy.classifier.Urgency.HIGH
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5A0B15), FomoBg, FomoBg)))
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(IvyWorkRed).alpha(pulse.value))
                Spacer(Modifier.width(10.dp))
                Text(
                    when { offer && urgent -> "URGENT SHIFT OFFER"; offer -> "SHIFT OFFER"; else -> "WORK" },
                    color = IvyWorkRed, fontWeight = FontWeight.Black, letterSpacing = 2.sp
                )
                Spacer(Modifier.weight(1f))
                Text(SimpleDateFormat("h:mm a", Locale.US).format(Date()), color = FomoMuted)
            }
            Spacer(Modifier.height(28.dp))
            if (a == null) { Text("Loading…", color = FomoMuted); return@Column }

            Text(a.senderDisplayName ?: a.senderAddress, style = MaterialTheme.typography.titleLarge, color = FomoMuted)
            Spacer(Modifier.height(6.dp))
            if (offer) {
                val day = a.startMillis?.let { SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date(it)) } ?: a.date ?: "Date not given"
                Text(day, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Black)
                Text(timeRange(a) ?: "Time not given", fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, color = IvyWorkRed)
                Spacer(Modifier.height(18.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(FomoCard).border(1.dp, FomoLine, RoundedCornerShape(18.dp)).padding(18.dp)) {
                    Fact("Role", a.role?.replaceFirstChar { it.uppercase() })
                    Fact("Where", a.venue)
                    Fact("Client", a.client)
                    Fact("Length", hoursOf(a))
                }
                a.messageText?.let {
                    Spacer(Modifier.height(14.dp))
                    Text("“$it”", color = FomoMuted, style = MaterialTheme.typography.bodyLarge, maxLines = 4)
                }
            } else {
                Text(a.spokenSummary, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black)
                a.messageText?.let { Spacer(Modifier.height(12.dp)); Text("“$it”", color = FomoMuted, style = MaterialTheme.typography.bodyLarge) }
            }

            Spacer(Modifier.weight(1f))
            if (canReply) {
                Button(
                    onClick = onYes, enabled = !busy, modifier = Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IvyWorkRed, contentColor = Color.White)
                ) { Text(yesLabel.uppercase(), fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onNo, enabled = !busy, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(20.dp)) {
                    Text("CAN'T MAKE IT", fontWeight = FontWeight.Bold, color = IvyPaper, fontSize = 17.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text("Your answer goes into the same chat.", color = FomoMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = onSilence, modifier = Modifier.weight(1f)) { Text("SILENCE", color = FomoMuted, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("OPEN FOMO", color = FomoMuted, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = FomoMuted, modifier = Modifier.width(80.dp))
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
    }
}
