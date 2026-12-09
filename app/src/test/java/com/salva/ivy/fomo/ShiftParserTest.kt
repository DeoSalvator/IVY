package com.salva.ivy.fomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ShiftParserTest {
    private fun now(): Calendar = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 8, 15, 34, 0); set(Calendar.MILLISECOND, 0) }

    @Test fun shawnOffer() {
        val s = ShiftParser.parse("are you available Dec 10, 9a-2p av tech at Loews for Encore?", now())
        assertEquals(ShiftParser.Kind.OFFER, s.kind)
        assertEquals("Dec 10", s.date)
        assertEquals("9a–2p", s.time)
        assertEquals("av tech", s.role)
        assertEquals("Loews", s.venue)
        assertEquals("Encore", s.client)
        val c = Calendar.getInstance().apply { timeInMillis = s.startMillis!! }
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY)); assertEquals(10, c.get(Calendar.DAY_OF_MONTH))
        val e = Calendar.getInstance().apply { timeInMillis = s.endMillis!! }
        assertEquals(14, e.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun shawnTomorrowIsUrgent() {
        val s = ShiftParser.parse("are you available TOMORROW Dec 9, 1p-6p av tech at Loews for Encore?", now())
        assertEquals(ShiftParser.Kind.OFFER, s.kind)
        assertTrue(s.urgent)
        assertEquals("1p–6p", s.time)
        assertTrue(s.date!!.endsWith("Dec 9"))
        val c = Calendar.getInstance().apply { timeInMillis = s.startMillis!! }
        assertEquals(13, c.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun disregardCancels() = assertEquals(ShiftParser.Kind.CANCELLED, ShiftParser.parse("please disregard that pop up for tomorrow", now()).kind)

    @Test fun scheduledConfirms() = assertEquals(ShiftParser.Kind.CONFIRMED, ShiftParser.parse("scheduled, thank you", now()).kind)

    @Test fun januaryOfferRollsToNextYear() {
        val s = ShiftParser.parse("can you work Jan 3, 6p-11p at Gaylord Opryland for PSAV", now())
        val c = Calendar.getInstance().apply { timeInMillis = s.startMillis!! }
        assertEquals(2027, c.get(Calendar.YEAR)); assertEquals(18, c.get(Calendar.HOUR_OF_DAY))
        assertEquals("Gaylord Opryland", s.venue)
    }

    @Test fun startTakesEndMeridiem() {
        val s = ShiftParser.parse("are you available 12/12 7-11p at Ryman", now())
        val c = Calendar.getInstance().apply { timeInMillis = s.startMillis!! }
        assertEquals(19, c.get(Calendar.HOUR_OF_DAY)); assertNotNull(s.endMillis)
        assertEquals("Dec 12", s.date)
    }

    @Test fun plainTextIsOther() = assertEquals(ShiftParser.Kind.OTHER, ShiftParser.parse("Happy holidays!", now()).kind)

    @Test fun summaryReadsWell() = assertEquals(
        "Dec 10 · 9a–2p · av tech at Loews (Encore)",
        ShiftParser.parse("are you available Dec 10, 9a-2p av tech at Loews for Encore?", now()).summary()
    )

    @Test fun timeChangeIsDetected() {
        val s = ShiftParser.parse("time change: Dec 10 now 10a-3p at Loews", now())
        assertEquals(ShiftParser.Kind.CHANGED, s.kind)
        assertEquals("10a–3p", s.time)
    }

    @Test fun offerStillWinsOverChangeWords() =
        assertEquals(ShiftParser.Kind.OFFER, ShiftParser.parse("are you available Dec 12 9a-2p, call time moved", now()).kind)
}
