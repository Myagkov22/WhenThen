package com.myagkov.whenthen.event

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.os.HandlerCompat
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.tr

/**
 * Стежить за мережами Wi-Fi. На відміну від Bluetooth, Android не будить застосунок
 * на підключення до Wi-Fi, тому потрібна служба з тихим значком у шторці.
 *
 * [Store.present] – мережі, у яких ми «зараз є». Мережа зникає звідти лише після
 * [LOST_DELAY_MS] без зв'язку, тож перезапуск роутера не схожий на вихід із дому.
 */
object WifiMonitor {
    private const val LOST_DELAY_MS = 2 * 60_000L
    const val EXTRA_BASELINE = "baseline"
    const val EXTRA_SSID = "ssid"

    /** Мережі, підключені просто зараз. */
    val current = mutableMapOf<Network, String>()

    /** Запущена служба, якщо вона є. */
    var service: WifiService? = null

    /** Вмикає службу, якщо є ввімкнені правила Wi-Fi, інакше вимикає. */
    fun sync(context: Context, baseline: Boolean) {
        val intent = Intent(context, WifiService::class.java).putExtra(EXTRA_BASELINE, baseline)
        val running = service
        if (Store.watched(Source.WIFI).isNotEmpty() && running != null) {
            // Не запускаємо повторно: інакше змахнуте сповіщення служби поверталося б.
            running.refresh(baseline)
        } else if (Store.watched(Source.WIFI).isNotEmpty()) {
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.w("WhenThen", "Wi-Fi service was not started", it) }
        } else {
            service = null
            context.stopService(intent)
            Store.updatePresent(emptySet())
        }
    }

    /**
     * Android не показує минулі підключення, тож записуємо їх самі. Система будить застосунок
     * в мить підключення: без служби, значка й перевірок за розкладом. Але лише один раз,
     * тож просимо знову, щойно прокинулися з іншої причини (машина, місце, відкритий екран).
     */
    fun remember(context: Context) {
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, WifiSeenReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(request, intent) }
            .onFailure { Log.w("WhenThen", "Wi-Fi history is not recorded", it) }
    }

    /** [silent] – мережа вже була, коли почали стежити: запам'ятовуємо без сповіщення. */
    fun connected(context: Context, ssid: String, silent: Boolean) {
        alarms(context).cancel(lostIntent(context, ssid))
        Store.markSeen(ssid)
        if (ssid in Store.present) return
        Store.updatePresent(Store.present + ssid)
        if (silent) return
        Store.addSystemLog(ssid, tr(R.string.log_wifi_on))
        Engine.onWifi(context, ssid, connected = true)
    }

    /** Будильник, а не таймер: у сплячому телефоні таймер зупиняється. */
    fun scheduleLost(context: Context, ssid: String) {
        val at = System.currentTimeMillis() + LOST_DELAY_MS
        val intent = lostIntent(context, ssid)
        val alarms = alarms(context)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    fun lostConfirmed(context: Context, ssid: String) {
        if (ssid !in Store.present || ssid in current.values) return
        // Службу могли перезапустити, тому перепитуємо систему. Якщо Wi-Fi є, але
        // назва прихована, вважаємо, що нікуди не пішли: краще промовчати, ніж збрехати.
        if (wifiConnected(context)) {
            val now = currentSsid(context)
            if (now == null || now == ssid) return
        }
        Store.updatePresent(Store.present - ssid)
        Store.addSystemLog(ssid, tr(R.string.log_wifi_off))
        Engine.onWifi(context, ssid, connected = false)
    }

    /** null – немає Wi-Fi, немає дозволу або вимкнено геолокацію. */
    @Suppress("DEPRECATION")
    fun currentSsid(context: Context): String? =
        runCatching { clean(wifi(context).connectionInfo?.ssid) }.getOrNull()

    @Suppress("DEPRECATION")
    private fun wifiConnected(context: Context): Boolean = runCatching {
        wifi(context).connectionInfo?.supplicantState == SupplicantState.COMPLETED
    }.getOrDefault(false)

    /** Мережі поруч із останнього сканування системи. */
    @Suppress("DEPRECATION")
    fun nearby(context: Context): List<String> = runCatching {
        wifi(context).scanResults.sortedByDescending { it.level }
            .map { it.SSID.orEmpty() }.filter { it.isNotBlank() }.distinct()
    }.getOrDefault(emptyList())

    fun clean(raw: String?): String? =
        raw?.takeIf { it != "<unknown ssid>" }?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }

    private fun wifi(context: Context) =
        context.applicationContext.getSystemService(WifiManager::class.java)

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun lostIntent(context: Context, ssid: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, ssid.hashCode(),
            Intent(context, WifiLostReceiver::class.java).putExtra(EXTRA_SSID, ssid),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

private val DELAYS = longArrayOf(1_000, 3_000, 10_000)
private const val RETRY_MS = 5 * 60_000L

class WifiService : Service() {
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var started = false
    private var askedAt = 0L
    private val existing = mutableSetOf<Network>()
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val ok = runCatching {
            ServiceCompat.startForeground(this, Notifier.MONITOR_ID, Notifier.monitor(this), type)
        }.isSuccess
        if (!ok || !Store.watched(Source.WIFI).isNotEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            WifiMonitor.current.clear()
            // Поки служба не працювала, з мережі могли піти. Якщо мережа на місці,
            // підключення скасує цю перевірку.
            Store.present.forEach { WifiMonitor.scheduleLost(this, it) }
        }
        WifiMonitor.service = this
        refresh(intent?.getBooleanExtra(WifiMonitor.EXTRA_BASELINE, false) == true)
        return START_STICKY
    }

    /** Якщо назв ще не знаємо (наприклад, щойно дали дозвіл), підписуємося заново. */
    fun refresh(baseline: Boolean) {
        if (WifiMonitor.current.isNotEmpty()) return
        subscribe(baseline)
    }

    override fun onDestroy() {
        if (WifiMonitor.service === this) WifiMonitor.service = null
        unsubscribe()
        WifiMonitor.current.clear()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun subscribe(baseline: Boolean) {
        unsubscribe()
        val manager = getSystemService(ConnectivityManager::class.java)
        if (baseline) {
            // Мережі, які вже підключено, – не «прихід», навіть якщо їхні назви дізнаємося пізніше.
            existing += manager.allNetworks.filter {
                manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }
        // Без FLAG_INCLUDE_LOCATION_INFO: з ним система видає назву мережі при кожній зміні
        // сигналу й щоразу записує це як доступ до геоданих. Назву питаємо самі, один раз.
        val next = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = askName(network, attempt = 0)

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // Назву не дізналися (наприклад, геолокацію було вимкнено): пробуємо зрідка.
                val unknown = network !in WifiMonitor.current
                if (unknown && SystemClock.elapsedRealtime() - askedAt > RETRY_MS) {
                    askName(network, attempt = DELAYS.size)
                }
            }

            override fun onLost(network: Network) = lost(network)
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        manager.registerNetworkCallback(request, next, handler)
        callback = next
    }

    /** Одразу після підключення назва буває ще не готова, тому кілька спроб. */
    private fun askName(network: Network, attempt: Int) {
        if (network in WifiMonitor.current) return
        askedAt = SystemClock.elapsedRealtime()
        val ssid = WifiMonitor.currentSsid(this)
        if (ssid != null) {
            seen(network, ssid)
        } else if (attempt < DELAYS.size) {
            HandlerCompat.postDelayed(handler, { askName(network, attempt + 1) }, network, DELAYS[attempt])
        }
    }

    private fun unsubscribe() {
        callback?.let { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        callback = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun seen(network: Network, ssid: String) {
        WifiMonitor.current[network] = ssid
        WifiMonitor.connected(this, ssid, silent = network in existing)
    }

    private fun lost(network: Network) {
        handler.removeCallbacksAndMessages(network)
        existing -= network
        WifiMonitor.current.remove(network)?.let(::gone)
    }

    private fun gone(ssid: String) {
        if (ssid !in WifiMonitor.current.values) WifiMonitor.scheduleLost(this, ssid)
    }
}

class WifiLostReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WifiMonitor.lostConfirmed(context, intent.getStringExtra(WifiMonitor.EXTRA_SSID) ?: return)
    }
}

/** Мережу щойно підключено: дописуємо її до останніх. Правил це не стосується. */
class WifiSeenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val handler = Handler(Looper.getMainLooper())
        fun ask(attempt: Int) {
            val ssid = WifiMonitor.currentSsid(context)
            when {
                ssid != null -> Store.markSeen(ssid)
                // Одразу після підключення назва буває ще не готова.
                attempt < 2 -> {
                    handler.postDelayed({ ask(attempt + 1) }, DELAYS[attempt])
                    return
                }
            }
            pending.finish()
        }
        ask(0)
    }
}

/** Повертає службу й зони після перезавантаження телефона та оновлення застосунку. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                WifiMonitor.sync(context, baseline = false)
                WifiMonitor.remember(context)
                Geofences.sync(context, force = true)
                Triggers.schedule(context)
                Notifier.restore(context)
            }
            // Назви каналів сповіщень у налаштуваннях телефона – новою мовою.
            Intent.ACTION_LOCALE_CHANGED -> Notifier.createChannels(context)
            // Годинник або часовий пояс змінився, чи настав час одного з правил.
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Triggers.ACTION_TICK ->
                Triggers.sync(context)
        }
    }
}
