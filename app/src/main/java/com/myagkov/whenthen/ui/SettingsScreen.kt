package com.myagkov.whenthen.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.QuietHours
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.event.Updates

@Composable
fun SettingsScreen(nav: Nav) {
    val context = LocalContext.current
    val bluetooth = remember(nav.resumed) { Permissions.bluetooth(context) }
    val notifications = remember(nav.resumed) { Notifier.allowed(context) }
    val neverPaused = remember(nav.resumed) { neverPaused(context) }
    val wifiReady = remember(nav.resumed) { Permissions.wifiStep(context) == WifiStep.READY }
    val hidden = remember(nav.resumed) { Notifier.monitorHidden(context) }
    val battery = remember(nav.resumed) { Permissions.batteryUnrestricted(context) }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }

    fun update(hours: QuietHours) {
        Store.updateQuiet(hours)
        Triggers.sync(context)
    }

    Page(title = "Налаштування", onBack = { nav.back() }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("Тихі години")
            Panel {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val quiet = Store.quiet
                    SwitchRow(
                        "Без звуку й вібрації",
                        "У ці години пуші приходитимуть тихо, для всіх правил",
                        quiet.enabled,
                    ) { update(quiet.copy(enabled = it)) }
                    if (quiet.enabled) {
                        Row(
                            Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TimeButton("З", quiet.fromMinute, Modifier.weight(1f)) {
                                update(Store.quiet.copy(fromMinute = it))
                            }
                            TimeButton("До", quiet.toMinute, Modifier.weight(1f)) {
                                update(Store.quiet.copy(toMinute = it))
                            }
                        }
                        SwitchRow(
                            "Не стежити за Wi-Fi й місцями",
                            "Береже батарею. Такі правила в тихі години не спрацюють, а Bluetooth – так, але без звуку",
                            quiet.pause,
                        ) { update(quiet.copy(pause = it)) }
                    }
                }
            }
            SectionTitle("Де припаркувався")
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chosen = Store.cars.isNotEmpty()
                    Text(
                        if (chosen) Store.cars.joinToString(", ") { it.name } else "Машину не вибрано",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Hint("Коли Bluetooth машини від’єднається, застосунок запам’ятає місце. Воно зберігається лише на телефоні.")
                    Row {
                        TextButton(onClick = { nav.screen = Screen.CAR }) {
                            Text(if (chosen) "Змінити" else "Вибрати машини")
                        }
                        if (chosen) {
                            TextButton(onClick = { Store.updateCars(emptyList()) }) { Text("Вимкнути") }
                        }
                    }
                }
            }
            SectionTitle("Дозволи")
            Panel {
                Status("Пристрої поблизу", "Список Bluetooth і події підключення", bluetooth) {
                    Permissions.openAppSettings(context)
                }
                Status("Сповіщення", "Щоб показувати пуш", notifications) {
                    Permissions.openNotificationSettings(context)
                }
                Status(
                    "Не призупиняти застосунок",
                    "Вимкніть призупинення роботи, якщо застосунок не використовується. " +
                        "Інакше Android згодом забере дозволи, бо ви рідко його відкриваєте",
                    neverPaused,
                ) { Permissions.openAppSettings(context) }
            }
            SectionTitle("Для Wi-Fi, місць і паркування")
            LocationAccess(nav)
            Panel {
                Status("Геолокація: завжди", "Потрібна для Wi-Fi, місць на карті й паркування", wifiReady) {
                    Permissions.openAppSettings(context)
                }
                Status(
                    "Сховати «Стежу за Wi-Fi»",
                    "Вимкніть там показ сповіщень. Правила Wi-Fi працюватимуть далі",
                    hidden,
                ) { context.startActivity(Notifier.monitorSettings(context)) }
                Status("Батарея: без обмежень", "Щоб Android не зупиняв стеження за Wi-Fi", battery) {
                    if (battery) Permissions.openAppSettings(context) else Permissions.requestBattery(context)
                }
            }
            SectionTitle("Робота")
            Panel(Modifier.clickable { nav.screen = Screen.LOG }) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Журнал спрацювань", style = MaterialTheme.typography.bodyLarge)
                    Hint("Останні 200 подій: що спрацювало, а що пропущено і чому")
                }
            }
            SectionTitle("Оновлення")
            UpdatePanel(version.orEmpty(), compact = false)
            Panel {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    var notify by remember { mutableStateOf(Store.updateNotify) }
                    SwitchRow("Повідомляти про нові версії", "Перевірка раз на добу, батареї не шкодить", notify) {
                        notify = it
                        Store.updateNotify = it
                        Updates.schedule(context)
                    }
                }
            }
        }
    }
}

private fun neverPaused(context: Context): Boolean =
    Build.VERSION.SDK_INT < 30 || context.packageManager.isAutoRevokeWhitelisted

@Composable
private fun Status(title: String, hint: String, ok: Boolean, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Hint(hint)
        }
        TextButton(onClick = onFix) { Text(if (ok) "Є" else "Відкрити") }
    }
}

@Composable
fun LogScreen(nav: Nav) {
    Page(
        title = "Журнал",
        onBack = { nav.back() },
        actions = {
            if (Store.log.isNotEmpty()) {
                TextButton(onClick = { Store.clearLog() }) { Text("Очистити") }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            if (Store.log.isEmpty()) item { Hint("Поки що порожньо. Тут з’являться спрацювання правил.") }
            items(Store.log) { LogLine(it) }
        }
    }
}
