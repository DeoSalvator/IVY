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
                title = { Text("FOMO", fontWeight = FontWeight.Black) },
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
                if (settings.workAlertsEnabled) "FOMO is watching for work." + (settings.watchList().takeIf { it.isNotEmpty() }?.let { "\nEvery text from ${it.joinToString(", ")} alerts you." } ?: "")
                else "Work alerts are off. Your normal messaging app is unaffected.",
                style = MaterialTheme.typography.bodyLarge
            )

            Spacer(Modifier.height(20.dp))
            SetupCard(emailOn = settings.emailCopies)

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

            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { viewModel.triggerWatchedTest() }, modifier = Modifier.fillMaxWidth()) {
                Text("TEST A SHIFT TEXT (alarm + email)")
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

/** What FOMO needs to catch every text — each line shows green when done, a button when not. */
@Composable
private fun SetupCard(emailOn: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }
    val calLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { tick++ }
    key(tick) {
        val listener = com.salva.ivy.fomo.MessagesListener.isEnabled(ctx)
        val calendar = com.salva.ivy.fomo.CalendarWriter.hasPermission(ctx)
        val dnd = com.salva.ivy.util.PermissionStatus.hasDndPolicyAccess(ctx)
        val email = emailOn && com.salva.ivy.fomo.EmailRelay.config(ctx) != null
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("SETUP", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                SetupRow("Read chat notifications (catches RCS texts, enables one-tap replies)", listener, "Turn on") {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SetupRow("Ring through Do Not Disturb", dnd, "Allow") {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SetupRow("Add confirmed shifts to your calendar", calendar, "Allow") {
                    calLauncher.launch(arrayOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR))
                }
                SetupRow(if (emailOn) "Email a copy of each alert to your inbox" else "Email copies are off (Settings)", email, null) { }
            }
        }
    }
}

@Composable
private fun SetupRow(label: String, done: Boolean, action: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (done) "✓" else "•", color = if (done) androidx.compose.ui.graphics.Color(0xFF2E9E5B) else IvyWorkRed, fontWeight = FontWeight.Black, modifier = Modifier.width(22.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (!done && action != null) TextButton(onClick = onClick) { Text(action) }
    }
}
