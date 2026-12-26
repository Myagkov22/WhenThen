package com.myagkov.whenthen.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject

data class LogEntry(val time: Long, val rule: String, val what: String, val system: Boolean = false)

/** Правила, журнал і стан нагадувань. Усі виклики – з головного потоку. */
object Store {
    private const val LOG_LIMIT = 200
    const val LIGHT = "light"
    const val DARK = "dark"

    private lateinit var prefs: SharedPreferences

    var rules by mutableStateOf<List<Rule>>(emptyList())
        private set
    var log by mutableStateOf<List<LogEntry>>(emptyList())
        private set

    /** Тема застосунку: порожня – як у телефоні, [LIGHT] або [DARK]. */
    var theme by mutableStateOf("")
        private set

    var quiet by mutableStateOf(QuietHours())
        private set

    /** Машини, місце яких запам'ятовуємо. */
    var cars by mutableStateOf<List<Car>>(emptyList())
        private set

    /** Збережені місця, спільні для всіх правил. */
    var places by mutableStateOf<List<Place>>(emptyList())
        private set

    /** Зони, які система вже взяла під нагляд. */
    var fences: Set<String> = emptySet()
        private set

    /** Мережі Wi-Fi, у яких телефон зараз є (див. WifiMonitor). */
    var present: Set<String> = emptySet()
        private set

    /** Останні 10 мереж, до яких підключався телефон, найновіші перші. */
    var seen by mutableStateOf<List<String>>(emptyList())
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("whenthen", Context.MODE_PRIVATE)
        val placesSaved = prefs.contains("places")
        places = if (placesSaved) array("places").map(::placeFrom) else oldPlaces()
        rules = array("rules").map(::ruleFrom)
        if (!placesSaved) {
            writePlaces()
            writeRules()
        }
        log = array("log").map { LogEntry(it.getLong("t"), it.getString("r"), it.getString("w"), it.optBoolean("s")) }
        theme = prefs.getString("theme", "").orEmpty()
        val hours = QuietHours()
        quiet = QuietHours(
            prefs.getBoolean("quiet", hours.enabled),
            prefs.getInt("quietFrom", hours.fromMinute),
            prefs.getInt("quietTo", hours.toMinute),
            prefs.getBoolean("quietPause", hours.pause),
        )
        present = strings("present").toSet()
        fences = strings("fences").toSet()
        seen = strings("seen")
        cars = readCars()
    }

    /** Стан перевірки оновлень. */
    var updateCheckedAt: Long
        get() = prefs.getLong("updateCheckedAt", 0)
        set(value) {
            prefs.edit().putLong("updateCheckedAt", value).commit()
        }
    /** Найновіша збірка, про яку вже знаємо: щоб картка оновлення не зникала після перезапуску. */
    var updateLatest: Long
        get() = prefs.getLong("updateLatest", 0)
        set(value) {
            prefs.edit().putLong("updateLatest", value).commit()
        }

    /** Коли натиснули «Оновити», але ще бракувало дозволу на встановлення; 0 – не чекаємо. */
    var updateWanted: Long
        get() = prefs.getLong("updateWanted", 0)
        set(value) {
            prefs.edit().putLong("updateWanted", value).commit()
        }
    var updateNotified: Long
        get() = prefs.getLong("updateNotified", 0)
        set(value) {
            prefs.edit().putLong("updateNotified", value).commit()
        }
    /** Мова, вибрана в налаштуваннях до Android 13; порожня – як у телефоні. */
    var language: String
        get() = prefs.getString("language", "").orEmpty()
        set(value) {
            prefs.edit().putString("language", value).commit()
        }
    var updateNotify: Boolean
        get() = prefs.getBoolean("updateNotify", true)
        set(value) {
            prefs.edit().putBoolean("updateNotify", value).commit()
        }

    fun updateTheme(value: String) {
        theme = value
        prefs.edit().putString("theme", value).commit()
    }

    fun updateQuiet(hours: QuietHours) {
        quiet = hours
        prefs.edit().putBoolean("quiet", hours.enabled)
            .putInt("quietFrom", hours.fromMinute).putInt("quietTo", hours.toMinute)
            .putBoolean("quietPause", hours.pause).commit()
    }

    /** Вибір машин у налаштуваннях. Збережені місця тих, що лишилися, не губимо. */
    fun updateCars(devices: List<BtDevice>) = writeCars(
        devices.map { device ->
            cars.firstOrNull { it.address == device.address }?.copy(name = device.name) ?: Car(device.address, device.name)
        }
    )

    fun updateParked(address: String, place: ParkedCar?) =
        writeCars(cars.map { if (it.address == address) it.copy(parked = place) else it })

    fun markTrip(address: String) =
        writeCars(cars.map { if (it.address == address) it.copy(trip = System.currentTimeMillis()) else it })

    private fun writeCars(list: List<Car>) {
        cars = list
        val json = JSONArray()
        list.forEach { car ->
            json.put(
                JSONObject().put("address", car.address).put("name", car.name).put("trip", car.trip)
                    .put("parked", car.parked?.let {
                        JSONObject().put("lat", it.lat).put("lon", it.lon).put("acc", it.accuracy).put("t", it.time)
                    })
            )
        }
        prefs.edit().putString("cars", json.toString()).commit()
    }

    private fun readCars(): List<Car> {
        fun place(o: JSONObject) = ParkedCar(o.getDouble("lat"), o.getDouble("lon"), o.getInt("acc"), o.getLong("t"))
        if (prefs.contains("cars")) {
            return array("cars").map {
                Car(it.getString("address"), it.getString("name"), it.optJSONObject("parked")?.let(::place), it.optLong("trip"))
            }
        }
        // До 0.5 машина була одна.
        val address = prefs.getString("carAddress", "").orEmpty()
        if (address.isEmpty()) return emptyList()
        val parked = prefs.getString("parked", null)?.let { place(JSONObject(it)) }
        return listOf(Car(address, prefs.getString("carName", "").orEmpty(), parked))
    }

    fun placeJson(place: Place): JSONObject =
        JSONObject().put("id", place.id).put("name", place.name)
            .put("lat", place.lat).put("lon", place.lon).put("radius", place.radius)

    fun placeFrom(o: JSONObject) = Place(
        o.getInt("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"), o.getInt("radius"),
    )

    /** До 0.7 місце лежало просто в правилі. */
    private fun oldPlace(o: JSONObject): Place? =
        if (o.optString("source") != Source.PLACE.name || !o.has("lat")) null
        else Place(0, o.getString("deviceName"), o.getDouble("lat"), o.getDouble("lon"), o.optInt("radius", 150))

    private fun oldPlaces(): List<Place> = RuleLogic.mergePlaces(array("rules").mapNotNull(::oldPlace))

    private fun writePlaces() {
        val json = JSONArray()
        places.forEach { json.put(placeJson(it)) }
        prefs.edit().putString("places", json.toString()).commit()
    }

    fun place(id: Int): Place? = places.firstOrNull { it.id == id }

    fun savePlace(place: Place): Place {
        // Номер видаленого місця вдруге не використовуємо: система могла ще не забути його зону.
        val next = maxOf(prefs.getInt("nextPlace", 1), (places.maxOfOrNull { it.id } ?: 0) + 1)
        val saved = if (place.id == 0) place.copy(id = next) else place
        if (place.id == 0) prefs.edit().putInt("nextPlace", next + 1).commit()
        places = if (place.id == 0) places + saved else places.map { if (it.id == saved.id) saved else it }
        writePlaces()
        return saved
    }

    fun deletePlace(id: Int) {
        places = places.filter { it.id != id }
        writePlaces()
    }

    /** Збережені правила, які реагують на це місце. */
    fun rulesAt(placeId: Int): List<Rule> =
        rules.filter { it.source == Source.PLACE && placeId in it.places }

    /** Назва пристрою, мереж або місць правила. */
    fun sourceName(rule: Rule): String =
        if (rule.source == Source.PLACE) rule.places.mapNotNull { place(it)?.name }.joinToString(", ")
        else rule.deviceName

    fun updateFences(ids: Set<String>) {
        fences = ids
        prefs.edit().putString("fences", JSONArray(ids.toList()).toString()).commit()
    }

    /** Чи потрібна геолокація у фоні хоч для чогось. */
    fun needsLocation(): Boolean =
        cars.isNotEmpty() || rules.any { it.enabled && it.source != Source.BLUETOOTH }

    /** Правила Wi-Fi або місць, за якими треба стежити саме зараз. */
    fun watched(source: Source): List<Rule> {
        val now = LocalDateTime.now()
        return rules.filter { it.source == source && RuleLogic.isWatched(it, quiet, now) }
    }

    fun updatePresent(networks: Set<String>) {
        present = networks
        prefs.edit().putString("present", JSONArray(networks.toList()).toString()).commit()
    }

    fun markSeen(ssid: String) {
        if (seen.firstOrNull() == ssid) return
        seen = (listOf(ssid) + (seen - ssid)).take(10)
        prefs.edit().putString("seen", JSONArray(seen).toString()).commit()
    }

    /** До 0.8.6 останні мережі губилися при перезапуску. Один раз збираємо їх із журналу й правил. */
    fun recallSeen(connectedText: String) {
        if (prefs.getBoolean("seenRecalled", false)) return
        val logged = log.sortedByDescending { it.time }.filter { it.system && it.what == connectedText }.map { it.rule }
        val chosen = rules.filter { it.source == Source.WIFI }.flatMap { it.networks }
        seen = (seen + logged + chosen).distinct().take(10)
        prefs.edit().putString("seen", JSONArray(seen).toString()).putBoolean("seenRecalled", true).commit()
    }

    fun rule(id: Int): Rule? = rules.firstOrNull { it.id == id }

    fun save(rule: Rule): Rule {
        val saved = if (rule.id == 0) {
            val id = prefs.getInt("nextId", 1)
            prefs.edit().putInt("nextId", id + 1).commit()
            rule.copy(id = id)
        } else {
            rule
        }
        rules = if (rule.id == 0) rules + saved else rules.map { if (it.id == saved.id) saved else it }
        writeRules()
        return saved
    }

    /**
     * Замінює правила, місця й машини тими, що в копії. Номери даємо нові: за старими
     * система ще може тримати зони й сповіщення попередніх правил.
     */
    fun restore(backup: Backup) {
        rules.forEach { delete(it.id) }
        val old = places.map { it.id }
        val ids = backup.places.associate { it.id to savePlace(it.copy(id = 0)).id }
        old.forEach(::deletePlace)
        backup.rules.forEach { rule -> save(rule.copy(id = 0, places = rule.places.mapNotNull(ids::get))) }
        updateCars(backup.cars)
        updateQuiet(backup.quiet)
        updateTheme(backup.theme)
    }

    fun delete(id: Int) {
        rules = rules.filter { it.id != id }
        writeRules()
        resetFired(id)
        prefs.edit().remove("active_$id").remove("at_$id").remove("by_$id").remove("key_$id").commit()
    }

    /** Паузу рахуємо окремо для кожного пристрою: [key] – його адреса. */
    fun lastFired(id: Int, key: String): Long = prefs.getLong("last_${id}_$key", 0)

    fun setLastFired(id: Int, key: String, time: Long) {
        prefs.edit().putLong("last_${id}_$key", time).commit()
    }

    fun resetFired(id: Int) {
        val edit = prefs.edit().remove("last_$id")
        prefs.all.keys.filter { it.startsWith("last_${id}_") }.forEach { edit.remove(it) }
        edit.commit()
    }

    /** Що саме й коли викликало останнє сповіщення: для тексту й щоб знати, коли його прибрати. */
    fun setFiredBy(id: Int, key: String, name: String, time: Long) {
        prefs.edit().putString("key_$id", key).putString("by_$id", name).putLong("at_$id", time).commit()
    }

    fun firedKey(id: Int): String = prefs.getString("key_$id", "").orEmpty()
    fun firedName(id: Int): String = prefs.getString("by_$id", "").orEmpty()
    fun firedAt(id: Int): Long = prefs.getLong("at_$id", 0)

    /** Нагадування показане або відкладене, і на нього ще не відреагували. */
    fun isActive(id: Int): Boolean = prefs.getBoolean("active_$id", false)
    fun setActive(id: Int, active: Boolean) {
        prefs.edit().putBoolean("active_$id", active).commit()
    }

    /** До якого часу відкладено нагадування; 0 – не відкладено. Сам будильник система може забути. */
    fun snoozedUntil(id: Int): Long = prefs.getLong("snooze_$id", 0)
    fun setSnoozed(id: Int, until: Long) {
        prefs.edit().apply { if (until > 0) putLong("snooze_$id", until) else remove("snooze_$id") }.commit()
    }

    fun addLog(rule: Rule, what: String) = add(LogEntry(System.currentTimeMillis(), rule.name, what))

    /** Службовий запис: видно в журналі, але не на головному екрані. */
    fun addSystemLog(name: String, what: String) =
        add(LogEntry(System.currentTimeMillis(), name, what, system = true))

    private fun add(entry: LogEntry) {
        log = (listOf(entry) + log).take(LOG_LIMIT)
        writeLog()
    }

    fun clearLog() {
        log = emptyList()
        writeLog()
    }

    private fun strings(key: String): List<String> {
        val json = JSONArray(prefs.getString(key, "[]"))
        return (0 until json.length()).map { json.getString(it) }
    }

    private fun array(key: String): List<JSONObject> {
        val json = JSONArray(prefs.getString(key, "[]"))
        return (0 until json.length()).map { json.getJSONObject(it) }
    }

    private fun writeLog() {
        val json = JSONArray()
        log.forEach { json.put(JSONObject().put("t", it.time).put("r", it.rule).put("w", it.what).put("s", it.system)) }
        prefs.edit().putString("log", json.toString()).commit()
    }

    private fun writeRules() {
        val json = JSONArray()
        rules.forEach { json.put(ruleJson(it)) }
        prefs.edit().putString("rules", json.toString()).commit()
    }

    fun ruleJson(r: Rule): JSONObject =
        JSONObject()
            .put("id", r.id).put("name", r.name).put("enabled", r.enabled)
            .put("source", r.source.name).put("trigger", r.trigger.name)
            .put("address", r.address).put("deviceName", r.deviceName)
            .put("title", r.title).put("text", r.text)
            .put("sound", r.sound).put("repeat", r.repeatUntilDone)
            .put("cooldown", r.cooldown).put("window", r.window)
            .put("from", r.fromMinute).put("to", r.toMinute)
            .put("days", JSONArray(r.days.sorted()))
            .put("networks", JSONArray(r.networks))
            .put("devices", JSONArray(r.devices.map { JSONObject().put("a", it.address).put("n", it.name) }))
            .put("places", JSONArray(r.places))
            .put("once", r.once)
            .put("appPackage", r.appPackage).put("appLabel", r.appLabel).put("autoOpen", r.autoOpen)

    fun ruleFrom(o: JSONObject): Rule {
        val days = o.getJSONArray("days")
        val source = Source.valueOf(o.optString("source", Source.BLUETOOTH.name))
        // До 0.4 у правилі була лише одна мережа, в address.
        val saved = o.optJSONArray("networks")
        val networks = when {
            saved != null -> (0 until saved.length()).map { saved.getString(it) }
            source == Source.WIFI -> listOf(o.getString("address"))
            else -> emptyList()
        }
        // До 0.5 у правилі був один пристрій.
        val paired = o.optJSONArray("devices")
        val devices = when {
            paired != null -> (0 until paired.length()).map {
                val d = paired.getJSONObject(it)
                BtDevice(d.getString("a"), d.getString("n"))
            }
            source == Source.BLUETOOTH -> listOf(BtDevice(o.getString("address"), o.getString("deviceName")))
            else -> emptyList()
        }
        val spots = o.optJSONArray("places")
        val placeIds = when {
            spots != null -> (0 until spots.length()).map { spots.getInt(it) }
            else -> oldPlace(o)?.let { old -> places.firstOrNull { it.copy(id = 0) == old } }
                ?.let { listOf(it.id) }.orEmpty()
        }
        return Rule(
            id = o.getInt("id"),
            name = o.getString("name"),
            enabled = o.getBoolean("enabled"),
            source = source,
            trigger = Trigger.valueOf(o.getString("trigger")),
            address = o.getString("address"),
            deviceName = o.getString("deviceName"),
            title = o.getString("title"),
            text = o.getString("text"),
            sound = o.getBoolean("sound"),
            repeatUntilDone = o.getBoolean("repeat"),
            cooldown = o.getBoolean("cooldown"),
            window = o.getBoolean("window"),
            fromMinute = o.getInt("from"),
            toMinute = o.getInt("to"),
            days = (0 until days.length()).map { days.getInt(it) }.toSet(),
            networks = networks,
            devices = devices,
            places = placeIds,
            once = o.optBoolean("once"),
            appPackage = o.optString("appPackage"),
            appLabel = o.optString("appLabel"),
            autoOpen = o.optBoolean("autoOpen"),
        )
    }
}
