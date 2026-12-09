package com.salva.ivy.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.IvyApplication
import com.salva.ivy.alert.WorkAlertService
import com.salva.ivy.data.db.AppDatabase
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.ui.theme.IvyTheme
import com.salva.ivy.ui.theme.IvyWorkRed
import kotlinx.coroutines.launch

/**
 * Shown over the lock screen for a HIGH-confidence work alert via
 * setFullScreenIntent — the only legitimate Android mechanism for surfacing UI
 * on a locked device without the user first unlocking it. Requires
 * android:showWhenLocked + android:turnScreenOn (set in the manifest) rather
 * than the deprecated window flags.
 */
class WorkAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val alertId = intent.getLongExtra(EXTRA_ALERT_ID, -1L)
        val app = application as IvyApplication
        val db = AppDatabase.get(this)

        setContent {
            IvyTheme {
                var entity by remember { mutableStateOf<WorkAlertEntity?>(null) }
                LaunchedEffect(alertId) { entity = db.workAlertDao().getById(alertId) }

                val scope = rememberCoroutineScope()
                val settings by app.settingsRepository.settingsFlow.collectAsState(initial = com.salva.ivy.data.settings.IvySettings())
                fun answer(text: String) {
                    val e = entity ?: return
                    val sent = com.salva.ivy.fomo.ReplyRegistry.reply(this@WorkAlertActivity, e.senderAddress, text)
                    android.widget.Toast.makeText(
                        this@WorkAlertActivity,
                        if (sent) "Sent to ${e.senderDisplayName ?: e.senderAddress}: \"$text\"" else "Couldn't send from here — opening Messages",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    if (!sent) com.salva.ivy.fomo.ReplyRegistry.openApp(this@WorkAlertActivity, e.senderAddress)
                    startService(Intent(this@WorkAlertActivity, WorkAlertService::class.java).apply {
                        action = WorkAlertService.ACTION_ACKNOWLEDGE
                        putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
                    })
                    finish()
                }
                AlertContent(
                    entity = entity,
                    replyYes = settings.replyYes,
                    replyNo = settings.replyNo,
                    canReply = entity?.let { it.type in REPLYABLE } == true,
                    onYes = { answer(settings.replyYes) },
                    onNo = { answer(settings.replyNo) },
                    onAcknowledge = {
                        scope.launch {
                            val ackIntent = Intent(this@WorkAlertActivity, WorkAlertService::class.java).apply {
                                action = WorkAlertService.ACTION_ACKNOWLEDGE
                                putExtra(WorkAlertService.EXTRA_ALERT_ID, alertId)
                            }
                            startService(ackIntent)
                            finish()
                        }
                    },
                    onOpenMessage = {
                        startActivity(
                            Intent(this@WorkAlertActivity, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra(MainActivity.EXTRA_OPEN_ALERT_ID, alertId)
                            }
                        )
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ALERT_ID = "extra_alert_id"
        private val REPLYABLE = setOf(
            com.salva.ivy.classifier.WorkType.SHIFT_OFFER, com.salva.ivy.classifier.WorkType.COVERAGE_REQUEST,
            com.salva.ivy.classifier.WorkType.BOOKING_INQUIRY, com.salva.ivy.classifier.WorkType.RATE_OR_AVAILABILITY_REQUEST
        )
    }
}

@Composable
private fun AlertContent(
    entity: WorkAlertEntity?,
    replyYes: String,
    replyNo: String,
    canReply: Boolean,
    onYes: () -> Unit,
    onNo: () -> Unit,
    onAcknowledge: () -> Unit,
    onOpenMessage: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = IvyWorkRed) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                if (entity?.type == com.salva.ivy.classifier.WorkType.SHIFT_OFFER) "SHIFT OFFER" else "WORK",
                style = MaterialTheme.typography.headlineLarge,
                color = androidx.compose.ui.graphics.Color.White
            )
            Spacer(Modifier.height(24.dp))
            if (entity != null) {
                Text(
                    entity.senderDisplayName ?: entity.senderAddress,
                    color = androidx.compose.ui.graphics.Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                val whenParts = listOfNotNull(entity.date, entity.time).joinToString(" · ")
                if (whenParts.isNotBlank()) {
                    Text(whenParts, color = androidx.compose.ui.graphics.Color.White)
                }
                entity.location?.let {
                    Text(it, color = androidx.compose.ui.graphics.Color.White)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    entity.spokenSummary,
                    color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            Spacer(Modifier.height(40.dp))
            if (canReply) {
                Button(
                    onClick = onYes,
                    colors = ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color.White, contentColor = IvyWorkRed),
                    modifier = Modifier.fillMaxWidth().height(64.dp)
                ) { Text(replyYes.uppercase(), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onNo,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = androidx.compose.ui.graphics.Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("CAN'T MAKE IT") }
                Spacer(Modifier.height(28.dp))
            }
            TextButton(
                onClick = onOpenMessage,
                colors = ButtonDefaults.textButtonColors(contentColor = androidx.compose.ui.graphics.Color.White),
                modifier = Modifier.fillMaxWidth()
            ) { Text("OPEN FOMO") }
            TextButton(
                onClick = onAcknowledge,
                colors = ButtonDefaults.textButtonColors(contentColor = androidx.compose.ui.graphics.Color.White),
                modifier = Modifier.fillMaxWidth()
            ) { Text("SILENCE") }
        }
    }
}
