package com.myagkov.whenthen.data

import java.time.LocalDateTime

enum class Source { BLUETOOTH, WIFI, PLACE }

enum class Trigger {
    CONNECT, DISCONNECT;

    fun opposite(): Trigger = if (this == CONNECT) DISCONNECT else CONNECT
}

/** Пристрій Bluetooth: тримаємося за адресу, назва лише для показу. */
data class BtDevice(val address: String, val name: String)

/** Збережене місце. Правила посилаються на нього за [id], тож зміна діє в усіх одразу. */
data class Place(
    /** 0 – ще не збережене. */
    val id: Int = 0,
    val name: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    /** Радіус зони в метрах. */
    val radius: Int = 150,
)

data class Rule(
    /** 0 – правило ще не збережене. */
    val id: Int = 0,
    val name: String = "",
    val enabled: Boolean = true,
    val source: Source = Source.BLUETOOTH,
    val trigger: Trigger = Trigger.CONNECT,
    /** Bluetooth: адреса, тож перейменування пристрою правило не ламає. Wi-Fi: назва мережі. */
    val address: String = "",
    val deviceName: String = "",
    val title: String = "",
    val text: String = "",
    val sound: Boolean = true,
    val repeatUntilDone: Boolean = false,
    val cooldown: Boolean = true,
    val window: Boolean = false,
    val fromMinute: Int = 6 * 60,
    val toMinute: Int = 11 * 60,
    /** 1 – понеділок, 7 – неділя. */
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    /** Bluetooth: спрацьовує будь-який із них. */
    val devices: List<BtDevice> = emptyList(),
    /** Wi-Fi: мережі одного місця, наприклад Home і Home_5G. */
    val networks: List<String> = emptyList(),
    /** Місця: спрацьовує будь-яке з них. */
    val places: List<Int> = emptyList(),
    /** Спрацювало один раз і вимкнулося. */
    val once: Boolean = false,
    /** Застосунок, який пропонуємо або відкриваємо. */
    val appPackage: String = "",
    val appLabel: String = "",
    val autoOpen: Boolean = false,
) {
    /** Копія для протилежної події: «підключився» → «відключився». */
    fun opposite(copyName: String): Rule =
        copy(id = 0, name = copyName, trigger = trigger.opposite(), enabled = true)

    /** Чи вибрано, на що реагувати. */
    val hasSource: Boolean get() = if (source == Source.PLACE) places.isNotEmpty() else address.isNotEmpty()

    val hasPush: Boolean get() = title.isNotBlank() || text.isNotBlank()
}

/** Машина, місце якої запам'ятовуємо. */
data class Car(
    val address: String,
    val name: String,
    val parked: ParkedCar? = null,
    /** Коли телефон востаннє підключився до машини. */
    val trip: Long = 0,
) {
    /** Машину вже брали, а нового місця не дізналися: точка лишилася від попередньої стоянки. */
    val outdated: Boolean get() = parked != null && trip > parked.time
}

/** Де залишили машину. */
data class ParkedCar(val lat: Double, val lon: Double, val accuracy: Int, val time: Long)

/** Тихі години: сповіщення приходять, але без звуку й вібрації. */
data class QuietHours(
    val enabled: Boolean = false,
    val fromMinute: Int = 23 * 60,
    val toMinute: Int = 7 * 60,
    /** Не стежити в цей час за Wi-Fi й місцями зовсім. Bluetooth нічого не коштує, його лишаємо. */
    val pause: Boolean = true,
)

enum class Decision { FIRE, DUPLICATE, COOLDOWN, OUT_OF_WINDOW }

/** Чиста логіка без Android, перевіряється юніт-тестами. */
object RuleLogic {
    const val COOLDOWN_MS = 10 * 60_000L

    /** Деякі пристрої підключаються двома каналами і дають дві події поспіль. */
    const val DUPLICATE_MS = 15_000L

    fun decide(rule: Rule, lastFired: Long, nowMs: Long, now: LocalDateTime): Decision {
        val passed = nowMs - lastFired
        val known = lastFired > 0 && passed >= 0
        return when {
            known && passed < DUPLICATE_MS -> Decision.DUPLICATE
            rule.window && !inWindow(rule, now) -> Decision.OUT_OF_WINDOW
            rule.cooldown && known && passed < COOLDOWN_MS -> Decision.COOLDOWN
            else -> Decision.FIRE
        }
    }

    fun inWindow(rule: Rule, now: LocalDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value
        val yesterday = now.dayOfWeek.minus(1).value
        val from = rule.fromMinute
        val to = rule.toMinute
        return when {
            from == to -> today in rule.days
            from < to -> today in rule.days && minute >= from && minute < to
            // Проміжок через північ: після 00:00 рахується день, коли він почався.
            else -> (minute >= from && today in rule.days) || (minute < to && yesterday in rule.days)
        }
    }

    /**
     * Чи змінилося щось для групи мереж. Перехід Home → Home_5G – ні: інша мережа
     * групи ще «на місці», тому це не прихід і не вихід.
     */
    fun groupChanged(networks: List<String>, ssid: String, present: Set<String>): Boolean =
        ssid in networks && networks.none { it != ssid && it in present }

    /** Поділки радіуса: дрібні спочатку, крупні далі, щоб і 150 м, і 10 км легко виставити. */
    val RADII: List<Int> =
        (50..300 step 25) + (350..1000 step 50) + (1250..5000 step 250) + (5500..10_000 step 500)

    fun radiusIndex(radius: Int): Int =
        RADII.indices.minBy { kotlin.math.abs(RADII[it] - radius) }

    /** До 0.7 місце зберігалося в кожному правилі окремо: однакові об'єднуємо й нумеруємо. */
    fun mergePlaces(found: List<Place>): List<Place> =
        found.map { it.copy(id = 0) }.distinct().mapIndexed { index, place -> place.copy(id = index + 1) }

    const val DAY_MS = 24 * 60 * 60_000L

    /** Непрочитане нагадування старше за пів доби після перезавантаження вже не повертаємо. */
    private const val STALE_MS = DAY_MS / 2

    enum class Restore { NOTHING, REMIND_NOW, WAIT, SHOW_AGAIN }

    /**
     * Перезавантаження телефона й оновлення застосунку стирають і будильники, і сповіщення.
     * Що зробити з нагадуванням, на яке ще не відреагували. [snoozedUntil] 0 – не відкладали.
     */
    fun restore(rule: Rule, active: Boolean, snoozedUntil: Long, firedAt: Long, visible: Boolean, now: Long): Restore = when {
        !active -> Restore.NOTHING
        snoozedUntil > now -> Restore.WAIT
        snoozedUntil > 0 -> Restore.REMIND_NOW
        visible -> Restore.NOTHING
        rule.repeatUntilDone || now - firedAt in 0..STALE_MS -> Restore.SHOW_AGAIN
        else -> Restore.NOTHING
    }

    /** Коли перевірити оновлення: через добу після останньої перевірки, а не після запуску. */
    fun nextUpdateCheck(checkedAt: Long, now: Long): Long =
        if (checkedAt !in 1..now) now + DAY_MS / 24 else maxOf(checkedAt + DAY_MS, now + DAY_MS / 96)

    /** Точність, з якою пошук місця можна закінчувати, і точність, яку вважаємо приблизною. */
    const val GOOD_METERS = 15
    const val ROUGH_METERS = 50

    /** Гірше за це – вже не місце машини, а «десь у цьому районі». */
    const val USELESS_METERS = 1_000

    private const val WALK_SPEED = 1.3f
    private const val CITY_SPEED = 5f
    private const val JAM_SPEED = 3f

    /**
     * Справжня похибка місця машини в метрах. [age] – секунди від зупинки. Після неї людина
     * відходить від машини, а вимір, зроблений раніше, – це точка на дорозі: машина ще їхала.
     */
    fun carError(accuracy: Float, age: Float, speed: Float?): Float = when {
        age >= 0 -> accuracy + age * WALK_SPEED
        age >= -10 -> accuracy - age * (speed ?: CITY_SPEED)
        // Давній вимір міг бути й на світлофорі, тож нульовій швидкості не віримо.
        else -> accuracy - age * maxOf(speed ?: CITY_SPEED, JAM_SPEED)
    }

    /**
     * Машина на мить перепідключилася на тому самому місці, а новий вимір гірший:
     * лишаємо попередню точку. Після справжньої поїздки минає більше ніж 10 хвилин
     * або точки розходяться далі за похибку.
     */
    fun keepParked(old: ParkedCar, new: ParkedCar, meters: Float): Boolean =
        new.time - old.time in 0..COOLDOWN_MS && old.accuracy <= new.accuracy &&
            meters <= old.accuracy + new.accuracy && new.accuracy <= 200

    /** Чи треба зараз стежити за мережею або місцем заради цього правила. */
    fun isWatched(rule: Rule, quiet: QuietHours, now: LocalDateTime): Boolean =
        rule.enabled && rule.source != Source.BLUETOOTH &&
            (!rule.window || inWindow(rule, now)) &&
            !(quiet.pause && isQuiet(quiet, now.hour * 60 + now.minute))

    /** Коли набір правил, за якими стежимо, зміниться наступного разу. null – ніколи. */
    fun nextChange(rules: List<Rule>, quiet: QuietHours, now: LocalDateTime): LocalDateTime? {
        fun watched(at: LocalDateTime) = rules.filter { isWatched(it, quiet, at) }.map { it.id }
        val current = watched(now)
        val edges = (rules.filter { it.window }.flatMap { listOf(it.fromMinute, it.toMinute) } +
            quiet.fromMinute + quiet.toMinute + 0).distinct().sorted()
        val midnight = now.toLocalDate().atStartOfDay()
        return (0L..8L).asSequence()
            .flatMap { day -> edges.asSequence().map { midnight.plusDays(day).plusMinutes(it.toLong()) } }
            .firstOrNull { it > now && watched(it) != current }
    }

    fun isQuiet(quiet: QuietHours, minute: Int): Boolean {
        val from = quiet.fromMinute
        val to = quiet.toMinute
        return quiet.enabled && when {
            from == to -> true // цілу добу
            from < to -> minute >= from && minute < to
            else -> minute >= from || minute < to // через північ
        }
    }

    /**
     * Позначки в тексті пуша всіма мовами застосунку: правило, написане однією мовою,
     * має працювати й після переходу на іншу. Ті самі слова – у strings.xml (mark_*).
     */
    val DEVICE_MARKS = listOf(
        "{device}", "{network}", "{place}",
        "{пристрій}", "{мережа}", "{місце}",
        "{urządzenie}", "{sieć}", "{miejsce}",
        "{Gerät}", "{Netzwerk}", "{Ort}",
        "{dispositivo}", "{red}", "{lugar}",
        "{appareil}", "{réseau}", "{lieu}",
        "{rete}", "{luogo}", "{rede}",
        "{zařízení}", "{síť}", "{místo}",
        "{dispozitiv}", "{rețea}", "{loc}",
        "{cihaz}", "{ağ}", "{yer}",
    )
    val TIME_MARKS = listOf(
        "{time}", "{час}", "{godzina}", "{Uhrzeit}", "{hora}", "{heure}", "{ora}", "{čas}", "{saat}",
    )

    fun fill(template: String, device: String, time: String): String {
        val timed = TIME_MARKS.fold(template) { text, mark -> text.replace(mark, time) }
        return DEVICE_MARKS.fold(timed) { text, mark -> text.replace(mark, device) }
    }
}
