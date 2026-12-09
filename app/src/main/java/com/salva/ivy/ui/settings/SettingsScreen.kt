package com.salva.ivy.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.settings.MediumConfidenceBehavior
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, main: MainViewModel, onOpenHealth: () -> Unit) {
    val s by viewModel.settings.collectAsState()
    val ctx = LocalContext.current
    var editReply by remember { mutableStateOf<Boolean?>(null) }

    Column(Modifier.fillMaxSize().background(FomoBg).verticalScroll(rememberScrollState())) {
        WaveHeader("Settings", null, glyph = "⚙️", height = 190.dp)
        Column(Modifier.padding(horizontal = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(FomoCardHi).border(1.dp, FomoLine, CardShape).clickable { main.triggerWatchedTest() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(FomoYellow), contentAlignment = Alignment.Center) { Text("▶", color = OnYellow, fontSize = 24.sp) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Try it", fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("Simulate a shift offer — replies are never sent", color = FomoMuted, fontSize = 14.sp)
                }
                Text("›", fontSize = 28.sp, color = FomoMuted)
            }
            Spacer(Modifier.height(12.dp))
            Panel(onClick = onOpenHealth) { ListRow(Icons.Default.CheckCircle, "System health", "Check every permission and connection", onClick = onOpenHealth) }

            SectionHeader("Replies & copies")
            Panel {
                ListRow(Icons.Default.Email, "Email a copy of each alert to my inbox") { YellowSwitch(s.emailCopies, viewModel::setEmailCopies) }
                HorizontalDivider(color = FomoLine)
                ListRow(Icons.Default.Send, "“I'm available” reply", s.replyYes, onClick = { editReply = true })
                HorizontalDivider(color = FomoLine)
                ListRow(Icons.Default.Close, "“Can't make it” reply", s.replyNo, onClick = { editReply = false })
            }

            SectionHeader("Spoken alert")
            Panel {
                ListRow(Icons.Default.Notifications, "Voice alerts") { YellowSwitch(s.voiceAlertsEnabled, viewModel::setVoiceAlertsEnabled) }
                HorizontalDivider(color = FomoLine)
                ListRow(Icons.Default.Lock, "Privacy mode", "Say “new work opportunity” — no details aloud or on the lock screen") { YellowSwitch(s.privacyMode, viewModel::setPrivacyMode) }
                HorizontalDivider(color = FomoLine)
                ListRow(Icons.Default.Refresh, "Repeat “WORK” (other texts)") {
                    Text("${s.workWordRepeatCount}×", fontWeight = FontWeight.Black, modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, FomoLine, RoundedCornerShape(50))
                        .clickable { viewModel.setWorkWordRepeatCount(s.workWordRepeatCount % 3 + 1) }.padding(horizontal = 14.dp, vertical = 6.dp))
                }
                HorizontalDivider(color = FomoLine)
                ListRow(Icons.Default.Person, "Include sender name") { YellowSwitch(s.includeSenderName, viewModel::setIncludeSenderName) }
                Stepper("Alarm volume", "${s.alertVolumePercent}%", { viewModel.setAlertVolumePercent(s.alertVolumePercent - 10) }, { viewModel.setAlertVolumePercent(s.alertVolumePercent + 10) })
            }

            SectionHeader("Reliability")
            Panel {
                Stepper("Urgent alarm rings for", "${s.persistentMinutes} min", { viewModel.setPersistentMinutes(s.persistentMinutes - 1) }, { viewModel.setPersistentMinutes(s.persistentMinutes + 1) })
                Stepper("Follow up if not confirmed after", if (s.followUpHours == 0) "Off" else "${s.followUpHours} h", { viewModel.setFollowUpHours(s.followUpHours - 1) }, { viewModel.setFollowUpHours(s.followUpHours + 1) })
                Stepper("Remind me before a shift", leadLabel(s.reminderLeadMinutes), { viewModel.setReminderLeadMinutes(stepLead(s.reminderLeadMinutes, -1)) }, { viewModel.setReminderLeadMinutes(stepLead(s.reminderLeadMinutes, 1)) })
                Text("Also reminds you 30 min before. Urgent people ring until you answer, up to the time above.", color = FomoMuted, fontSize = 12.sp)
            }

            SectionHeader("Money")
            Panel {
                var rate by remember(s.defaultRate) { mutableStateOf(if (s.defaultRate > 0) s.defaultRate.toString().removeSuffix(".0") else "") }
                OutlinedTextField(rate, { v -> rate = v.filter { it.isDigit() || it == '.' }.take(7); viewModel.setDefaultRate(rate.toFloatOrNull() ?: 0f) },
                    label = { Text("Default hourly rate ($)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Text("Used for expected pay. Set a different rate per person (People → Alert rules) or per shift.", color = FomoMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }

            SectionHeader("Texts from people you don't watch")
            Panel {
                ListRow(null, "Only alert for people I watch", "Recommended. Every other message is left alone — no sound, no notification from FoMo\\.") { YellowSwitch(s.onlyWatched, viewModel::setOnlyWatched) }
                if (!s.onlyWatched) {
                Text("Likely work texts from anyone else", fontWeight = FontWeight.SemiBold)
                MediumConfidenceBehavior.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { viewModel.setMediumConfidenceBehavior(option) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.mediumConfidenceBehavior == option, { viewModel.setMediumConfidenceBehavior(option) }, colors = RadioButtonDefaults.colors(selectedColor = FomoYellow))
                        Text(when (option) { MediumConfidenceBehavior.QUIET_NOTIFICATION -> "Quiet notification"; MediumConfidenceBehavior.SOFT_ALERT -> "One spoken heads-up"; MediumConfidenceBehavior.FULL_ALERT -> "Full alarm" })
                    }
                }
                }
            }

            Spacer(Modifier.height(22.dp))
            OutlinedButton(onClick = { main.triggerTestAlert() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text("Test the alarm sound only", color = IvyPaper) }
            Spacer(Modifier.height(16.dp))
            val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "" }
            Text("FoMo\\ $ver · no account, no subscription, no cloud AI — offers are read on this phone.", color = FomoMuted, fontSize = 12.sp)
            Spacer(Modifier.height(30.dp))
        }
    }

    editReply?.let { yes ->
        var text by remember(yes) { mutableStateOf(if (yes) s.replyYes else s.replyNo) }
        AlertDialog(
            onDismissRequest = { editReply = null }, containerColor = FomoCardHi,
            title = { Text(if (yes) "“I'm available” reply" else "“Can't make it” reply", fontWeight = FontWeight.Black) },
            text = { OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 2) },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { if (yes) viewModel.setReplyYes(text.trim()) else viewModel.setReplyNo(text.trim()); editReply = null }) { Text("Save", color = FomoYellow, fontWeight = FontWeight.Black) } },
            dismissButton = { TextButton(onClick = { editReply = null }) { Text("Cancel", color = FomoMuted) } }
        )
    }
}

private val LEADS = listOf(0, 30, 60, 120, 180, 240, 720, 1440)
private fun stepLead(cur: Int, dir: Int): Int { val i = LEADS.indexOfFirst { it >= cur }.let { if (it < 0) LEADS.lastIndex else it }; return LEADS[(i + dir).coerceIn(0, LEADS.lastIndex)] }
private fun leadLabel(m: Int) = when { m == 0 -> "Off"; m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60} h ${m % 60}" }

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp)
        StepBtn("−", minus)
        Text(value, fontWeight = FontWeight.Black, color = FomoYellow, modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepBtn("+", plus)
    }
}

@Composable
private fun StepBtn(t: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(FomoCardHi).border(1.dp, FomoLine, RoundedCornerShape(50)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(t, fontWeight = FontWeight.Black, fontSize = 18.sp)
    }
}
