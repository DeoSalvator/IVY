package com.salva.ivy.ui.shifts

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.fomo.CalendarWriter
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*

private enum class Tab(val label: String) { UPCOMING("Upcoming"), PENDING("Pending"), PAST("Past") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiftsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val offers by vm.offers.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.UPCOMING) }
    var menuFor by remember { mutableStateOf<WorkAlertEntity?>(null) }
    val now = System.currentTimeMillis()

    val upcoming = offers.filter { (it.status == Status.SCHEDULED || it.status == Status.REPLIED_YES) && (it.endMillis ?: Long.MAX_VALUE) > now }
    val pending = offers.filter { it.isOpenOffer }
    val past = offers.filter { it !in upcoming && it !in pending }.sortedByDescending { it.startMillis ?: it.timestampMillis }
    val list = when (tab) { Tab.UPCOMING -> upcoming; Tab.PENDING -> pending; Tab.PAST -> past }
    val bookedHours = upcoming.filter { it.status == Status.SCHEDULED }.sumOf { ((it.endMillis ?: 0) - (it.startMillis ?: 0)).coerceAtLeast(0) } / 3_600_000.0

    Column(Modifier.fillMaxSize().background(FomoBg)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Shifts", style = MaterialTheme.typography.headlineLarge)
            Text(
                if (bookedHours > 0) "${upcoming.count { it.status == Status.SCHEDULED }} booked · ${"%.0f".format(bookedHours)} hours ahead" else "Offers, answers and bookings in one place",
                color = FomoMuted, style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(14.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Tab.entries.forEachIndexed { i, t ->
                    val n = when (t) { Tab.UPCOMING -> upcoming.size; Tab.PENDING -> pending.size; Tab.PAST -> past.size }
                    SegmentedButton(
                        selected = tab == t, onClick = { tab = t }, shape = SegmentedButtonDefaults.itemShape(i, Tab.entries.size),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = IvyWorkRed.copy(alpha = 0.18f), activeContentColor = IvyPaper, inactiveContainerColor = FomoCard)
                    ) { Text(if (n > 0) "${t.label} $n" else t.label) }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            if (list.isEmpty()) item {
                EmptyState(
                    when (tab) { Tab.UPCOMING -> "No shifts ahead"; Tab.PENDING -> "No open offers"; Tab.PAST -> "No history yet" },
                    when (tab) {
                        Tab.UPCOMING -> "Shifts you said yes to — and ones confirmed as scheduled — show here."
                        Tab.PENDING -> "Offers waiting for your answer show here."
                        Tab.PAST -> "Worked, declined, cancelled and missed offers are kept here."
                    }
                )
            }
            items(list, key = { it.id }) { a ->
                ShiftCard(a, onYes = { vm.respond(a.id, true) }, onNo = { vm.respond(a.id, false) }, onMenu = { menuFor = a })
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    menuFor?.let { a ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            containerColor = FomoCardHi,
            title = { Text(listOfNotNull(a.date, timeRange(a)).joinToString(" · ").ifBlank { "Shift" }, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    MenuItem("Mark as scheduled") { vm.setStatus(a.id, Status.SCHEDULED); menuFor = null }
                    MenuItem("Mark as cancelled") { vm.setStatus(a.id, Status.CANCELLED); menuFor = null }
                    MenuItem("Mark as declined") { vm.setStatus(a.id, Status.REPLIED_NO); menuFor = null }
                    if (a.startMillis != null && a.endMillis != null) MenuItem("Add to calendar") {
                        ctx.startActivity(CalendarWriter.insertIntent("Work: " + listOfNotNull(a.role, a.venue?.let { "at $it" }).joinToString(" "), a.startMillis!!, a.endMillis!!, a.venue, a.messageText ?: ""))
                        menuFor = null
                    }
                    MenuItem("Open Messages") {
                        ctx.packageManager.getLaunchIntentForPackage("com.google.android.apps.messaging")?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        menuFor = null
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label, modifier = Modifier.fillMaxWidth(), color = IvyPaper) }
}
