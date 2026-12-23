package com.myagkov.whenthen.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.Screen

@Composable
fun DeviceScreen(nav: Nav) {
    val context = LocalContext.current
    val allowed = remember(nav.resumed) { Permissions.bluetooth(context) }
    val on = remember(nav.resumed) { Devices.bluetoothOn(context) }
    val devices = remember(nav.resumed) { Devices.paired(context) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        nav.resumed++
        if (result.any { !it.value && Permissions.blocked(context, it.key) }) {
            Permissions.openAppSettings(context)
        }
    }

    Page(title = "Пристрій Bluetooth", onBack = { nav.back() }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!allowed) {
                item {
                    Hint("Щоб показати ваші пристрої, потрібен дозвіл «Пристрої поблизу».")
                    Button(onClick = { launcher.launch(Permissions.missing(context).toTypedArray()) }) {
                        Text("Дозволити")
                    }
                }
                return@LazyColumn
            }
            item {
                Hint(
                    if (on) "Пристрої, з якими телефон уже створив пару."
                    else "Bluetooth вимкнено. Увімкніть його, щоб побачити список."
                )
            }
            items(devices, key = { it.address }) { device ->
                Panel(
                    Modifier.clickable {
                        nav.draft = nav.draft.copy(address = device.address, deviceName = device.name)
                        nav.screen = Screen.EDIT
                    }
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundIcon(device.icon, active = device.connected)
                        Column(Modifier.weight(1f)) {
                            Text(device.name, style = MaterialTheme.typography.bodyLarge)
                            Hint(device.kind + if (device.connected) " · підключено зараз" else "")
                        }
                        RadioButton(selected = device.address == nav.draft.address, onClick = null)
                    }
                }
            }
            item {
                Hint(
                    "Немає потрібного пристрою? Спершу створіть із ним пару в налаштуваннях телефона, " +
                        "потім поверніться сюди."
                )
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                ) { Text("Налаштування Bluetooth") }
            }
        }
    }
}
