package com.salva.ivy.ui.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.fomo.Conflicts
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.home.rememberResumeTick
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*

private enum class Tab(val label: String) { UPCOMING("Upcoming"), PENDING("Pending"), PAST("Past"), MISSED("Missed") }

@Composable
fun ShiftsScreen(vm: MainViewModel, onOpenShift: (Long) -> Unit) {
    val ctx = LocalContext.current
    val offers by vm.offers.collectAsState()
    val contacts by vm.contacts.collectAsState()
    val settings by vm.settings.collectAsState()
    val tick = rememberResumeTick()
    var tab by rememberSaveable { mutableStateOf(Tab.UPCOMING) }
    val now = remember(tick, offers) { System.currentTimeMillis() }

    val upcoming = offers.filter { (it.status == Status.SCHEDULED || it.status == Status.REPLIED_YES || it.status == Status.REPLIED_CUSTOM) && (it.endMillis ?: Long.MAX_VALUE) > now }
    val pending = offers.filter { it.isOpenOffer }
    val missed = offers.filter { it.isMissed }.sortedByDescending { it.startMillis ?: it.timestampMillis }
    val past = offers.filter { it !in upcoming && it !in pending && !it.isMissed }.sortedByDescending { it.startMillis ?: it.timestampMillis }
    val list = when (tab) { Tab.UPCOMING -> upcoming; Tab.PENDING -> pending; Tab.PAST -> past; Tab.MISSED -> missed }
    val income = vm.income(offers, contacts, settings)

    LazyColumn(Modifier.fillMaxSize().background(FomoBg), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { WaveHeader("Shifts", "Offers, answers and bookings in one place.", glyph = "📅", height = 215.dp) }
        item {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(FomoCard).border(1.dp, FomoLine, RoundedCornerShape(50)).padding(4.dp)) {
                    Tab.entries.forEach { t ->
                        val n = when (t) { Tab.UPCOMING -> upcoming.size; Tab.PENDING -> pending.size; Tab.PAST -> past.size; Tab.MISSED -> missed.size }
                        val sel = t == tab
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (sel) FomoYellow else FomoCard).clickable { tab = t }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                            Text(if (n > 0 && !sel) "${t.label} $n" else t.label, color = if (sel) OnYellow else IvyPaper, fontWeight = if (sel) FontWeight.Black else FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                        }
                    }
                }
                if (income.expected > 0 && (tab == Tab.UPCOMING || tab == Tab.PAST)) {
                    Spacer(Modifier.height(12.dp))
                    Text("This month: ${money(income.expected)} expected · ${money(income.paid)} paid · ${"%.1f".format(income.hours)} h",
                        color = FomoYellow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        if (list.isEmpty()) item {
            Box(Modifier.padding(horizontal = 18.dp)) {
                when (tab) {
                    Tab.UPCOMING -> EmptyState("No shifts ahead", "Shifts you said yes to — and ones confirmed as scheduled — show here.", "📅", "Simulate a shift offer") { vm.triggerWatchedTest() }
                    Tab.PENDING -> EmptyState("No open offers", "Offers waiting for your answer show here, with one-tap replies.", "✅")
                    Tab.PAST -> EmptyState("No history yet", "Worked, paid, declined and cancelled shifts are kept here with the original messages.", "🗂️")
                    Tab.MISSED -> EmptyState("Nothing missed", "Offers that ended without an answer would show here.", "🎯")
                }
            }
        }
        items(list, key = { it.id }) { a ->
            Box(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                ShiftCard(
                    a, onYes = { vm.respond(a.id, true) }, onNo = { vm.respond(a.id, false) }, onOpen = { onOpenShift(a.id) },
                    conflict = remember(a.id, a.startMillis, tick) { Conflicts.describe(ctx, a) },
                    pay = vm.payFor(a, contacts, settings)
                )
            }
        }
    }
}
