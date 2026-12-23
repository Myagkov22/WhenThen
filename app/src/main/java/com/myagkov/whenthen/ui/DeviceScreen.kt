package com.myagkov.whenthen.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.BtDevice

@Composable
fun DeviceScreen(
    nav: Nav,
    chosen: List<BtDevice>,
    hint: String,
    allowNone: Boolean,
    onDone: (List<BtDevice>) -> Unit,
) {
    var picked by remember { mutableStateOf(chosen) }
    val context = LocalContext.current
    val allowed = remember(nav.resumed) { Permissions.bluetooth(context) }
    val on = remember(nav.resumed) { Devices.bluetoothOn(context) }
    val paired = remember(nav.resumed) { Devices.paired(context) }
    // Вибрані раніше, яких телефон зараз не показує (наприклад, вимкнено Bluetooth).
    val devices = paired + picked.filter { p -> paired.none { it.address == p.address } }
        .map { Device(it.address, it.name, "Немає серед пристроїв телефона", R.drawable.ic_bluetooth, false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        nav.resumed++
        if (result.any { !it.value && Permissions.blocked(context, it.key) }) {
            Permissions.openAppSettings(context)
        }
    }

    Page(
        title = "Пристрої Bluetooth",
        onBack = { nav.back() },
        bottom = {
            Button(
                onClick = { onDone(picked) },
                enabled = allowNone || picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            ) { Text(if (picked.size > 1) "Готово: ${picked.size}" else "Готово") }
        },
    ) { padding ->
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
                    if (on) hint
                    else "Bluetooth вимкнено. Увімкніть його, щоб побачити список."
                )
            }
            items(devices, key = { it.address }) { device ->
                val selected = picked.any { it.address == device.address }
                Panel(
                    Modifier.toggleable(selected, role = Role.Checkbox) { add ->
                        picked = if (add) picked + BtDevice(device.address, device.name)
                        else picked.filter { it.address != device.address }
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
                        Checkbox(checked = selected, onCheckedChange = null)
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
