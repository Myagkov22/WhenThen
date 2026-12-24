package com.myagkov.whenthen.event

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.myagkov.whenthen.data.Decision
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import java.time.LocalDateTime
import java.time.ZoneId

/** Вирішує, які правила спрацьовують на подію Bluetooth, Wi-Fi або місця. */
object Engine {
    fun onBluetooth(context: Context, address: String, connected: Boolean) =
        handle(
            context, connected, "пристрій від’єднався", address,
            { rule -> rule.devices.firstOrNull { it.address == address }?.name.orEmpty() },
        ) { rule -> rule.source == Source.BLUETOOTH && rule.devices.any { it.address == address } }

    /** [Store.present] на цей момент уже оновлено. */
    fun onWifi(context: Context, ssid: String, connected: Boolean) =
        handle(context, connected, "мережі вже немає", "", { ssid }) {
            it.source == Source.WIFI && RuleLogic.groupChanged(it.networks, ssid, Store.present)
        }

    fun onPlace(context: Context, placeId: Int, entered: Boolean) =
        handle(
            context, entered, "ви вийшли із зони", "place$placeId",
            { Store.place(placeId)?.name.orEmpty() },
        ) { it.source == Source.PLACE && placeId in it.places }

    /** [key] розрізняє пристрої або місця одного правила; для мереж порожній. */
    private fun handle(
        context: Context,
        arrived: Boolean,
        gone: String,
        key: String,
        name: (Rule) -> String,
        match: (Rule) -> Boolean,
    ) {
        val now = System.currentTimeMillis()
        val event = if (arrived) Trigger.CONNECT else Trigger.DISCONNECT
        var usedOnce = false

        Store.rules.filter(match).forEach { rule ->
            // Вийшли з машини – нагадування «сів у машину» вже не потрібне.
            // Паузу скидаємо: якщо зв'язок лише блимнув, нагадування з'явиться знову.
            // Разове не чіпаємо: воно вже вимкнулося і вдруге не прийде.
            if (!arrived && rule.trigger == Trigger.CONNECT && !rule.once &&
                Store.isActive(rule.id) && Store.firedKey(rule.id) == key
            ) {
                Notifier.cancel(context, rule.id)
                Store.setActive(rule.id, false)
                Store.setLastFired(rule.id, key, 0)
                Store.addLog(rule, "сповіщення прибрано: $gone")
            }
            if (!rule.enabled || rule.trigger != event) return@forEach

            when (RuleLogic.decide(rule, Store.lastFired(rule.id, key), now, LocalDateTime.now())) {
                Decision.DUPLICATE -> Unit
                Decision.COOLDOWN -> Store.addLog(rule, "пропущено: минуло менше ніж 10 хвилин")
                Decision.OUT_OF_WINDOW -> Store.addLog(rule, "пропущено: поза проміжком часу")
                Decision.FIRE -> {
                    Store.setLastFired(rule.id, key, now)
                    Store.setFiredBy(rule.id, key, name(rule), now)
                    fire(context, rule)
                    if (rule.once) {
                        Store.save(rule.copy(enabled = false))
                        usedOnce = true
                    }
                }
            }
        }
        // Можливо, стежити за Wi-Fi чи місцем більше не треба.
        if (usedOnce) Triggers.sync(context)
    }

    private fun fire(context: Context, rule: Rule) {
        val opened = rule.autoOpen && open(context, rule)
        if (opened) Store.addLog(rule, "відкрито ${rule.appLabel}")
        // Правило лише для запуску обходиться без пуша, якщо запуск удався.
        if (opened && !rule.hasPush) return
        if (Notifier.show(context, rule)) {
            Store.setActive(rule.id, true)
            Store.addLog(rule, "сповіщення показано")
        } else {
            Store.addLog(rule, "не показано: сповіщення заборонені")
        }
    }

    /** З фону Android дозволяє відкривати вікна лише з дозволом «поверх інших». */
    private fun open(context: Context, rule: Rule): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            Store.addLog(rule, "${rule.appLabel} не відкрито: немає дозволу «поверх інших застосунків»")
            return false
        }
        val intent = launchIntent(context, rule)
        val ok = intent != null && runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) Store.addLog(rule, "${rule.appLabel} не вдалося відкрити")
        return ok
    }

    fun launchIntent(context: Context, rule: Rule): Intent? =
        rule.appPackage.takeIf { it.isNotEmpty() }
            ?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Приводить стеження за Wi-Fi та місцями у відповідність до правил: лише ввімкнені,
 * лише в їхній час і не в тихі години.
 */
object Triggers {
    const val ACTION_TICK = "com.myagkov.whenthen.TICK"

    fun sync(context: Context) {
        WifiMonitor.sync(context, baseline = true)
        Geofences.sync(context)
        schedule(context)
    }

    /** Один будильник на момент, коли стеження треба ввімкнути або вимкнути. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, StartReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = RuleLogic.nextChange(Store.rules, Store.quiet, LocalDateTime.now())
        if (next == null) {
            alarms.cancel(intent)
            return
        }
        // Секунда запасу, щоб точно опинитися вже після межі.
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1_000
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }
}
