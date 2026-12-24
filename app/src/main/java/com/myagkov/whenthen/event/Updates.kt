package com.myagkov.whenthen.event

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.tr
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.json.JSONObject

data class Release(
    val code: Long,
    val title: String,
    val notes: String,
    val url: String,
    val size: Long,
    /** SHA-256 файлу, якщо GitHub його повідомив. */
    val sha256: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Latest : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String, val installing: Boolean = false) : UpdateState
}

/**
 * Оновлення з релізів на GitHub. Чужий файл не встановиться: Android приймає оновлення
 * лише з тим самим ключем підпису.
 */
object Updates {
    private const val LATEST = "https://api.github.com/repos/Myagkov22/WhenThen/releases/latest"
    private const val PAUSE_MS = 6 * 60 * 60_000L
    /** Процес щойно перезапустився: чиє це встановлення, не пам'ятаємо, тож слухаємо будь-яке. */
    private const val ANY = -1
    private const val NONE = -2
    private const val WANTED_MS = 10 * 60_000L

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** Встановлення, за яким стежимо зараз; відповіді про попередні не цікавлять. */
    @Volatile
    private var session = ANY
    private var installing: Release? = null

    fun isCurrent(id: Int): Boolean = session == ANY || id == session

    /** Android питає, чи встановлювати. Якщо вікно просто закриють, кнопка має лишитися. */
    fun waitingForUser() {
        installing?.let { state = UpdateState.Available(it) }
    }

    fun current(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    /**
     * Тиха перевірка при відкритті застосунку, не частіше ніж раз на 6 годин.
     * Якщо нова версія вже чекає – щоразу, інакше її картка зникла б після перезапуску.
     */
    fun checkSometimes(context: Context) {
        val passed = System.currentTimeMillis() - Store.updateCheckedAt
        val waiting = Store.updateLatest > current(context)
        if (state is UpdateState.Idle && (waiting || passed < 0 || passed > PAUSE_MS)) check(context, silent = true)
    }

    /**
     * Повернулися з налаштувань, де дозволили встановлення: продовжуємо самі.
     * Android при цьому часто перезапускає застосунок, тож у пам'яті нічого не лишилося.
     */
    fun continueInstall(context: Context) {
        val asked = Store.updateWanted
        if (asked == 0L || !context.packageManager.canRequestPackageInstalls()) return
        Store.updateWanted = 0
        if (System.currentTimeMillis() - asked !in 0..WANTED_MS) return
        val ready = state
        if (ready is UpdateState.Available) install(context, ready.release)
        else check(context, silent = true) { release -> if (release != null) install(context, release) }
    }

    fun check(context: Context, silent: Boolean = false, onDone: (Release?) -> Unit = {}) {
        val busy = state
        if (busy is UpdateState.Checking || busy is UpdateState.Downloading || busy is UpdateState.Installing) {
            return onDone(null)
        }
        state = UpdateState.Checking
        val app = context.applicationContext
        worker.execute {
            val result = runCatching { latest() }
            main.post {
                val release = result.getOrNull()
                state = when {
                    release == null -> {
                        Log.w("WhenThen", "Update check failed", result.exceptionOrNull())
                        if (silent) UpdateState.Idle
                        else UpdateState.Failed(tr(R.string.update_check_failed))
                    }
                    release.code > current(app) -> UpdateState.Available(release)
                    else -> UpdateState.Latest
                }
                if (release != null) {
                    Store.updateCheckedAt = System.currentTimeMillis()
                    Store.updateLatest = release.code
                }
                onDone((state as? UpdateState.Available)?.release)
            }
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "WhenThen")
        }

    private fun latest(): Release {
        val connection = open(LATEST)
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .first { it.getString("name").endsWith(".apk") }
            return Release(
                // Номер збірки CI – це і є versionCode.
                code = json.getString("tag_name").removePrefix("build-").toLong(),
                title = apk.getString("name").removeSuffix(".apk").replace('-', ' '),
                notes = notes(json.optString("body")),
                url = apk.getString("browser_download_url"),
                size = apk.getLong("size"),
                sha256 = apk.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 }.orEmpty(),
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Опис релізу: українською, а після рядка «---» англійською для всіх інших мов. */
    private fun notes(body: String): String {
        val parts = body.replace("\r", "").split("\n---\n")
        return if (tr(R.string.lang) == "uk") parts.first().trim() else parts.getOrElse(1) { "" }.trim()
    }

    fun install(context: Context, release: Release) {
        if (state is UpdateState.Downloading || state is UpdateState.Installing) return
        state = UpdateState.Downloading(release, 0)
        installing = release
        session = NONE
        val app = context.applicationContext
        worker.execute {
            runCatching { download(app, release) }.onFailure {
                Log.w("WhenThen", "Update failed", it)
                main.post { state = UpdateState.Failed(tr(R.string.update_download_failed), installing = true) }
            }
        }
    }

    private fun download(context: Context, release: Release) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.size)
            // Перше оновлення Android попросить підтвердити, наступні може ставити без запитання.
            if (Build.VERSION.SDK_INT >= 31) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        // Недокінчені попередні спроби лише займають місце.
        installer.mySessions.forEach { old -> runCatching { installer.abandonSession(old.sessionId) } }
        val id = installer.createSession(params)
        session = id
        try {
            installer.openSession(id).use { session ->
                val connection = open(release.url)
                try {
                    session.openWrite("app", 0, release.size).use { out ->
                        val sha = copy(connection.inputStream, release) { out.write(it.first, 0, it.second) }
                        check(release.sha256.isEmpty() || sha == release.sha256) { "Checksum mismatch" }
                        session.fsync(out)
                    }
                } finally {
                    connection.disconnect()
                }
                main.post { state = UpdateState.Installing }
                val done = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
                )
                session.commit(done.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    private fun copy(input: InputStream, release: Release, write: (Pair<ByteArray, Int>) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var shown = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            write(buffer to count)
            digest.update(buffer, 0, count)
            total += count
            val percent = (total * 100 / release.size.coerceAtLeast(1)).toInt().coerceAtMost(100)
            if (percent != shown) {
                shown = percent
                main.post { state = UpdateState.Downloading(release, percent) }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun failed(message: String) {
        state = UpdateState.Failed(message, installing = true)
    }

    /** Раз на добу, без пробудження телефона: коли він і так не спить. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, UpdateReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Store.updateNotify) {
            alarms.setInexactRepeating(
                AlarmManager.RTC, RuleLogic.nextUpdateCheck(Store.updateCheckedAt, System.currentTimeMillis()),
                AlarmManager.INTERVAL_DAY, intent,
            )
        } else {
            alarms.cancel(intent)
        }
    }
}

/** Щоденна перевірка. Про кожну нову версію повідомляє один раз. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Updates.check(context, silent = true) { release ->
            if (release != null && release.code > Store.updateNotified && Notifier.update(context, release)) {
                Store.updateNotified = release.code
            }
            pending.finish()
        }
    }
}

/** Відповідь системи на встановлення. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("WhenThen", "Install: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        if (!Updates.isCurrent(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1))) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                Updates.waitingForUser()
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updates.failed(tr(R.string.update_cancelled))
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updates.failed(tr(R.string.update_rejected))
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updates.failed(tr(R.string.update_no_space))
            else -> Updates.failed(tr(R.string.update_failed))
        }
    }
}
