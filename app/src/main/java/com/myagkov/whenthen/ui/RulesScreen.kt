package com.myagkov.whenthen.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.LogEntry
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RulesScreen(nav: Nav) {
    val rules = Store.rules
    Page(
        title = "Правила",
        actions = {
            IconButton(onClick = { nav.screen = Screen.SETTINGS }) {
                Icon(Icons.Filled.Settings, contentDescription = "Налаштування")
            }
        },
        floating = {
            ExtendedFloatingActionButton(
                onClick = { nav.edit(Rule()) },
                icon = { Icon(Icons.Filled.Add, contentDescription = "Нове правило") },
                text = { Text("Нове правило") },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { PermissionBanner(nav) }
            if (Store.needsLocation()) item { LocationAccess(nav) }
            if (Store.carAddress.isNotEmpty()) item { ParkingCard(nav) }
            item {
                Hint(
                    if (rules.isEmpty()) {
                        "Правил ще немає. Створіть перше: виберіть пристрій Bluetooth, мережу Wi-Fi або місце і напишіть, про що нагадати."
                    } else {
                        "Увімкнено ${rules.count { it.enabled }} з ${rules.size}. " +
                            "Правила працюють, навіть коли застосунок закрито."
                    }
                )
            }
            items(rules, key = { it.id }) { rule -> RuleCard(rule, onOpen = { nav.edit(rule) }) }
            val recent = Store.log.filter { !it.system }.take(3)
            if (recent.isNotEmpty()) {
                item {
                    SectionTitle("Останні спрацювання")
                    recent.forEach { LogLine(it) }
                }
            }
        }
    }
}

@Composable
private fun RuleCard(rule: Rule, onOpen: () -> Unit) {
    val context = LocalContext.current
    Panel(Modifier.clickable(onClickLabel = "Змінити правило", onClick = onOpen)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RoundIcon(sourceIcon(rule.source), active = rule.enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(rule.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Hint(
                    rule.deviceName + " · " + when (rule.trigger) {
                        Trigger.CONNECT -> if (rule.source == Source.PLACE) "вхід" else "підключення"
                        Trigger.DISCONNECT -> if (rule.source == Source.PLACE) "вихід" else "відключення"
                    } + if (rule.once) " · разове" else ""
                )
                Text(
                    listOfNotNull(
                        if (rule.hasPush) "Пуш: «${rule.text.ifBlank { rule.title }}»" else null,
                        if (rule.appPackage.isNotEmpty()) "Відкрити: ${rule.appLabel}" else null,
                    ).joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (rule.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Switch(
                checked = rule.enabled,
                onCheckedChange = { on ->
                    Store.save(rule.copy(enabled = on))
                    if (on) Store.setLastFired(rule.id, 0)
                    Triggers.sync(context)
                    if (!on) {
                        Notifier.cancel(context, rule.id)
                        Store.setActive(rule.id, false)
                    }
                },
                modifier = Modifier.semantics { contentDescription = "Правило «${rule.name}»" },
            )
        }
    }
}

fun sourceIcon(source: Source): Int = when (source) {
    Source.BLUETOOTH -> R.drawable.ic_bluetooth
    Source.WIFI -> R.drawable.ic_wifi
    Source.PLACE -> R.drawable.ic_place
}

@Composable
private fun ParkingCard(nav: Nav) {
    val parked = Store.parked
    Panel(if (parked != null) Modifier.clickable { nav.screen = Screen.PARKING } else Modifier) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(R.drawable.ic_car, active = parked != null)
            Column(Modifier.weight(1f)) {
                Text("Де машина", style = MaterialTheme.typography.titleMedium)
                Hint(
                    if (parked != null) "Припарковано ${parkedAt(parked.time)} · показати на карті"
                    else "Місце збережеться, коли ${Store.carName} від’єднається"
                )
            }
        }
    }
}

/** Без цих дозволів правила мовчать, тому попереджаємо на головному екрані. */
@Composable
private fun PermissionBanner(nav: Nav) {
    val context = LocalContext.current
    val missing = remember(nav.resumed) { Permissions.missing(context) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        nav.resumed++
        if (result.any { !it.value && Permissions.blocked(context, it.key) }) {
            Permissions.openAppSettings(context)
        }
    }
    if (missing.isEmpty()) return
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Потрібні дозволи", style = MaterialTheme.typography.titleMedium)
            Hint(
                "«Пристрої поблизу» – щоб бачити підключення Bluetooth, " +
                    "«Сповіщення» – щоб показувати нагадування. Без них правила не спрацюють."
            )
            Button(onClick = { launcher.launch(missing.toTypedArray()) }) { Text("Дозволити") }
        }
    }
}

@Composable
fun LogLine(entry: LogEntry) {
    val time = remember(entry.time) {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(entry.time))
    }
    Hint("$time · «${entry.rule}» · ${entry.what}", Modifier.fillMaxWidth().padding(vertical = 4.dp))
}
