package com.myagkov.whenthen.event

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.tr

/** Зони на карті. Стежить система, тому GPS постійно не працює. */
object Geofences {
    private const val RETRY_MS = 15 * 60_000L

    /** Про одну й ту саму невдачу пишемо в журнал один раз, а не щочверть години. */
    private var complained = false

    /** [force] – після перезавантаження телефона система забуває всі зони. */
    @SuppressLint("MissingPermission")
    fun sync(context: Context, force: Boolean = false) {
        if (force) Store.updateFences(emptySet())
        // Одна зона на місце, скільки б правил на нього не реагувало.
        val places = Store.watched(Source.PLACE).flatMap { it.places }.distinct().mapNotNull(Store::place)
        val wanted = places.associateBy { "${fenceId(it)}|${it.lat}|${it.lon}|${it.radius}" }
        val known = Store.fences
        if (wanted.keys == known) return
        val client = LocationServices.getGeofencingClient(context)

        val wantedIds = places.map(::fenceId).toSet()
        val extra = known.map { it.substringBefore('|') }.filter { it !in wantedIds }.distinct()
        if (extra.isNotEmpty()) client.removeGeofences(extra)
        Store.updateFences(known intersect wanted.keys)

        val fresh = wanted.filterKeys { it !in known }
        if (fresh.isEmpty() || !Locations.allowed(context)) return
        if (!Locations.enabled(context)) return retryLater(context)
        val request = GeofencingRequest.Builder()
            // 0: якщо ви вже в зоні, коли створюєте правило, пуш не потрібен.
            .setInitialTrigger(0)
            .addGeofences(
                fresh.values.map {
                    Geofence.Builder()
                        .setRequestId(fenceId(it))
                        .setCircularRegion(it.lat, it.lon, it.radius.toFloat())
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                        .build()
                }
            )
            .build()
        runCatching {
            client.addGeofences(request, intent(context))
                .addOnSuccessListener {
                    complained = false
                    Store.updateFences(Store.fences + fresh.keys)
                }
                .addOnFailureListener {
                    if (!complained) {
                        Store.addSystemLog(tr(R.string.log_places), tr(R.string.log_zone_rejected, it.message.orEmpty()))
                    }
                    complained = true
                    retryLater(context)
                }
        }
    }

    /**
     * Геолокацію вимкнено, і система забула зони, або вона ще не готова після запуску телефона.
     * Повідомлення про повернення геолокації Android нам не надішле, тож пробуємо самі,
     * щоразу як телефон і так не спить.
     */
    fun retryLater(context: Context) {
        context.getSystemService(AlarmManager::class.java).set(
            AlarmManager.RTC, System.currentTimeMillis() + RETRY_MS,
            PendingIntent.getBroadcast(
                context, 1, Intent(context, StartReceiver::class.java).setAction(Triggers.ACTION_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    /** Літера відрізняє зони місць від зон правил, які лишилися від версій до 0.7. */
    private fun fenceId(place: Place) = "p${place.id}"

    fun placeId(fenceId: String): Int? = fenceId.takeIf { it.startsWith("p") }?.drop(1)?.toIntOrNull()

    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, GeofenceReceiver::class.java),
        // Система дописує в намір дані про зону, тому він має бути змінним.
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    )
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WifiMonitor.remember(context)
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            // Найчастіше – вимкнули геолокацію. Зони треба буде додати знову.
            Store.updateFences(emptySet())
            Store.addSystemLog(tr(R.string.log_places), tr(R.string.log_places_stopped))
            Geofences.retryLater(context)
            return
        }
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { Geofences.placeId(it.requestId) }.distinct()
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> ids.forEach { Engine.onPlace(context, it, entered = true) }
            Geofence.GEOFENCE_TRANSITION_EXIT -> ids.forEach { Engine.onPlace(context, it, entered = false) }
        }
    }
}

object Locations {
    private const val FRESH_MS = 10 * 60_000L

    fun allowed(context: Context): Boolean = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    fun enabled(context: Context): Boolean =
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun allowedInBackground(context: Context): Boolean = allowed(context) &&
        (Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED)

    /**
     * Перша відповідь часто приходить від Wi-Fi чи вишок і помиляється на сотні метрів.
     * Тому до [limitMs] збираємо виміри, показуємо кожен кращий у [onBetter] і
     * закінчуємо, щойно точності досить. [parking] – шукаємо, де зупинилася машина: похибка
     * враховує рух до і після зупинки, а якщо вона завелика, шукаємо до [longMs].
     * Повертає дію, яка перериває пошук.
     */
    @SuppressLint("MissingPermission")
    fun precise(
        context: Context,
        limitMs: Long,
        parking: Boolean = false,
        longMs: Long = limitMs,
        onBetter: (Location) -> Unit = {},
        onDone: (Location?) -> Unit,
    ): () -> Unit {
        if (!allowed(context)) {
            onDone(null)
            return {}
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        val handler = Handler(Looper.getMainLooper())
        val started = SystemClock.elapsedRealtimeNanos()
        var best: Location? = null
        var score = Float.MAX_VALUE
        var running = true
        lateinit var callback: LocationCallback

        fun error(fix: Location): Float {
            if (!parking) return fix.accuracy
            val age = (fix.elapsedRealtimeNanos - started) / 1e9f
            return RuleLogic.carError(fix.accuracy, age, if (fix.hasSpeed()) fix.speed else null)
        }

        fun stop() {
            running = false
            client.removeLocationUpdates(callback)
            handler.removeCallbacksAndMessages(null)
        }

        fun finish() {
            if (!running) return
            stop()
            val found = best
            if (found != null) {
                if (parking) found.accuracy = score
                return onDone(found)
            }
            client.lastLocation.addOnCompleteListener { last ->
                val known = if (last.isSuccessful) last.result else null
                val recent = known?.takeIf { System.currentTimeMillis() - it.time < FRESH_MS }
                if (parking && recent != null) recent.accuracy = error(recent)
                onDone(recent?.takeIf { !parking || it.accuracy <= RuleLogic.USELESS_METERS })
            }
        }

        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (!running) return
                result.locations.forEach { fix ->
                    val age = (fix.elapsedRealtimeNanos - started) / 1e9f
                    // Збережений раніше вимір може бути з дороги.
                    if (age < -10 || !fix.hasAccuracy()) return@forEach
                    val next = error(fix)
                    if (next < score) {
                        score = next
                        best = fix
                        onBetter(fix)
                    }
                }
                // Для машини пізніші виміри вже не кращі: людина йде далі.
                val enough = best?.let { it.accuracy <= RuleLogic.GOOD_METERS && (!parking || score <= RuleLogic.ROUGH_METERS) }
                if (enough == true) finish()
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000)
            .setMinUpdateIntervalMillis(500)
            .setWaitForAccurateLocation(false)
            .build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { finish() }
        handler.postDelayed({ if (score <= RuleLogic.ROUGH_METERS) finish() }, limitMs)
        handler.postDelayed({ finish() }, longMs)
        return { if (running) stop() }
    }

    /** Де людина зараз, доки не викличуть повернену дію. Лише для відкритого екрана: GPS працює весь час. */
    @SuppressLint("MissingPermission")
    fun follow(context: Context, onFix: (Location) -> Unit): () -> Unit {
        if (!allowed(context)) return {}
        val client = LocationServices.getFusedLocationProviderClient(context)
        val started = SystemClock.elapsedRealtimeNanos()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val fix = result.lastLocation ?: return
                // Збережений раніше вимір може бути з іншого місця.
                if ((fix.elapsedRealtimeNanos - started) / 1e9f > -30) onFix(fix)
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000).build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { Log.w("WhenThen", "Location is not followed", it) }
        return { client.removeLocationUpdates(callback) }
    }

    /** Поточне місце або останнє відоме, якщо воно не старше 10 хвилин (наприклад, підземний паркінг). */
    @SuppressLint("MissingPermission")
    fun now(context: Context, onResult: (Location?) -> Unit) {
        if (!allowed(context)) return onResult(null)
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(15_000)
            .setDurationMillis(7_000)
            .build()
        client.getCurrentLocation(request, null).addOnCompleteListener { task ->
            val exact = if (task.isSuccessful) task.result else null
            if (exact != null) {
                onResult(exact)
            } else {
                client.lastLocation.addOnCompleteListener { last ->
                    val known = if (last.isSuccessful) last.result else null
                    onResult(known?.takeIf { System.currentTimeMillis() - it.time < FRESH_MS })
                }
            }
        }
    }
}
