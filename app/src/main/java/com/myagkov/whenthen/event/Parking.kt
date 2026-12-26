package com.myagkov.whenthen.event

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.ParkedCar
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.errorText
import com.myagkov.whenthen.tr

/** Запам'ятовує, де машина, коли від неї від'єднався Bluetooth. */
object Parking {
    const val EXTRA_ADDRESS = "address"
    private const val LIMIT_MS = 20_000L

    /** Холодному GPS, коли навігатор не працював, треба більше часу. */
    private const val LONG_MS = 60_000L

    /** Без служби Android дає приймачеві лише кілька секунд. */
    private const val SHORT_MS = 7_000L

    private val running = mutableMapOf<String, () -> Unit>()

    fun isCar(address: String): Boolean = Store.cars.any { it.address == address }

    /** Запускає службу. false – Android не дозволив, місце треба визначити на місці. */
    fun start(context: Context, address: String): Boolean =
        Locations.allowedInBackground(context) && runCatching {
            ContextCompat.startForegroundService(
                context, Intent(context, ParkingService::class.java).putExtra(EXTRA_ADDRESS, address)
            )
        }.onFailure { Log.w("WhenThen", "Parking service was not started", it) }.isSuccess

    fun capture(context: Context, address: String, short: Boolean = false, onDone: () -> Unit) {
        val name = Store.cars.firstOrNull { it.address == address }?.name.orEmpty()
        val time = System.currentTimeMillis()
        running.remove(address)?.invoke()
        var over = false
        val stop = Locations.precise(
            context, if (short) SHORT_MS else LIMIT_MS, parking = true, longMs = if (short) SHORT_MS else LONG_MS,
        ) { place ->
            over = true
            running.remove(address)
            if (place != null) {
                val old = Store.cars.firstOrNull { it.address == address }?.parked
                val new = ParkedCar(place.latitude, place.longitude, place.accuracy.toInt(), time)
                val keep = old != null && RuleLogic.keepParked(old, new, distance(old, new))
                // Час оновлюємо і для старої точки: вона знову чинна.
                Store.updateParked(address, if (keep) old!!.copy(time = time) else new)
                Store.addSystemLog(
                    name,
                    if (keep) tr(R.string.log_car_same)
                    else tr(R.string.log_car_saved, errorText(new.accuracy)),
                )
            } else {
                Store.addSystemLog(
                    name,
                    tr(
                        when {
                            !Locations.enabled(context) -> R.string.log_car_off
                            !Locations.allowedInBackground(context) -> R.string.log_car_denied
                            else -> R.string.log_car_unknown
                        }
                    ),
                )
            }
            onDone()
        }
        // Без дозволу відповідь приходить одразу, переривати вже нічого.
        if (!over) running[address] = {
            stop()
            onDone()
        }
    }

    /** Сіли в машину або зв'язок лише блимнув: місце, яке ще шукаємо, вже не місце стоянки. */
    fun connected(address: String) {
        running.remove(address)?.invoke()
        Store.markTrip(address)
        Store.addSystemLog(Store.cars.firstOrNull { it.address == address }?.name.orEmpty(), tr(R.string.log_car_on))
    }

    private fun distance(a: ParkedCar, b: ParkedCar): Float {
        val result = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, result)
        return result[0]
    }
}

/** Живе до хвилини, поки уточнюється місце машини. У фоні без служби GPS майже не працює. */
class ParkingService : Service() {
    private var active = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        runCatching {
            ServiceCompat.startForeground(this, Notifier.PARKING_ID, Notifier.parking(this), type)
        }.onFailure { Log.w("WhenThen", "Parking service is not in foreground", it) }
        active++
        Parking.capture(this, intent?.getStringExtra(Parking.EXTRA_ADDRESS).orEmpty()) {
            if (--active == 0) stopSelf()
        }
        return START_NOT_STICKY
    }
}
