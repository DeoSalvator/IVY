package com.salva.ivy.fomo

import java.util.Calendar
import java.util.Locale

/**
 * Reads the short booking texts a scheduler sends, e.g.
 *   "are you available Dec 10, 9a-2p av tech at Loews for Encore?"
 *   "are you available TOMORROW Dec 9, 1p-6p av tech at Loews for Encore?"
 *   "please disregard that pop up for tomorrow"
 *   "scheduled, thank you"
 * Pure Kotlin (no Android) so it is unit-tested on the JVM.
 */
object ShiftParser {

    enum class Kind { OFFER, CONFIRMED, CANCELLED, CHANGED, OTHER }

    data class Shift(
        val kind: Kind,
        val date: String? = null,
        val time: String? = null,
        val role: String? = null,
        val venue: String? = null,
        val client: String? = null,
        val urgent: Boolean = false,
        /** Resolved start/end (epoch millis, local time) when date + time were both readable. */
        val startMillis: Long? = null,
        val endMillis: Long? = null
    ) {
        /** "Dec 10 · 9a–2p · av tech at Loews (Encore)" */
        fun summary(): String {
            val head = listOfNotNull(date, time).joinToString(" · ")
            val job = listOfNotNull(role, venue?.let { "at $it" }).joinToString(" ")
            val tail = client?.let { " ($it)" } ?: ""
            return listOf(head, job + tail).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }

    private val OFFER = Regex("""\b(are|r)\s+(you|u)\s+(available|avail|free|around|good)\b|\bcan\s+(you|u)\s+(work|do|cover|make)\b|\b(need|looking for)\s+(an?\s+)?(av|a/v|tech|hand|someone|help)\b|\bavailable\s+(for|on|to)\b|\binterested\b""", RegexOption.IGNORE_CASE)
    private val CANCEL = Regex("""\b(disregard|never\s*mind|nvm|cancel+(ed)?|no longer (needed|need)|been filled|filled|not needed|scratch that)\b""", RegexOption.IGNORE_CASE)
    private val CONFIRM = Regex("""\b(scheduled|confirmed|booked|locked in|you'?re (on|set|booked|confirmed)|see you (then|there|tomorrow))\b""", RegexOption.IGNORE_CASE)
    private val CHANGE = Regex("""\b(time change|changed?|moved?|push(ed)? (back|up)|now (at|from|starts?|is)|instead|call time|starts? at|start(ing)? at|updated? (time|call)|new (time|call))\b""", RegexOption.IGNORE_CASE)
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val DATE = Regex("""\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(st|nd|rd|th)?\b""", RegexOption.IGNORE_CASE)
    private val DATE_NUM = Regex("""\b(\d{1,2})/(\d{1,2})(/\d{2,4})?\b""")
    private val REL = Regex("""\b(today|tonight|tomorrow|tmrw|tmr)\b""", RegexOption.IGNORE_CASE)
    private const val T = """(\d{1,2})(?::(\d{2}))?\s*(a|p|am|pm|a\.m\.|p\.m\.)?"""
    private val RANGE = Regex("""\b$T\s*(?:-|–|—|to|until|til)\s*$T(?=\W|$)""", RegexOption.IGNORE_CASE)
    private val VENUE = Regex("""\bat\s+(?:the\s+)?([A-Z0-9][\w'’&.\-]*(?:\s+(?:[A-Z0-9][\w'’&.\-]*|of|the|on|&))*)""")
    private val CLIENT = Regex("""\bfor\s+([A-Z][\w'’&.\-]*(?:\s+[A-Z][\w'’&.\-]*){0,3})""")

    fun parse(text: String, now: Calendar = Calendar.getInstance()): Shift {
        val t = text.trim()
        val kind = when {
            CANCEL.containsMatchIn(t) -> Kind.CANCELLED
            OFFER.containsMatchIn(t) -> Kind.OFFER
            CHANGE.containsMatchIn(t) && (RANGE.containsMatchIn(t) || Regex("""\b\d{1,2}(:\d{2})?\s*(a|p|am|pm)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)) -> Kind.CHANGED
            CONFIRM.containsMatchIn(t) -> Kind.CONFIRMED
            else -> Kind.OTHER
        }
        val rel = REL.find(t)?.value?.lowercase(Locale.US)
        val urgent = rel == "today" || rel == "tonight" || t.contains("TOMORROW") || t.contains("TODAY") ||
            t.contains(Regex("""\b(asap|urgent|right now)\b""", RegexOption.IGNORE_CASE))

        var month: Int? = null; var day: Int? = null; var dateLabel: String? = null
        DATE.find(t)?.let { m ->
            month = MONTHS.indexOf(m.groupValues[1].lowercase(Locale.US).take(3)).takeIf { it >= 0 }
            day = m.groupValues[2].toInt()
            dateLabel = m.groupValues[1].take(3).replaceFirstChar { it.uppercase() } + " " + day
        } ?: DATE_NUM.find(t)?.let { m ->
            val mo = m.groupValues[1].toInt(); val d = m.groupValues[2].toInt()
            if (mo in 1..12 && d in 1..31) { month = mo - 1; day = d; dateLabel = MONTHS[mo - 1].replaceFirstChar { it.uppercase() } + " " + d }
        }
        if (month == null && rel != null) {
            val c = now.clone() as Calendar
            if (rel.startsWith("tom") || rel.startsWith("tm")) c.add(Calendar.DAY_OF_MONTH, 1)
            month = c.get(Calendar.MONTH); day = c.get(Calendar.DAY_OF_MONTH)
            dateLabel = MONTHS[month!!].replaceFirstChar { it.uppercase() } + " " + day
        }
        if (rel != null && dateLabel != null) dateLabel = rel.replaceFirstChar { it.uppercase() }.let { if (it.startsWith("Tm")) "Tomorrow" else it } + ", " + dateLabel

        val range = RANGE.find(t)
        var timeLabel: String? = null; var startH: Int? = null; var startM = 0; var endH: Int? = null; var endM = 0
        if (range != null) {
            val g = range.groupValues
            val sAp = g[3].lowercase(Locale.US).firstOrNull(); val eAp = g[6].lowercase(Locale.US).firstOrNull()
            // "9-2p": the start takes the end's am/pm unless that would put it after the end.
            val sh = g[1].toInt(); val eh = g[4].toInt()
            val endPm = eAp == 'p'; val startPm = when (sAp) { 'p' -> true; 'a' -> false; else -> endPm && to24(sh, true) <= to24(eh, endPm) }
            if (sh in 1..12 && eh in 1..12 && (sAp != null || eAp != null)) {
                startH = to24(sh, startPm); startM = g[2].toIntOrNull() ?: 0
                endH = to24(eh, if (eAp == null) startPm else endPm); endM = g[5].toIntOrNull() ?: 0
                timeLabel = range.value.replace(Regex("""\s*(-|–|—|to|until|til)\s*""", RegexOption.IGNORE_CASE), "–").replace(" ", "")
            }
        }

        val afterTime = if (range != null) t.substring(range.range.last + 1) else t
        val role = if (range != null) Regex("""^\s*,?\s*(?:as\s+(?:an?\s+)?)?(?!(?:at|for)\b)([a-z][a-z/ ]{1,30}?)\s+(?:at|for)\b""", RegexOption.IGNORE_CASE).find(afterTime)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } else null
        val venue = VENUE.find(afterTime)?.groupValues?.get(1)?.trimEnd('.', ',', '?', '!')?.replace(Regex("""\s+(for|on|from)$"""), "")
        val client = CLIENT.find(afterTime)?.groupValues?.get(1)?.trimEnd('.', ',', '?', '!')

        var start: Long? = null; var end: Long? = null
        if (month != null && day != null && startH != null && endH != null) {
            val c = now.clone() as Calendar
            c.set(Calendar.MONTH, month!!); c.set(Calendar.DAY_OF_MONTH, day!!)
            c.set(Calendar.HOUR_OF_DAY, startH); c.set(Calendar.MINUTE, startM); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            // A date more than ~2 months in the past means next year (a January shift offered in December).
            if (c.timeInMillis < now.timeInMillis - 60L * 24 * 3600 * 1000) c.add(Calendar.YEAR, 1)
            start = c.timeInMillis
            val e = c.clone() as Calendar
            e.set(Calendar.HOUR_OF_DAY, endH); e.set(Calendar.MINUTE, endM)
            if (e.timeInMillis <= c.timeInMillis) e.add(Calendar.DAY_OF_MONTH, 1) // overnight
            end = e.timeInMillis
        }
        return Shift(kind, dateLabel, timeLabel, role, venue, client, urgent, start, end)
    }

    private fun to24(h: Int, pm: Boolean): Int = when {
        pm && h < 12 -> h + 12
        !pm && h == 12 -> 0
        else -> h
    }
}
