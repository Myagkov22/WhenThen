package com.myagkov.whenthen

import com.myagkov.whenthen.data.Decision
import com.myagkov.whenthen.data.Car
import com.myagkov.whenthen.data.ParkedCar
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.QuietHours
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Trigger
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

    @Test fun watchOnlyWhenNeeded() {
        val off = QuietHours(enabled = false)
        val night = QuietHours(enabled = true) // 23:00–07:00
        val home = Rule(id = 1, source = Source.WIFI)
        val morning = home.copy(id = 2, window = true) // будні 06:00–11:00, зараз середа 08:00
        assertTrue(RuleLogic.isWatched(home, off, wed))
        assertFalse(RuleLogic.isWatched(home.copy(enabled = false), off, wed))
        assertFalse(RuleLogic.isWatched(home.copy(source = Source.BLUETOOTH), off, wed))
        assertFalse(RuleLogic.isWatched(home, night, wed.withHour(2)))
        assertTrue(RuleLogic.isWatched(home, night.copy(pause = false), wed.withHour(2)))
        assertFalse(RuleLogic.isWatched(morning, off, wed.withHour(12)))

        assertEquals(null, RuleLogic.nextChange(listOf(home), off, wed))
        assertEquals(null, RuleLogic.nextChange(emptyList(), night, wed))
        assertEquals(wed.withHour(23), RuleLogic.nextChange(listOf(home), night, wed))
        assertEquals(wed.plusDays(1).withHour(7), RuleLogic.nextChange(listOf(home), night, wed.withHour(23)))
        assertEquals(wed.withHour(11), RuleLogic.nextChange(listOf(morning), off, wed))
        // п'ятниця після обіду → понеділок 06:00
        assertEquals(wed.plusDays(5).withHour(6), RuleLogic.nextChange(listOf(morning), off, wed.plusDays(2).withHour(12)))
    }

    @Test fun radius() {
        assertEquals(50, RuleLogic.RADII.first())
        assertEquals(10_000, RuleLogic.RADII.last())
        assertEquals(5000, RuleLogic.RADII[RuleLogic.radiusIndex(5000)])
        assertEquals(RuleLogic.RADII.sorted().distinct(), RuleLogic.RADII)
        assertEquals(150, RuleLogic.RADII[RuleLogic.radiusIndex(150)])
    }

    @Test fun restoreAfterReboot() {
        val r = Rule(id = 1)
        fun restore(rule: Rule = r, active: Boolean = true, until: Long = 0, fired: Long = t0, visible: Boolean = false) =
            RuleLogic.restore(rule, active, until, fired, visible, t0 + 60_000)
        assertEquals(RuleLogic.Restore.WAIT, restore(until = t0 + 300_000))
        assertEquals(RuleLogic.Restore.REMIND_NOW, restore(until = t0 + 30_000))
        assertEquals(RuleLogic.Restore.NOTHING, restore(active = false, until = t0 + 300_000))
        assertEquals(RuleLogic.Restore.SHOW_AGAIN, restore())
        assertEquals(RuleLogic.Restore.NOTHING, restore(visible = true))
        assertEquals(RuleLogic.Restore.NOTHING, restore(fired = t0 - 13 * 3_600_000L))
        assertEquals(RuleLogic.Restore.SHOW_AGAIN, restore(r.copy(repeatUntilDone = true), fired = t0 - 48 * 3_600_000L))
    }

    @Test fun dailyUpdateCheckIsNotPostponedByRestarts() {
        val day = RuleLogic.DAY_MS
        assertEquals(t0 + day, RuleLogic.nextUpdateCheck(t0, t0 + 3_600_000))
        assertEquals(t0 + day, RuleLogic.nextUpdateCheck(t0, t0 + 20 * 3_600_000))
        assertTrue(RuleLogic.nextUpdateCheck(t0, t0 + 2 * day) in t0 + 2 * day..t0 + 2 * day + 3_600_000)
        assertTrue(RuleLogic.nextUpdateCheck(0, t0) > t0)
        assertTrue(RuleLogic.nextUpdateCheck(t0 + day, t0) <= t0 + day) // годинник перевели назад
    }

    @Test fun parkedPoint() {
        val exact = ParkedCar(50.45, 30.52, 12, t0)
        val rough = ParkedCar(50.4503, 30.52, 60, t0 + 60_000)
        assertTrue(RuleLogic.keepParked(exact, rough, 33f)) // зв'язок блимнув
        assertFalse(RuleLogic.keepParked(exact, rough.copy(accuracy = 8), 5f)) // новий вимір точніший
        assertFalse(RuleLogic.keepParked(exact, rough, 300f)) // машина в іншому місці
        assertFalse(RuleLogic.keepParked(exact, rough.copy(time = t0 + 3_600_000), 33f)) // була поїздка
        assertFalse(RuleLogic.keepParked(exact, rough.copy(accuracy = 2000), 900f)) // надто грубо
    }

    @Test fun carErrorCountsMovement() {
        assertEquals(10f, RuleLogic.carError(10f, 0f, null), 0.1f)
        assertEquals(36f, RuleLogic.carError(10f, 20f, 0f), 0.1f) // за 20 секунд людина відійшла
        assertEquals(5f, RuleLogic.carError(5f, -5f, 0f), 0.1f) // машина вже стояла
        assertEquals(85f, RuleLogic.carError(5f, -8f, 10f), 0.1f) // точка ще з дороги
        assertTrue(RuleLogic.carError(5f, -480f, 0f) > RuleLogic.USELESS_METERS) // світлофор 8 хвилин тому
        assertTrue(RuleLogic.carError(60f, 2f, 0f) > RuleLogic.carError(8f, 30f, 0f)) // пізній GPS кращий за грубий
    }

    @Test fun parkedPointGetsOld() {
        val car = Car("a", "Mazda", ParkedCar(50.45, 30.52, 12, t0), trip = t0 - 60_000)
        assertFalse(car.outdated)
        assertTrue(car.copy(trip = t0 + 60_000).outdated)
        assertFalse(Car("a", "Mazda", trip = t0).outdated)
    }

    @Test fun oldPlacesMerge() {
        val home = Place(0, "Дім", 50.45, 30.52, 150)
        val merged = RuleLogic.mergePlaces(listOf(home, home.copy(radius = 500), home))
        assertEquals(listOf(home.copy(id = 1), home.copy(id = 2, radius = 500)), merged)
    }

    @Test fun cloneTurnsEventAround() {
        val copy = Rule(id = 7, name = "Сів у машину", enabled = false, text = "Привіт").opposite("Сів у машину (копія)")
        assertEquals(0, copy.id)
        assertEquals(Trigger.DISCONNECT, copy.trigger)
        assertEquals("Сів у машину (копія)", copy.name)
        assertEquals("Привіт", copy.text)
        assertTrue(copy.enabled)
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

    @Test fun placeholdersInOtherLanguages() = assertEquals(
        "Home 8:05 Home", RuleLogic.fill("{place} {час} {Ort}", "Home", "8:05")
    )

    @Test fun placeholders() = assertEquals(
        "Mazda о 08:05", RuleLogic.fill("{пристрій} о {час}", "Mazda", "08:05")
    )
}
