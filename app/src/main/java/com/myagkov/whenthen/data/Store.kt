package com.myagkov.whenthen.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class LogEntry(val time: Long, val rule: String, val what: String, val system: Boolean = false)

/** Правила, журнал і стан нагадувань. Усі виклики – з головного потоку. */
object Store {
    private const val LOG_LIMIT = 200
    private lateinit var prefs: SharedPreferences

    var rules by mutableStateOf<List<Rule>>(emptyList())
        private set
    var log by mutableStateOf<List<LogEntry>>(emptyList())
        private set

    var quiet by mutableStateOf(QuietHours())
        private set

    /** Машина, місце якої запам'ятовуємо. Порожньо – не стежимо. */
    var carAddress by mutableStateOf("")
        private set
    var carName by mutableStateOf("")
        private set
    var parked by mutableStateOf<ParkedCar?>(null)
        private set

    /** Зони, які система вже взяла під нагляд. */
    var fences: Set<String> = emptySet()
        private set

    /** Мережі Wi-Fi, у яких телефон зараз є (див. WifiMonitor). */
    var present: Set<String> = emptySet()
        private set

    /** Мережі, які застосунок уже бачив, найновіші перші. */
    var seen by mutableStateOf<List<String>>(emptyList())
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("whenthen", Context.MODE_PRIVATE)
        rules = array("rules").map(::ruleFrom)
        log = array("log").map { LogEntry(it.getLong("t"), it.getString("r"), it.getString("w"), it.optBoolean("s")) }
        val hours = QuietHours()
        quiet = QuietHours(
            prefs.getBoolean("quiet", hours.enabled),
            prefs.getInt("quietFrom", hours.fromMinute),
            prefs.getInt("quietTo", hours.toMinute),
        )
        present = strings("present").toSet()
        fences = strings("fences").toSet()
        carAddress = prefs.getString("carAddress", "").orEmpty()
        carName = prefs.getString("carName", "").orEmpty()
        parked = prefs.getString("parked", null)?.let {
            val o = JSONObject(it)
            ParkedCar(o.getDouble("lat"), o.getDouble("lon"), o.getInt("acc"), o.getLong("t"))
        }
        seen = strings("seen")
    }

    fun updateQuiet(hours: QuietHours) {
        quiet = hours
        prefs.edit().putBoolean("quiet", hours.enabled)
            .putInt("quietFrom", hours.fromMinute).putInt("quietTo", hours.toMinute).commit()
    }

    fun updateCar(address: String, name: String) {
        if (address != carAddress) updateParked(null)
        carAddress = address
        carName = name
        prefs.edit().putString("carAddress", address).putString("carName", name).commit()
    }

    fun updateParked(place: ParkedCar?) {
        parked = place
        val json = place?.let {
            JSONObject().put("lat", it.lat).put("lon", it.lon).put("acc", it.accuracy).put("t", it.time).toString()
        }
        prefs.edit().putString("parked", json).commit()
    }

    fun updateFences(ids: Set<String>) {
        fences = ids
        prefs.edit().putString("fences", JSONArray(ids.toList()).toString()).commit()
    }

    /** Чи потрібна геолокація у фоні хоч для чогось. */
    fun needsLocation(): Boolean =
        carAddress.isNotEmpty() || rules.any { it.enabled && it.source != Source.BLUETOOTH }

    fun hasWifiRules(): Boolean = rules.any { it.enabled && it.source == Source.WIFI }

    fun updatePresent(networks: Set<String>) {
        present = networks
        prefs.edit().putString("present", JSONArray(networks.toList()).toString()).commit()
    }

    fun markSeen(ssid: String) {
        if (seen.firstOrNull() == ssid) return
        seen = (listOf(ssid) + (seen - ssid)).take(10)
        prefs.edit().putString("seen", JSONArray(seen).toString()).commit()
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

    fun delete(id: Int) {
        rules = rules.filter { it.id != id }
        writeRules()
        prefs.edit().remove("last_$id").remove("active_$id").commit()
    }

    fun lastFired(id: Int): Long = prefs.getLong("last_$id", 0)
    fun setLastFired(id: Int, time: Long) {
        prefs.edit().putLong("last_$id", time).commit()
    }

    /** Нагадування показане або відкладене, і на нього ще не відреагували. */
    fun isActive(id: Int): Boolean = prefs.getBoolean("active_$id", false)
    fun setActive(id: Int, active: Boolean) {
        prefs.edit().putBoolean("active_$id", active).commit()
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
        rules.forEach { r ->
            json.put(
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
                    .put("lat", r.lat).put("lon", r.lon).put("radius", r.radius)
                    .put("once", r.once)
                    .put("appPackage", r.appPackage).put("appLabel", r.appLabel).put("autoOpen", r.autoOpen)
            )
        }
        prefs.edit().putString("rules", json.toString()).commit()
    }

    private fun ruleFrom(o: JSONObject): Rule {
        val days = o.getJSONArray("days")
        val source = Source.valueOf(o.optString("source", Source.BLUETOOTH.name))
        // До 0.4 у правилі була лише одна мережа, в address.
        val saved = o.optJSONArray("networks")
        val networks = when {
            saved != null -> (0 until saved.length()).map { saved.getString(it) }
            source == Source.WIFI -> listOf(o.getString("address"))
            else -> emptyList()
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
            lat = o.optDouble("lat", 0.0),
            lon = o.optDouble("lon", 0.0),
            radius = o.optInt("radius", 150),
            once = o.optBoolean("once"),
            appPackage = o.optString("appPackage"),
            appLabel = o.optString("appLabel"),
            autoOpen = o.optBoolean("autoOpen"),
        )
    }
}
