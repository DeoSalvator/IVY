package com.salva.ivy.ui.onboarding

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.IvyApplication
import com.salva.ivy.util.PermissionStatus
import kotlinx.coroutines.launch

private data class OnboardingStep(val title: String, val body: String)

private val STEPS = listOf(
    OnboardingStep(
        "What IVY does",
        "IVY watches incoming text messages and listens for work: shift offers, bookings, " +
            "schedule changes, cancellations, coverage requests. When one arrives, IVY breaks " +
            "through silent mode with a loud spoken alert — so you never miss work because your " +
            "phone was quiet. Everything else stays a normal, silent text."
    ),
    OnboardingStep(
        "Read your messages",
        "IVY needs SMS permission to see incoming texts and classify them. Messages are analyzed " +
            "on this device — nothing is uploaded. IVY may also read a few recent messages in the " +
            "same conversation when a new one is ambiguous (like \"Can you do tomorrow?\"), but " +
            "never your full message history."
    ),
    OnboardingStep(
        "Notifications",
        "IVY uses a high-priority notification channel to show work alerts, including on your lock " +
            "screen."
    ),
    OnboardingStep(
        "Break through Do Not Disturb",
        "For a HIGH-confidence work message, IVY can ring and speak even while your phone is in Do " +
            "Not Disturb. This requires Notification Policy Access, which you grant in Android " +
            "Settings — IVY cannot turn this on for you."
    ),
    OnboardingStep(
        "Stay reliable in the background",
        "Some phones aggressively stop apps to save battery. Excluding IVY from battery " +
            "optimization helps make sure a work alert isn't delayed or dropped while the app is " +
            "closed."
    ),
    OnboardingStep(
        "Try it",
        "You're set up. On the main screen, tap TEST WORK ALERT any time to hear exactly what a " +
            "real work alert sounds and looks like — volume, speech, vibration, lock screen, and " +
            "Do Not Disturb behavior — before it matters."
    )
)

@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as IvyApplication
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var refreshKey by remember { mutableIntStateOf(0) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshKey++ }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshKey++ }

    Scaffold { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(24.dp).fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("IVY", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(24.dp))
                val current = STEPS[step]
                Text(current.title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                Text(current.body, style = MaterialTheme.typography.bodyLarge)

                Spacer(Modifier.height(24.dp))
                when (step) {
                    1 -> PermissionActionRow(
                        granted = PermissionStatus.hasReadSms(context) && PermissionStatus.hasReceiveSms(context),
                        actionLabel = "Grant SMS access"
                    ) {
                        smsPermissionLauncher.launch(arrayOf(android.Manifest.permission.RECEIVE_SMS, android.Manifest.permission.READ_SMS))
                    }
                    2 -> PermissionActionRow(
                        granted = PermissionStatus.hasNotifications(context),
                        actionLabel = "Grant notification access"
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else refreshKey++
                    }
                    3 -> PermissionActionRow(
                        granted = PermissionStatus.hasDndPolicyAccess(context),
                        actionLabel = "Open Do Not Disturb access settings"
                    ) {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    }
                    4 -> PermissionActionRow(
                        granted = PermissionStatus.isIgnoringBatteryOptimizations(context),
                        actionLabel = "Open battery settings"
                    ) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    onClick = { if (step > 0) step-- },
                    enabled = step > 0
                ) { Text("Back") }

                Button(onClick = {
                    if (step < STEPS.lastIndex) {
                        step++
                    } else {
                        scope.launch {
                            app.settingsRepository.setOnboardingComplete(true)
                            onComplete()
                        }
                    }
                }) {
                    Text(if (step < STEPS.lastIndex) "Continue" else "Finish")
                }
            }
        }
    }
}

@Composable
private fun PermissionActionRow(granted: Boolean, actionLabel: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (granted) {
            Text("Granted", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
        } else {
            Button(onClick = onClick) { Text(actionLabel) }
        }
    }
}
