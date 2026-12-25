package com.myagkov.whenthen.data

import org.json.JSONArray
import org.json.JSONObject

/** Те, що людина налаштувала сама. Де стоїть машина й журнал сюди не потрапляють. */
data class Backup(
    val savedAt: Long,
    val rules: List<Rule>,
    val places: List<Place>,
    val cars: List<BtDevice>,
    val quiet: QuietHours,
    val theme: String,
) {
    fun toText(): String = JSONObject()
        .put("app", APP).put("format", FORMAT).put("savedAt", savedAt)
        .put("rules", JSONArray(rules.map(Store::ruleJson)))
        .put("places", JSONArray(places.map(Store::placeJson)))
        .put("cars", JSONArray(cars.map { JSONObject().put("address", it.address).put("name", it.name) }))
        .put(
            "quiet",
            JSONObject().put("enabled", quiet.enabled).put("from", quiet.fromMinute)
                .put("to", quiet.toMinute).put("pause", quiet.pause),
        )
        .put("theme", theme)
        .toString(2)

    companion object {
        private const val APP = "WhenThen"
        private const val FORMAT = 1
        private val MINUTES = 0 until 24 * 60

        fun current(now: Long) = Backup(
            now, Store.rules, Store.places, Store.cars.map { BtDevice(it.address, it.name) }, Store.quiet, Store.theme,
        )

        /**
         * null – не наша копія, пошкоджена або з новішої версії. Перевіряємо все до відновлення:
         * хибна координата чи година валила б застосунок при кожному запуску.
         */
        fun parse(text: String): Backup? = runCatching {
            val json = JSONObject(text)
            require(json.getString("app") == APP && json.getInt("format") in 1..FORMAT)
            val places = json.getJSONArray("places").objects().map(Store::placeFrom)
            require(places.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && it.radius in RADIUS })
            require(places.distinctBy { it.id }.size == places.size)
            val rules = json.getJSONArray("rules").objects().map(Store::ruleFrom)
            require(rules.all { r -> r.fromMinute in MINUTES && r.toMinute in MINUTES && r.days.all { it in 1..7 } })
            val quiet = json.getJSONObject("quiet")
            Backup(
                savedAt = json.getLong("savedAt"),
                rules = rules,
                places = places,
                cars = json.getJSONArray("cars").objects().map { BtDevice(it.getString("address"), it.getString("name")) },
                quiet = QuietHours(
                    quiet.getBoolean("enabled"), quiet.getInt("from"), quiet.getInt("to"), quiet.getBoolean("pause"),
                ).also { require(it.fromMinute in MINUTES && it.toMinute in MINUTES) },
                theme = json.getString("theme").takeIf { it == Store.LIGHT || it == Store.DARK }.orEmpty(),
            )
        }.getOrNull()

        private val RADIUS = RuleLogic.RADII.first()..RuleLogic.RADII.last()

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    }
}
