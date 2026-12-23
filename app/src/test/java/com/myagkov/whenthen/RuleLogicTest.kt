package com.myagkov.whenthen

import com.myagkov.whenthen.data.Decision
import com.myagkov.whenthen.data.QuietHours
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleLogicTest {
    private val t0 = 1_800_000_000_000L
    private val wed = LocalDateTime.of(2026, 12, 23, 8, 0) // середа
    private fun after(ms: Long, rule: Rule = Rule()) = RuleLogic.decide(rule, t0, t0 + ms, wed)

    @Test fun firstTimeFires() = assertEquals(Decision.FIRE, RuleLogic.decide(Rule(), 0, t0, wed))

    @Test fun cooldown() {
        assertEquals(Decision.DUPLICATE, after(5_000))
        assertEquals(Decision.COOLDOWN, after(60_000))
        assertEquals(Decision.FIRE, after(600_000))
        assertEquals(Decision.FIRE, after(60_000, Rule(cooldown = false)))
        assertEquals(Decision.DUPLICATE, after(5_000, Rule(cooldown = false)))
    }

    @Test fun clockMovedBackStillFires() = assertEquals(Decision.FIRE, after(-60_000))

    @Test fun window() {
        val r = Rule(window = true)
        assertEquals(Decision.FIRE, RuleLogic.decide(r, 0, t0, wed))
        assertEquals(Decision.OUT_OF_WINDOW, RuleLogic.decide(r, 0, t0, wed.withHour(11)))
        assertFalse(RuleLogic.inWindow(r, wed.plusDays(3))) // субота
    }

    @Test fun windowOverMidnight() {
        val r = Rule(window = true, fromMinute = 22 * 60, toMinute = 2 * 60, days = setOf(3))
        assertTrue(RuleLogic.inWindow(r, wed.withHour(23)))
        assertTrue(RuleLogic.inWindow(r, wed.plusDays(1).withHour(1)))
        assertFalse(RuleLogic.inWindow(r, wed.withHour(1)))
    }

    @Test fun networkGroup() {
        val home = listOf("Home", "Home_5G")
        assertTrue(RuleLogic.groupChanged(home, "Home", setOf("Home"))) // прийшли
        assertFalse(RuleLogic.groupChanged(home, "Home_5G", setOf("Home", "Home_5G"))) // перемкнулися
        assertFalse(RuleLogic.groupChanged(home, "Home", setOf("Home_5G"))) // стара мережа зникла
        assertTrue(RuleLogic.groupChanged(home, "Home_5G", emptySet())) // пішли
        assertFalse(RuleLogic.groupChanged(home, "Cafe", emptySet()))
    }

    @Test fun quietHours() {
        val night = QuietHours(enabled = true)
        assertTrue(RuleLogic.isQuiet(night, 23 * 60))
        assertTrue(RuleLogic.isQuiet(night, 3 * 60))
        assertFalse(RuleLogic.isQuiet(night, 7 * 60))
        assertFalse(RuleLogic.isQuiet(night, 12 * 60))
        assertFalse(RuleLogic.isQuiet(night.copy(enabled = false), 3 * 60))
        val lunch = QuietHours(true, 13 * 60, 14 * 60)
        assertTrue(RuleLogic.isQuiet(lunch, 13 * 60 + 30))
        assertFalse(RuleLogic.isQuiet(lunch, 14 * 60))
    }

    @Test fun networkPlaceholder() = assertEquals("Дім", RuleLogic.fill("{мережа}", "Дім", ""))

    @Test fun placeholders() = assertEquals(
        "Mazda о 08:05", RuleLogic.fill("{пристрій} о {час}", "Mazda", RuleLogic.clock(485))
    )
}
