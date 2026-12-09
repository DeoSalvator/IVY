package com.salva.ivy.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.data.settings.MediumConfidenceBehavior

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.settings.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        ) {
            SectionLabel("FOMO")
            var watch by androidx.compose.runtime.remember(settings.watchNames) { androidx.compose.runtime.mutableStateOf(settings.watchNames) }
            OutlinedTextField(
                value = watch, onValueChange = { watch = it; viewModel.setWatchNames(it) },
                label = { Text("Always alert for (names or numbers, comma-separated)") },
                modifier = Modifier.fillMaxWidth()
            )
            SwitchRow("Email a copy of each alert to my inbox", settings.emailCopies, viewModel::setEmailCopies)
            var yes by androidx.compose.runtime.remember(settings.replyYes) { androidx.compose.runtime.mutableStateOf(settings.replyYes) }
            OutlinedTextField(value = yes, onValueChange = { yes = it; viewModel.setReplyYes(it) }, label = { Text("\"I'm available\" reply") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            var no by androidx.compose.runtime.remember(settings.replyNo) { androidx.compose.runtime.mutableStateOf(settings.replyNo) }
            OutlinedTextField(value = no, onValueChange = { no = it; viewModel.setReplyNo(it) }, label = { Text("\"Can't make it\" reply") }, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(24.dp))
            SectionLabel("SPOKEN ALERT")
            SwitchRow("Voice alerts", settings.voiceAlertsEnabled, viewModel::setVoiceAlertsEnabled)
            LabeledSlider(
                label = "Repeat \"WORK\" (${settings.workWordRepeatCount}x)",
                value = settings.workWordRepeatCount.toFloat(),
                range = 1f..3f, steps = 1,
                onChange = { viewModel.setWorkWordRepeatCount(it.toInt()) }
            )
            SwitchRow("Include sender name", settings.includeSenderName, viewModel::setIncludeSenderName)
            SwitchRow("Include date", settings.includeDate, viewModel::setIncludeDate)
            SwitchRow("Include time", settings.includeTime, viewModel::setIncludeTime)
            SwitchRow("Include location", settings.includeLocation, viewModel::setIncludeLocation)
            SwitchRow("Include short description", settings.includeDescription, viewModel::setIncludeDescription)

            Spacer(Modifier.height(24.dp))
            SectionLabel("ALERT BEHAVIOR")
            LabeledSlider(
                label = "Alert volume (${settings.alertVolumePercent}%)",
                value = settings.alertVolumePercent.toFloat(), range = 0f..100f, steps = 9,
                onChange = { viewModel.setAlertVolumePercent(it.toInt()) }
            )
            LabeledSlider(
                label = "Repeat every ${settings.alertRepeatIntervalSeconds}s",
                value = settings.alertRepeatIntervalSeconds.toFloat(), range = 10f..60f, steps = 9,
                onChange = { viewModel.setAlertRepeatIntervalSeconds(it.toInt()) }
            )
            LabeledSlider(
                label = "Max repeats (${settings.alertMaxRepeats})",
                value = settings.alertMaxRepeats.toFloat(), range = 1f..10f, steps = 8,
                onChange = { viewModel.setAlertMaxRepeats(it.toInt()) }
            )
            SwitchRow(
                "Bypass Do Not Disturb for HIGH-confidence work",
                settings.useDndPolicyAccess,
                viewModel::setUseDndPolicyAccess
            )

            Spacer(Modifier.height(24.dp))
            SectionLabel("CLASSIFICATION")
            LabeledSlider(
                label = "HIGH confidence threshold (${"%.0f".format(settings.thresholds.highConfidence * 100)}%)",
                value = settings.thresholds.highConfidence, range = 0.4f..0.95f, steps = 10,
                onChange = { viewModel.setHighThreshold(it) }
            )
            LabeledSlider(
                label = "MEDIUM confidence threshold (${"%.0f".format(settings.thresholds.mediumConfidence * 100)}%)",
                value = settings.thresholds.mediumConfidence, range = 0.1f..0.6f, steps = 10,
                onChange = { viewModel.setMediumThreshold(it) }
            )
            Text("MEDIUM-confidence behavior", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            MediumConfidenceBehavior.entries.forEach { option ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(
                        selected = settings.mediumConfidenceBehavior == option,
                        onClick = { viewModel.setMediumConfidenceBehavior(option) }
                    )
                    Text(option.label())
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

private fun MediumConfidenceBehavior.label(): String = when (this) {
    MediumConfidenceBehavior.QUIET_NOTIFICATION -> "Quiet notification only"
    MediumConfidenceBehavior.SOFT_ALERT -> "Soft alert (notification + one spoken line)"
    MediumConfidenceBehavior.FULL_ALERT -> "Full alert (same as HIGH confidence)"
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}
