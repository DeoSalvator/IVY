package com.salva.ivy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val CardShape = RoundedCornerShape(20.dp)

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = FomoMuted, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge, color = FomoMuted)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = FomoCard, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(color).border(1.dp, FomoLine, CardShape).padding(18.dp),
        content = content
    )
}

data class StatusLook(val label: String, val color: Color)

fun statusLook(a: WorkAlertEntity): StatusLook {
    val past = (a.endMillis ?: Long.MAX_VALUE) < System.currentTimeMillis()
    return when (a.status) {
        Status.OFFERED -> if (past) StatusLook("MISSED", FomoMuted) else StatusLook("AWAITING YOU", IvyWorkRed)
        Status.REPLIED_YES -> if (past) StatusLook("NOT CONFIRMED", FomoMuted) else StatusLook("YOU SAID YES", FomoAmber)
        Status.REPLIED_NO -> StatusLook("DECLINED", FomoMuted)
        Status.SCHEDULED -> if (past) StatusLook("WORKED", FomoBlue) else StatusLook("SCHEDULED", FomoGreen)
        Status.CANCELLED -> StatusLook("CANCELLED", FomoMuted)
        else -> StatusLook("TEXT", FomoMuted)
    }
}

@Composable
fun StatusChip(look: StatusLook) {
    Text(
        look.label, color = look.color, fontWeight = FontWeight.Black, fontSize = 11.sp, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(look.color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** Calendar-page style date: "DEC" over a big "10". */
@Composable
fun DateBlock(millis: Long?, fallback: String?, accent: Color) {
    val month = millis?.let { SimpleDateFormat("MMM", Locale.US).format(Date(it)).uppercase() }
    val day = millis?.let { SimpleDateFormat("d", Locale.US).format(Date(it)) }
    val dow = millis?.let { SimpleDateFormat("EEE", Locale.US).format(Date(it)).uppercase() }
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(14.dp)).background(FomoBg).border(1.dp, FomoLine, RoundedCornerShape(14.dp)).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (day != null) {
            Text(month!!, color = accent, fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 1.sp)
            Text(day, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 30.sp)
            Text(dow!!, color = FomoMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        } else {
            Text((fallback ?: "—").take(8), fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2)
        }
    }
}

fun timeRange(a: WorkAlertEntity): String? {
    val s = a.startMillis; val e = a.endMillis
    if (s != null && e != null) {
        val f = SimpleDateFormat("h:mm a", Locale.US)
        return (f.format(Date(s)) + " – " + f.format(Date(e))).replace(":00", "")
    }
    return a.time
}

fun hoursOf(a: WorkAlertEntity): String? {
    val s = a.startMillis ?: return null; val e = a.endMillis ?: return null
    val h = (e - s) / 3_600_000.0
    return if (h % 1.0 == 0.0) "${h.toInt()} h" else String.format(Locale.US, "%.1f h", h)
}

fun ago(millis: Long): String {
    val d = (System.currentTimeMillis() - millis) / 1000
    return when {
        d < 60 -> "just now"; d < 3600 -> "${d / 60} min ago"; d < 86400 -> "${d / 3600} h ago"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(millis))
    }
}

/** The main shift card used on Home and Shifts. */
@Composable
fun ShiftCard(a: WorkAlertEntity, onYes: (() -> Unit)?, onNo: (() -> Unit)?, onMenu: (() -> Unit)? = null) {
    val look = statusLook(a)
    Panel(color = if (a.isOpenOffer) FomoCardHi else FomoCard) {
        Row(verticalAlignment = Alignment.Top) {
            DateBlock(a.startMillis, a.date, look.color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(look)
                    Spacer(Modifier.weight(1f))
                    if (onMenu != null) TextButton(onClick = onMenu, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("•••", color = FomoMuted) }
                }
                Spacer(Modifier.height(8.dp))
                Text(timeRange(a) ?: "Time not given", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                val job = listOfNotNull(a.role?.replaceFirstChar { it.uppercase() }, a.venue?.let { "at $it" }).joinToString(" ")
                if (job.isNotBlank()) Text(job, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(a.client?.let { "for $it" }, hoursOf(a), a.senderDisplayName?.let { "from ${it.substringBefore(' ')}" }).joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = FomoMuted)
            }
        }
        if (!a.messageText.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text("“${a.messageText}”", style = MaterialTheme.typography.bodyMedium, color = FomoMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        a.replyText?.let {
            Spacer(Modifier.height(8.dp))
            Text("You: “$it” · ${a.repliedAtMillis?.let { t -> ago(t) } ?: ""}", style = MaterialTheme.typography.bodyMedium, color = look.color)
        }
        if (a.isOpenOffer && onYes != null && onNo != null) {
            Spacer(Modifier.height(16.dp))
            Row {
                Button(
                    onClick = onYes, modifier = Modifier.weight(1.4f).height(54.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IvyWorkRed, contentColor = Color.White)
                ) { Text("I'M AVAILABLE", fontWeight = FontWeight.Black) }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = onNo, modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("CAN'T", fontWeight = FontWeight.Bold, color = IvyPaper)
                }
            }
        }
    }
}

@Composable
fun StatTile(value: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(CardShape).background(FomoCard).border(1.dp, FomoLine, CardShape).padding(16.dp)) {
        Text(value, fontWeight = FontWeight.Black, fontSize = 30.sp, color = accent)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = FomoMuted, maxLines = 1)
    }
}

@Composable
fun Avatar(name: String, size: Int = 44) {
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0xFF3A1218)), contentAlignment = Alignment.Center) {
        Text(initials.ifBlank { "?" }, color = Color(0xFFFFB3BC), fontWeight = FontWeight.Black, fontSize = (size / 2.6).sp)
    }
}

@Composable
fun EmptyState(title: String, body: String) {
    Panel {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = FomoMuted)
    }
}
