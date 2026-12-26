package com.myagkov.whenthen.event

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.tr

/** Android сам будить застосунок на ці події, фонова служба не потрібна. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        WifiMonitor.remember(context)
        val device = IntentCompat.getParcelableExtra(
            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
        ) ?: return
        Engine.onBluetooth(context, device.address, connected)
        if (!Parking.isCar(device.address)) return
        // Від правил не залежить: місце зберігаємо, навіть якщо всі вимкнено.
        if (connected) {
            Parking.connected(device.address)
        } else if (!Parking.start(context, device.address)) {
            // Служба не запустилася: визначаємо швидко, просимо Android зачекати.
            val pending = goAsync()
            Parking.capture(context, device.address, short = true) { pending.finish() }
        }
    }
}

/** Кнопки та змахування сповіщення. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(Notifier.EXTRA_RULE, 0)
        val rule = Store.rule(id)
        if (rule == null) { // тестове сповіщення або вже видалене правило
            Notifier.cancel(context, id)
            return
        }
        when (intent.action) {
            DONE -> {
                Notifier.cancel(context, id)
                Store.setActive(id, false)
                Store.addLog(rule, tr(R.string.log_done))
            }
            SNOOZE -> {
                Notifier.snooze(context, id)
                Store.addLog(rule, tr(R.string.log_snoozed))
            }
            REMIND -> if (Store.isActive(id)) Notifier.remind(context, rule) else Store.setSnoozed(id, 0)
            SWIPED -> if (rule.repeatUntilDone && Store.isActive(id)) {
                Notifier.show(context, rule, quiet = true)
            } else {
                Store.setActive(id, false)
            }
        }
    }

    companion object {
        const val DONE = "com.myagkov.whenthen.DONE"
        const val SNOOZE = "com.myagkov.whenthen.SNOOZE"
        const val REMIND = "com.myagkov.whenthen.REMIND"
        const val SWIPED = "com.myagkov.whenthen.SWIPED"
    }
}
