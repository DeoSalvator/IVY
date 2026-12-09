package com.salva.ivy.fomo

import com.salva.ivy.data.db.WatchedContactEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedContactTest {
    private val shawn = WatchedContactEntity(id = 1, name = "Shawn Hayes Opteam", phones = "6155550142")

    @Test fun matchesChatName() = assertTrue(shawn.matches("Shawn Hayes Opteam"))
    @Test fun matchesNumberInAnyFormat() = assertTrue(shawn.matches("+1 (615) 555-0142"))
    @Test fun ignoresOthers() { assertFalse(shawn.matches("Mom")); assertFalse(shawn.matches("+16155550199")) }
    @Test fun shortFragmentsDontMatch() = assertFalse(shawn.matches("Sh"))
}
