package com.myagkov.whenthen

import com.myagkov.whenthen.data.Backup
import com.myagkov.whenthen.data.BtDevice
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.QuietHours
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val car = BtDevice("00:11", "Mazda \"CX-5\"")
    private val full = Backup(
        savedAt = 1_800_000_000_000L,
        rules = listOf(
            Rule(
                id = 3, name = "Дім & робота", enabled = false, source = Source.PLACE, trigger = Trigger.DISCONNECT,
                address = "map", deviceName = "Дім", title = "Т", text = "рядок\nдругий", sound = false,
                repeatUntilDone = true, cooldown = false, window = true, fromMinute = 0, toMinute = 1439,
                days = setOf(6, 7), places = listOf(2, 5), once = true,
                appPackage = "a.b", appLabel = "Карти", autoOpen = true,
            ),
            Rule(id = 4, name = "BT", address = car.address, deviceName = car.name, devices = listOf(car)),
            Rule(id = 5, source = Source.WIFI, address = "Home", deviceName = "Home", networks = listOf("Home", "Home_5G")),
        ),
        places = listOf(Place(2, "Дім", 50.45, 30.52, 50), Place(5, "Дача", -33.9, 151.2, 10_000)),
        cars = listOf(car),
        quiet = QuietHours(true, 1380, 420, false),
        theme = "dark",
    )

    @Test fun roundTrip() = assertEquals(full, Backup.parse(full.toText()))

    @Test fun empty() {
        val none = Backup(1, emptyList(), emptyList(), emptyList(), QuietHours(), "")
        assertEquals(none, Backup.parse(none.toText()))
    }

    @Test fun badFiles() {
        val text = full.toText()
        listOf(
            "", "{}", "[]", "привіт", text.dropLast(40),
            text.replace("\"WhenThen\"", "\"Other\""),
            text.replace("\"format\": 1", "\"format\": 2"),
            full.copy(places = listOf(Place(2, "x", 95.0, 0.0, 100))).toText(),
            full.copy(places = listOf(Place(2, "x", 1.0, 0.0, -5))).toText(),
            full.copy(places = listOf(Place(2, "x"), Place(2, "y"))).toText(),
            full.copy(rules = listOf(Rule(fromMinute = 1440))).toText(),
            full.copy(rules = listOf(Rule(days = setOf(8)))).toText(),
            full.copy(quiet = QuietHours(fromMinute = -1)).toText(),
        ).forEach { assertNull(it.take(60), Backup.parse(it)) }
    }
}
