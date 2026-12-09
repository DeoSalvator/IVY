package com.salva.ivy.ui.shifts

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.fomo.Conflicts
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ShiftDetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val a by vm.observeShift(id).collectAsState(initial = null)
    val contacts by vm.contacts.collectAsState()
    val settings by vm.settings.collectAsState()
    var customOpen by remember { mutableStateOf(false) }
    val shift = a ?: run { Box(Modifier.fillMaxSize().background(FomoBg)); return }
    val conflict = remember(shift.startMillis, shift.endMillis) { Conflicts.describe(ctx, shift) }
    val rate = vm.rateFor(shift, contacts, settings)
    val pay = vm.payFor(shift, contacts, settings)

    Column(Modifier.fillMaxSize().background(FomoBg).verticalScroll(rememberScrollState())) {
        Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", color = IvyPaper, fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            Wordmark(22); Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            StatusChip(statusLook(shift))
            Spacer(Modifier.height(10.dp))
            Text(shift.startMillis?.let { SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date(it)) } ?: shift.date ?: "Date not given",
                fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 34.sp)
            Text(timeRange(shift) ?: "Time not given", fontSize = 24.sp, fontWeight = FontWeight.Black, color = FomoYellow)
            Spacer(Modifier.height(6.dp))
            Text(listOfNotNull(shift.role?.replaceFirstChar { it.uppercase() }, shift.venue?.let { "at $it" }, shift.client?.let { "for $it" }, hoursOf(shift)).joinToString(" · "), fontSize = 16.sp)
            Text("From ${shift.senderDisplayName ?: "unknown"} · received ${ago(shift.timestampMillis)}", color = FomoMuted, fontSize = 14.sp)
            if (conflict != null) {
                Spacer(Modifier.height(10.dp))
                Text((if (conflict.first) "✓  " else "⚠  ") + conflict.second, color = if (conflict.first) FomoGreen else FomoAmber, fontWeight = FontWeight.Bold)
            }

            if (shift.isOpenOffer) {
                Spacer(Modifier.height(18.dp))
                YellowButton(settings.replyYes, Modifier.fillMaxWidth()) { vm.respond(shift.id, true) }
                Spacer(Modifier.height(10.dp))
                Row {
                    GhostButton("Can't make it", Modifier.weight(1f)) { vm.respond(shift.id, false) }
                    Spacer(Modifier.width(10.dp))
                    GhostButton("Custom reply", Modifier.weight(1f)) { customOpen = true }
                }
            }

            SectionHeader("Messages")
            Panel {
                shift.messageText?.let {
                    Text(shift.senderDisplayName?.substringBefore(' ') ?: "Them", color = FomoMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("“$it”", fontSize = 16.sp)
                    Text(SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(shift.timestampMillis)), color = FomoMuted, fontSize = 12.sp)
                }
                shift.replyText?.let {
                    Spacer(Modifier.height(12.dp))
                    Text("You", color = FomoYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("“$it”", fontSize = 16.sp)
                    shift.repliedAtMillis?.let { t -> Text(SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(t)) + " · answered in " + mins(t - shift.timestampMillis), color = FomoMuted, fontSize = 12.sp) }
                }
                shift.confirmedAtMillis?.let {
                    Spacer(Modifier.height(12.dp))
                    Text("Confirmed " + SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(it)), color = FomoGreen, fontWeight = FontWeight.Bold)
                }
            }

            SectionHeader("Lifecycle")
            Panel { Lifecycle(shift, conflict != null) }

            if (shift.status == Status.SCHEDULED || shift.status == Status.REPLIED_YES || shift.status == Status.REPLIED_CUSTOM) {
                SectionHeader("Pay")
                Panel {
                    var rateText by remember(shift.id, rate) { mutableStateOf(if (rate > 0) rate.toString().removeSuffix(".0") else "") }
                    OutlinedTextField(rateText, { v -> rateText = v.filter { it.isDigit() || it == '.' }.take(7); vm.setRate(shift.id, rateText.toDoubleOrNull()) },
                        label = { Text("Hourly rate for this shift ($)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pay?.let { money(it) } ?: "—", fontSize = 28.sp, fontWeight = FontWeight.Black, color = FomoYellow)
                            Text(if (shift.paid) "Paid" else "Expected", color = FomoMuted)
                        }
                        Text("Paid", modifier = Modifier.padding(end = 8.dp))
                        YellowSwitch(shift.paid) { vm.setPaid(shift.id, it) }
                    }
                }
            }

            SectionHeader("Actions")
            Panel {
                if (shift.status != Status.SCHEDULED && shift.status != Status.CANCELLED) ListRow(null, "Mark as confirmed", "If they confirmed by call or in person", onClick = { vm.confirm(shift.id) })
                if (shift.startMillis != null && !shift.calendarAdded) ListRow(null, "Add to calendar", "With reminders 1 h and 1 day before", onClick = { vm.addToCalendar(shift.id) })
                ListRow(null, "Open conversation", "In Messages", onClick = {
                    ctx.packageManager.getLaunchIntentForPackage("com.google.android.apps.messaging")?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
                if (shift.status != Status.CANCELLED) ListRow(null, "Mark as cancelled", null, onClick = { vm.setStatus(shift.id, Status.CANCELLED) })
                if (shift.status != Status.REPLIED_NO) ListRow(null, "Mark as declined", null, onClick = { vm.setStatus(shift.id, Status.REPLIED_NO) })
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    if (customOpen) CustomReplyDialog(shift.senderDisplayName?.substringBefore(' ') ?: "them", onDismiss = { customOpen = false }) { vm.respondCustom(shift.id, it); customOpen = false }
}

private fun mins(ms: Long): String { val m = ms / 60000; return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min" }

@Composable
fun CustomReplyDialog(to: String, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val quick = listOf("Yes — what time is call time?", "I can do part of it. What hours are most needed?", "Can I confirm in an hour?", "What's the rate?")
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = FomoCardHi,
        title = { Text("Reply to $to", fontWeight = FontWeight.Black) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, placeholder = { Text("Type your answer") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Spacer(Modifier.height(8.dp))
                quick.forEach { q -> TextButton(onClick = { text = q }) { Text(q, color = FomoYellow) } }
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSend(text.trim()) }) { Text("Send", color = FomoYellow, fontWeight = FontWeight.Black) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = FomoMuted) } }
    )
}
