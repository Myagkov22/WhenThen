package com.myagkov.whenthen.event

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.myagkov.whenthen.data.ParkedCar
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store

/** Зони на карті. Стежить система, тому GPS постійно не працює. */
object Geofences {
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
                .addOnSuccessListener { Store.updateFences(Store.fences + fresh.keys) }
                .addOnFailureListener {
                    Store.addSystemLog("Місця", "Android не прийняв зону: ${it.message}")
                }
        }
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
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            // Найчастіше – вимкнули геолокацію. Зони треба буде додати знову.
            Store.updateFences(emptySet())
            Store.addSystemLog("Місця", "стеження зупинено: геолокація недоступна")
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

/** Запам'ятовує, де машина, коли від неї від'єднався Bluetooth. */
object Parking {
    fun isCar(address: String): Boolean = Store.cars.any { it.address == address }

    fun capture(context: Context, address: String, onDone: () -> Unit) {
        val name = Store.cars.firstOrNull { it.address == address }?.name.orEmpty()
        Locations.now(context) { place ->
            if (place != null) {
                Store.updateParked(
                    address,
                    ParkedCar(place.latitude, place.longitude, place.accuracy.toInt(), System.currentTimeMillis())
                )
                Store.addSystemLog(name, "місце машини збережено, точність ${place.accuracy.toInt()} м")
            } else {
                Store.addSystemLog(name, "місце машини не визначено: немає геолокації або дозволу")
            }
            onDone()
        }
    }
}
