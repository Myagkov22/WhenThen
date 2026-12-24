package com.myagkov.whenthen.event

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.myagkov.whenthen.MainActivity
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.timeText
import com.myagkov.whenthen.tr
import java.time.LocalTime

object Notifier {
    const val EXTRA_RULE = "rule"
    private const val LOUD = "reminders"
    private const val QUIET = "reminders_quiet"
    private const val MONITOR = "monitor"
    const val MONITOR_ID = 2_000_000
    const val PARKING_ID = 2_000_001
    private const val UPDATE_ID = 3_000_000
    private const val TEST_ID = 1_000_000
    private const val SNOOZE_MS = 5 * 60_000L

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(LOUD, tr(R.string.channel_loud), NotificationManager.IMPORTANCE_HIGH)
                .apply { enableVibration(true) }
        )
        manager.createNotificationChannel(
            NotificationChannel(QUIET, tr(R.string.channel_quiet), NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(MONITOR, tr(R.string.channel_monitor), NotificationManager.IMPORTANCE_MIN)
        )
    }

    /**
     * Сторінка Android, де вимикають лише сповіщення «Стежу за Wi-Fi». Зробити це з коду
     * не можна, а служба без видимого сповіщення працює далі.
     */
    fun monitorSettings(context: Context): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, MONITOR)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun monitorHidden(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(MONITOR)?.importance == NotificationManager.IMPORTANCE_NONE

    /** Тихий значок служби, що стежить за Wi-Fi. */
    fun monitor(context: Context): Notification =
        NotificationCompat.Builder(context, MONITOR)
            .setSmallIcon(R.drawable.ic_wifi)
            .setContentTitle(tr(R.string.monitor_title))
            .setContentText(tr(R.string.monitor_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, MONITOR_ID, monitorSettings(context), PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    /** Видно лише кілька секунд, поки визначаємо місце машини. */
    fun parking(context: Context): Notification =
        NotificationCompat.Builder(context, MONITOR)
            .setSmallIcon(R.drawable.ic_car)
            .setContentTitle(tr(R.string.parking_title))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setShowWhen(false)
            .build()

    fun allowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Чи діють зараз тихі години з налаштувань. */
    fun quietNow(): Boolean {
        val now = LocalTime.now()
        return RuleLogic.isQuiet(Store.quiet, now.hour * 60 + now.minute)
    }

    /** [quiet] – повернення після змахування: без звуку й вібрації. */
    @SuppressLint("MissingPermission")
    fun show(context: Context, rule: Rule, quiet: Boolean = false, test: Boolean = false): Boolean {
        if (!allowed(context)) return false
        val id = if (test) TEST_ID else rule.id
        val fired = if (test) 0L else Store.firedAt(rule.id)
        val at = if (fired > 0) fired else System.currentTimeMillis()
        val time = timeText(at)
        // Якщо пристроїв кілька, підставляємо той, що спрацював; для проби – перший.
        val source = Store.firedName(rule.id).takeIf { !test && it.isNotEmpty() }
            ?: Store.sourceName(rule).substringBefore(", ")
        val title = RuleLogic.fill(rule.title.ifBlank { rule.name }, source, time)
        val text = RuleLogic.fill(rule.text, source, time)

        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_RULE, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, if (rule.sound && !quiet && !quietNow()) LOUD else QUIET)
            .setSmallIcon(R.drawable.ic_bell)
            .setColor(0xFF00658E.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(!rule.repeatUntilDone || test)
            .apply {
                Engine.launchIntent(context, rule)?.let {
                    val launch = PendingIntent.getActivity(
                        context, id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    addAction(0, tr(R.string.open_app, rule.appLabel), launch)
                }
            }
            .addAction(0, tr(R.string.done), action(context, ActionReceiver.DONE, id))
        if (!test) {
            builder
                .addAction(0, tr(R.string.snooze), action(context, ActionReceiver.SNOOZE, id))
                .setDeleteIntent(action(context, ActionReceiver.SWIPED, id))
        }
        NotificationManagerCompat.from(context).notify(id, builder.build())
        return true
    }

    @SuppressLint("MissingPermission")
    fun update(context: Context, release: Release): Boolean {
        if (!allowed(context)) return false
        val open = PendingIntent.getActivity(
            context, UPDATE_ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, QUIET)
            .setSmallIcon(R.drawable.ic_bell)
            .setColor(0xFF00658E.toInt())
            .setContentTitle(tr(R.string.update_available, release.title))
            .setContentText(tr(R.string.update_tap))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(UPDATE_ID, notification)
        return true
    }

    fun snooze(context: Context, id: Int) {
        NotificationManagerCompat.from(context).cancel(id)
        val at = System.currentTimeMillis() + SNOOZE_MS
        Store.setSnoozed(id, at)
        remindAt(context, id, at)
    }

    /** Після перезавантаження чи оновлення повертаємо те, що система забула. */
    fun restore(context: Context) {
        // Android 16 додає власні групові сповіщення з тими самими номерами, але з позначкою.
        val visible = context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.tag == null }.map { it.id }
        val now = System.currentTimeMillis()
        Store.rules.forEach { rule ->
            val until = Store.snoozedUntil(rule.id)
            when (RuleLogic.restore(rule, Store.isActive(rule.id), until, Store.firedAt(rule.id), rule.id in visible, now)) {
                RuleLogic.Restore.NOTHING -> if (until > 0) Store.setSnoozed(rule.id, 0)
                RuleLogic.Restore.WAIT -> remindAt(context, rule.id, until)
                RuleLogic.Restore.REMIND_NOW -> remind(context, rule)
                RuleLogic.Restore.SHOW_AGAIN -> show(context, rule, quiet = true)
            }
        }
    }

    /** Будильник міг загубитися й інакше, наприклад після примусової зупинки застосунку. */
    fun remindOverdue(context: Context) {
        val late = System.currentTimeMillis() - 60_000L
        Store.rules.filter { Store.isActive(it.id) && Store.snoozedUntil(it.id) in 1..late }
            .forEach { remind(context, it) }
    }

    /** Відкладене нагадування настало. */
    fun remind(context: Context, rule: Rule) {
        Store.setSnoozed(rule.id, 0)
        if (show(context, rule)) Store.addLog(rule, tr(R.string.log_again))
    }

    private fun remindAt(context: Context, id: Int, at: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = action(context, ActionReceiver.REMIND, id)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    /** Прибирає і саме сповіщення, і відкладене нагадування. */
    fun cancel(context: Context, id: Int) {
        NotificationManagerCompat.from(context).cancel(id)
        Store.setSnoozed(id, 0)
        context.getSystemService(AlarmManager::class.java)
            .cancel(action(context, ActionReceiver.REMIND, id))
    }

    private fun action(context: Context, name: String, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, id,
            Intent(context, ActionReceiver::class.java).setAction(name).putExtra(EXTRA_RULE, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
