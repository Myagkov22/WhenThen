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

    /** Без служби Android дає приймачеві лише кілька секунд. */
    private const val SHORT_MS = 7_000L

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
        Locations.precise(context, if (short) SHORT_MS else LIMIT_MS, walking = true) { place ->
            if (place != null) {
                val old = Store.cars.firstOrNull { it.address == address }?.parked
                val new = ParkedCar(place.latitude, place.longitude, place.accuracy.toInt(), time)
                val keep = old != null && RuleLogic.keepParked(old, new, distance(old, new))
                if (!keep) Store.updateParked(address, new)
                Store.addSystemLog(
                    name,
                    if (keep) tr(R.string.log_car_same)
                    else tr(R.string.log_car_saved, errorText(new.accuracy)),
                )
            } else {
                Store.addSystemLog(name, tr(R.string.log_car_unknown))
            }
            onDone()
        }
    }

    private fun distance(a: ParkedCar, b: ParkedCar): Float {
        val result = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, result)
        return result[0]
    }
}

/** Живе до 20 секунд, поки уточнюється місце машини. У фоні без служби GPS майже не працює. */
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
