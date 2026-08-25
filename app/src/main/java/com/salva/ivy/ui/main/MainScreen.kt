package com.salva.ivy.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.ui.theme.IvyWorkRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    initialOpenAlertId: Long?
) {
    val settings by viewModel.settings.collectAsState()
    val latest by viewModel.latestAlert.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("IVY", fontWeight = FontWeight.Black) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(24.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start
        ) {
            Text("WORK ALERTS", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (settings.workAlertsEnabled) "ON" else "OFF",
                    style = MaterialTheme.typography.headlineLarge,
                    color = if (settings.workAlertsEnabled) IvyWorkRed else MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = settings.workAlertsEnabled,
                    onCheckedChange = { viewModel.setWorkAlertsEnabled(it) }
                )
            }

            Spacer(Modifier.height(24.dp))
            Text(
                if (settings.workAlertsEnabled) "IVY is watching for work."
                else "Work alerts are off. Your normal messaging app is unaffected.",
                style = MaterialTheme.typography.bodyLarge
            )

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(24.dp))

            Text("LAST WORK ALERT", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            if (latest == null) {
                Text("No work alerts yet.", style = MaterialTheme.typography.bodyMedium)
            } else {
                val entity = latest!!
                Text(
                    "${entity.senderDisplayName ?: entity.senderAddress} · ${formatWhen(entity.timestampMillis)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                Text("\"${entity.spokenSummary}\"", style = MaterialTheme.typography.bodyLarge)
                if (!entity.acknowledged) {
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { viewModel.acknowledge(entity.id) }) { Text("ACKNOWLEDGE") }
                } else {
                    Spacer(Modifier.height(12.dp))
                    Row {
                        OutlinedButton(onClick = { viewModel.submitFeedback(entity.id, wasCorrect = true) }) {
                            Text("WORK ✓")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { viewModel.submitFeedback(entity.id, wasCorrect = false) }) {
                            Text("NOT WORK")
                        }
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
            Button(
                onClick = { viewModel.triggerTestAlert() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = IvyWorkRed)
            ) {
                Text("TEST WORK ALERT")
            }

            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
                Text("View alert history")
            }
        }
    }
}

private fun formatWhen(millis: Long): String =
    SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(millis))
