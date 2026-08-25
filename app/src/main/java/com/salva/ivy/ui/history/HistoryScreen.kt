package com.salva.ivy.ui.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.ui.main.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val alerts by viewModel.alerts.collectAsState()
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Alert history") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (alerts.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text("No work alerts yet.")
            }
            return@Scaffold
        }
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(alerts, key = { it.id }) { entity ->
                ListItem(
                    headlineContent = { Text(entity.senderDisplayName ?: entity.senderAddress, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(entity.spokenSummary) },
                    trailingContent = {
                        Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                            Text(fmt.format(Date(entity.timestampMillis)), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (entity.acknowledged) "Acknowledged" else "Unacknowledged",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                )
                HorizontalDivider()
            }
        }
    }
}
