package com.myagkov.whenthen.event

import android.content.Context
import com.myagkov.whenthen.data.Decision
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import java.time.LocalDateTime

/** Вирішує, які правила спрацьовують на подію Bluetooth або Wi-Fi. */
object Engine {
    fun onEvent(context: Context, source: Source, key: String, connected: Boolean) {
        val now = System.currentTimeMillis()
        val event = if (connected) Trigger.CONNECT else Trigger.DISCONNECT

        Store.rules.filter { it.enabled && it.source == source && it.address == key }.forEach { rule ->
            // Вийшли з машини – нагадування «сів у машину» вже не потрібне.
            // Паузу скидаємо: якщо зв'язок лише блимнув, нагадування з'явиться знову.
            if (!connected && rule.trigger == Trigger.CONNECT && Store.isActive(rule.id)) {
                Notifier.cancel(context, rule.id)
                Store.setActive(rule.id, false)
                Store.setLastFired(rule.id, 0)
                Store.addLog(rule, if (source == Source.WIFI) "сповіщення прибрано: мережі вже немає" else "сповіщення прибрано: пристрій від’єднався")
            }
            if (rule.trigger != event) return@forEach

            when (RuleLogic.decide(rule, Store.lastFired(rule.id), now, LocalDateTime.now())) {
                Decision.DUPLICATE -> Unit
                Decision.COOLDOWN -> Store.addLog(rule, "пропущено: минуло менше ніж 10 хвилин")
                Decision.OUT_OF_WINDOW -> Store.addLog(rule, "пропущено: поза проміжком часу")
                Decision.FIRE -> {
                    Store.setLastFired(rule.id, now)
                    if (Notifier.show(context, rule)) {
                        Store.setActive(rule.id, true)
                        Store.addLog(rule, "сповіщення показано")
                    } else {
                        Store.addLog(rule, "не показано: сповіщення заборонені")
                    }
                }
            }
        }
    }
}
