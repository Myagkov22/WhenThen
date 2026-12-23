package com.myagkov.whenthen.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.WifiMonitor

@Composable
fun NetworkScreen(nav: Nav) {
    val context = LocalContext.current
    val now = remember(nav.resumed) { WifiMonitor.currentSsid(context) }
    val seen = Store.seen.filter { it != now }
    val nearby = remember(nav.resumed) { WifiMonitor.nearby(context) }.filter { it != now && it !in seen }.take(15)
    var typed by remember { mutableStateOf("") }

    var picked by remember { mutableStateOf(nav.draft.networks) }

    fun toggle(ssid: String) {
        picked = if (ssid in picked) picked - ssid else picked + ssid
    }

    // Вписані вручну та мережі, яких зараз не видно.
    val other = picked.filter { it != now && it !in seen && it !in nearby }

    Page(
        title = "Мережі Wi-Fi",
        onBack = { nav.back() },
        bottom = {
            Button(
                onClick = {
                    nav.draft = nav.draft.copy(
                        networks = picked, address = picked.first(), deviceName = picked.joinToString(", "),
                    )
                    nav.screen = Screen.EDIT
                },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            ) { Text(if (picked.size > 1) "Готово: ${picked.size}" else "Готово") }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { LocationAccess(nav) }
            item { Hint("Можна вибрати кілька: перехід між ними не вважатиметься виходом.") }
            networks("Вибрано", other, picked, ::toggle)
            if (now != null) networks("Підключено зараз", listOf(now), picked, ::toggle)
            networks("Застосунок уже бачив", seen, picked, ::toggle)
            networks("Поруч", nearby, picked, ::toggle)
            item {
                SectionTitle("Або введіть назву вручну")
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Назва мережі") },
                    supportingText = { Text("Точно як у телефоні, з великими й малими літерами") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    if (typed.trim() !in picked) toggle(typed.trim())
                    typed = ""
                }, enabled = typed.isNotBlank()) { Text("Додати") }
            }
        }
    }
}

private fun LazyListScope.networks(title: String, list: List<String>, selected: List<String>, onPick: (String) -> Unit) {
    if (list.isEmpty()) return
    item { SectionTitle(title) }
    items(list, key = { "$title/$it" }) { ssid ->
        Panel(Modifier.clickable { onPick(ssid) }) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(R.drawable.ic_wifi, active = ssid in selected)
                Text(ssid, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Checkbox(checked = ssid in selected, onCheckedChange = null)
            }
        }
    }
}

/** Крок за кроком доводить до геолокації у фоні: вона потрібна для Wi-Fi, місць і паркування. */
@Composable
fun LocationAccess(nav: Nav) {
    val context = LocalContext.current
    val step = remember(nav.resumed) { Permissions.wifiStep(context) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        nav.resumed++
        val precise = result[Manifest.permission.ACCESS_FINE_LOCATION]
        val background = result[Manifest.permission.ACCESS_BACKGROUND_LOCATION]
        val denied = when {
            precise == false -> Manifest.permission.ACCESS_FINE_LOCATION
            background == false -> Manifest.permission.ACCESS_BACKGROUND_LOCATION
            else -> null
        }
        if (denied != null && Permissions.blocked(context, denied)) Permissions.openAppSettings(context)
    }
    val (title, hint) = when (step) {
        WifiStep.READY -> return
        WifiStep.LOCATION -> "Потрібна точна геолокація" to
            "Без неї Android ховає назву мережі Wi-Fi і не дає стежити за місцями. Координати лишаються на телефоні."
        WifiStep.BACKGROUND -> "Дозвольте геолокацію завжди" to
            "Виберіть «Дозволити завжди», інакше Wi-Fi, місця й паркування не працюватимуть, коли застосунок закрито."
        WifiStep.TURN_ON -> "Геолокацію вимкнено" to
            "Поки вона вимкнена в телефоні, правила Wi-Fi і місць мовчать."
    }
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Hint(hint)
            Button(
                onClick = {
                    when (step) {
                        WifiStep.LOCATION -> launcher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                        WifiStep.BACKGROUND ->
                            launcher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        else -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                }
            ) { Text(if (step == WifiStep.TURN_ON) "Увімкнути" else "Дозволити") }
        }
    }
}
