package com.salva.ivy.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salva.ivy.data.db.WorkAlertEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val CardShape = RoundedCornerShape(22.dp)

/** The FoMo\ wordmark: heavy italic with a yellow slash. */
@Composable
fun Wordmark(size: Int = 34) {
    Text(buildAnnotatedString {
        withStyle(SpanStyle(color = IvyPaper)) { append("FoMo") }
        withStyle(SpanStyle(color = FomoYellow)) { append("\\") }
    }, fontSize = size.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = (-1).sp)
}

/** Screen header: wordmark, big title on a yellow wave (as in the mockups), optional big glyph. */
@Composable
fun WaveHeader(title: String, subtitle: String?, glyph: String? = null, height: Dp = 190.dp, dark: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF26272C), FomoBg)))
            val wave = Path().apply {
                moveTo(0f, h * (if (dark) .62f else .30f))
                cubicTo(w * .30f, h * (if (dark) .48f else .18f), w * .55f, h * (if (dark) .78f else .42f), w, h * (if (dark) .40f else .12f))
                lineTo(w, h * (if (dark) .70f else .86f))
                cubicTo(w * .62f, h * (if (dark) .98f else 1.02f), w * .30f, h * (if (dark) .76f else .80f), 0f, h * (if (dark) .92f else .95f))
                close()
            }
            drawPath(wave, Brush.linearGradient(listOf(FomoYellow, FomoYellowDeep), start = Offset(0f, 0f), end = Offset(w, h)))
        }
        Column(Modifier.statusBarsPadding().padding(horizontal = 22.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wordmark(30)
                Spacer(Modifier.weight(1f))
                trailing?.invoke()
            }
            Spacer(Modifier.height(if (dark) 10.dp else 26.dp))
            Text(title, fontSize = 34.sp, fontWeight = FontWeight.Black, color = if (dark) IvyPaper else OnYellow, lineHeight = 36.sp)
            if (subtitle != null) Text(subtitle, color = if (dark) FomoYellow else OnYellow.copy(alpha = .78f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        if (glyph != null) Text(glyph, fontSize = 74.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 22.dp))
    }
}

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, fontSize = 14.sp, color = FomoMuted, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = FomoCard, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(color).border(1.dp, FomoLine, CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(18.dp),
        content = content
    )
}

/** List row inside a panel: icon, title, subtitle, trailing control. */
@Composable
fun ListRow(icon: ImageVector?, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = IvyPaper, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = FomoMuted)
        }
        if (trailing != null) trailing() else if (onClick != null) Text("›", fontSize = 26.sp, color = FomoMuted)
    }
}

@Composable
fun YellowSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(
    checked = checked, onCheckedChange = onChange,
    colors = SwitchDefaults.colors(checkedTrackColor = FomoYellow, checkedThumbColor = Color.White, checkedBorderColor = FomoYellow,
        uncheckedTrackColor = FomoCardHi, uncheckedThumbColor = FomoMuted, uncheckedBorderColor = FomoLine)
)

@Composable
fun YellowButton(text: String, modifier: Modifier = Modifier, height: Dp = 56.dp, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(height), shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = FomoYellow, contentColor = OnYellow, disabledContainerColor = FomoCardHi)
    ) { Text(text, fontWeight = FontWeight.Black, fontSize = 17.sp) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, height: Dp = 56.dp, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(height), shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, FomoLine)) { Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = IvyPaper) }
}

data class StatusLook(val label: String, val color: Color)

fun statusLook(a: WorkAlertEntity): StatusLook {
    val past = a.isPast
    return when (a.status) {
        Status.OFFERED -> if (past) StatusLook("MISSED", IvyWorkRed) else StatusLook("AWAITING YOU", FomoYellow)
        Status.REPLIED_YES, Status.REPLIED_CUSTOM -> if (past) StatusLook("NOT CONFIRMED", FomoMuted) else StatusLook("AWAITING CONFIRMATION", FomoAmber)
        Status.REPLIED_NO -> StatusLook("DECLINED", FomoMuted)
        Status.SCHEDULED -> if (past) (if (a.paid) StatusLook("PAID", FomoGreen) else StatusLook("WORKED · UNPAID", FomoBlue)) else StatusLook("CONFIRMED", FomoGreen)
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
        Modifier.width(66.dp).clip(RoundedCornerShape(16.dp)).background(FomoBg).border(1.dp, FomoLine, RoundedCornerShape(16.dp)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().background(accent).padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
            Text(month ?: "DATE", color = OnYellow, fontWeight = FontWeight.Black, fontSize = 11.sp, letterSpacing = 1.sp)
        }
        if (day != null) {
            Text(day, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 32.sp)
            Text(dow!!, color = FomoMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
        } else {
            Text((fallback ?: "—").take(10), fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(6.dp))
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
    val h = a.hours ?: return null
    return if (h % 1.0 == 0.0) "${h.toInt()} h" else String.format(Locale.US, "%.1f h", h)
}

fun money(v: Double): String = if (v % 1.0 == 0.0) "$" + String.format(Locale.US, "%,d", v.toLong()) else String.format(Locale.US, "$%,.2f", v)

fun ago(millis: Long): String {
    val d = (System.currentTimeMillis() - millis) / 1000
    return when {
        d < 60 -> "just now"; d < 3600 -> "${d / 60} min ago"; d < 86400 -> "${d / 3600} h ago"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(millis))
    }
}

/** The main shift card used on Home and Shifts. */
@Composable
fun ShiftCard(a: WorkAlertEntity, onYes: (() -> Unit)?, onNo: (() -> Unit)?, onOpen: (() -> Unit)? = null, conflict: Pair<Boolean, String>? = null, pay: Double? = null) {
    val look = statusLook(a)
    Panel(color = if (a.isOpenOffer) FomoCardHi else FomoCard, onClick = onOpen) {
        Row(verticalAlignment = Alignment.Top) {
            DateBlock(a.startMillis, a.date, if (look.color == FomoMuted) FomoMuted else look.color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                StatusChip(look)
                Spacer(Modifier.height(8.dp))
                Text(timeRange(a) ?: "Time not given", fontSize = 21.sp, fontWeight = FontWeight.Black)
                val job = listOfNotNull(a.role?.replaceFirstChar { it.uppercase() }, a.venue?.let { "at $it" }).joinToString(" ")
                if (job.isNotBlank()) Text(job, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(a.client?.let { "for $it" }, hoursOf(a), pay?.takeIf { it > 0 }?.let { money(it) }, a.senderDisplayName?.let { "from ${it.substringBefore(' ')}" }).joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, fontSize = 13.sp, color = FomoMuted)
            }
        }
        if (conflict != null && (a.isOpenOffer || a.status == Status.REPLIED_YES)) {
            Spacer(Modifier.height(10.dp))
            Text((if (conflict.first) "✓  " else "⚠  ") + conflict.second, color = if (conflict.first) FomoGreen else FomoAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!a.messageText.isNullOrBlank() && a.isOpenOffer) {
            Spacer(Modifier.height(10.dp))
            Text("“${a.messageText}”", fontSize = 14.sp, color = FomoMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        a.replyText?.let {
            Spacer(Modifier.height(8.dp))
            Text("You: “$it” · ${a.repliedAtMillis?.let { t -> ago(t) } ?: ""}", fontSize = 13.sp, color = look.color)
        }
        if (a.isOpenOffer && onYes != null && onNo != null) {
            Spacer(Modifier.height(16.dp))
            Row {
                YellowButton("I'm available", Modifier.weight(1.4f), 52.dp, onClick = onYes)
                Spacer(Modifier.width(10.dp))
                GhostButton("Can't", Modifier.weight(1f), 52.dp, onClick = onNo)
            }
        }
    }
}

/** Three numbers in one card, separated by thin lines (as in the mockup). */
@Composable
fun StatsRow(vararg stats: Triple<String, String, Color>) {
    Row(Modifier.fillMaxWidth().clip(CardShape).background(FomoCard).border(1.dp, FomoLine, CardShape).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        stats.forEachIndexed { i, (v, label, color) ->
            if (i > 0) Box(Modifier.width(1.dp).height(44.dp).background(FomoLine))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(v, fontWeight = FontWeight.Black, fontSize = 30.sp, color = color)
                Text(label, fontSize = 14.sp, color = IvyPaper.copy(alpha = .85f))
            }
        }
    }
}

@Composable
fun Avatar(name: String, size: Int = 44) {
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(Modifier.size(size.dp).clip(CircleShape).background(FomoYellow), contentAlignment = Alignment.Center) {
        Text(initials.ifBlank { "?" }, color = OnYellow, fontWeight = FontWeight.Black, fontSize = (size / 2.6).sp)
    }
}

@Composable
fun EmptyState(title: String, body: String, glyph: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (glyph != null) Text(glyph, fontSize = 64.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(6.dp))
        Text(body, fontSize = 15.sp, color = FomoMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null && onAction != null) { Spacer(Modifier.height(18.dp)); YellowButton("+  $action", onClick = onAction) }
    }
}

/** Offer received → … → Payment tracked, with completed steps in yellow. */
@Composable
fun Lifecycle(a: WorkAlertEntity, conflictChecked: Boolean) {
    val accepted = a.status in setOf(Status.REPLIED_YES, Status.REPLIED_CUSTOM, Status.SCHEDULED)
    val confirmed = a.status == Status.SCHEDULED
    val steps = listOf(
        "Offer received" to true,
        "Availability checked" to conflictChecked,
        "You accepted" to accepted,
        "Awaiting confirmation" to accepted,
        "Shift confirmed" to confirmed,
        "Calendar updated" to a.calendarAdded,
        "Shift completed" to (confirmed && a.isPast),
        "Payment tracked" to a.paid,
    )
    val dead = a.status == Status.CANCELLED || a.status == Status.REPLIED_NO || a.isMissed
    Column {
        steps.forEachIndexed { i, (label, done) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (done) FomoYellow else FomoCardHi).border(1.dp, if (done) FomoYellow else FomoLine, CircleShape), contentAlignment = Alignment.Center) {
                    if (done) Text("✓", color = OnYellow, fontSize = 12.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(12.dp))
                Text(label, color = if (done) IvyPaper else FomoMuted, fontWeight = if (done) FontWeight.SemiBold else FontWeight.Normal)
            }
            if (i < steps.lastIndex) Box(Modifier.padding(start = 10.dp).width(2.dp).height(14.dp).background(if (steps[i + 1].second) FomoYellow else FomoLine))
        }
        if (dead) Text(
            when { a.status == Status.CANCELLED -> "Cancelled by the sender"; a.status == Status.REPLIED_NO -> "You declined"; else -> "Missed — the shift passed without an answer" },
            color = IvyWorkRed, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)
        )
    }
}
