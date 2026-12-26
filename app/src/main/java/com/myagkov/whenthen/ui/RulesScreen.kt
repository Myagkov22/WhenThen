package com.myagkov.whenthen.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.Car
import com.myagkov.whenthen.data.LogEntry
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import com.myagkov.whenthen.dateTimeText
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.tr

@Composable
fun RulesScreen(nav: Nav) {
    val rules = Store.rules
    Page(
        title = tr(R.string.rules),
        actions = {
            ParkingButton(nav)
            IconButton(onClick = { nav.screen = Screen.SETTINGS }) {
                Icon(Icons.Filled.Settings, contentDescription = tr(R.string.settings))
            }
        },
        floating = {
            ExtendedFloatingActionButton(
                onClick = { nav.edit(Rule()) },
                icon = { Icon(Icons.Filled.Add, contentDescription = tr(R.string.new_rule)) },
                text = { Text(tr(R.string.new_rule)) },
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
            item { UpdatePanel(version = "", compact = true) }
            item { PermissionBanner(nav) }
            if (Store.needsLocation()) item { LocationAccess(nav) }
            item {
                Hint(
                    if (rules.isEmpty()) {
                        tr(R.string.rules_empty)
                    } else {
                        tr(R.string.rules_count, rules.count { it.enabled }.toString(), rules.size.toString())
                    }
                )
            }
            items(rules, key = { it.id }) { rule -> RuleCard(rule, nav) }
            val recent = Store.log.filter { !it.system }.take(3)
            if (recent.isNotEmpty()) {
                item {
                    SectionTitle(tr(R.string.recent))
                    recent.forEach { LogLine(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RuleCard(rule: Rule, nav: Nav) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    if (askDelete) {
        Confirm(
            title = tr(R.string.delete_rule_q),
            text = tr(R.string.delete_rule_text, rule.name),
            yes = tr(R.string.delete),
            onYes = {
                askDelete = false
                Notifier.cancel(context, rule.id)
                Store.delete(rule.id)
                Triggers.sync(context)
            },
            onNo = { askDelete = false },
        )
    }
    Panel(
        Modifier.combinedClickable(
            onClickLabel = tr(R.string.edit_rule),
            onLongClickLabel = tr(R.string.clone_or_delete),
            onLongClick = { menu = true },
            onClick = { nav.edit(rule) },
        )
    ) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(tr(R.string.clone)) },
                onClick = {
                    menu = false
                    nav.clone(rule)
                },
            )
            DropdownMenuItem(
                text = { Text(tr(R.string.delete)) },
                onClick = {
                    menu = false
                    askDelete = true
                },
            )
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RoundIcon(sourceIcon(rule.source), active = rule.enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(rule.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Hint(
                    Store.sourceName(rule) + " · " + eventText(rule.source, rule.trigger) +
                        if (rule.once) " · " + tr(R.string.one_time) else ""
                )
                Text(
                    listOfNotNull(
                        if (rule.hasPush) tr(R.string.card_push, rule.text.ifBlank { rule.title }) else null,
                        if (rule.appPackage.isNotEmpty()) tr(R.string.card_open, rule.appLabel) else null,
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
                    if (on) Store.resetFired(rule.id)
                    Triggers.sync(context)
                    if (!on) {
                        Notifier.cancel(context, rule.id)
                        Store.setActive(rule.id, false)
                    }
                },
                modifier = Modifier.semantics { contentDescription = tr(R.string.rule_named, rule.name) },
            )
        }
    }
}

fun sourceIcon(source: Source): Int = when (source) {
    Source.BLUETOOTH -> R.drawable.ic_bluetooth
    Source.WIFI -> R.drawable.ic_wifi
    Source.PLACE -> R.drawable.ic_place
}

/** Значок «P» угорі: залитий синій, коли місце машини збережене. Кілька машин – спершу список. */
@Composable
private fun ParkingButton(nav: Nav) {
    val cars = Store.cars
    if (cars.isEmpty()) return
    val saved = cars.any { it.parked != null && !it.outdated }
    var menu by remember { mutableStateOf(false) }
    fun open(car: Car) {
        menu = false
        nav.car = car.address
        nav.screen = Screen.PARKING
    }
    Box {
        IconButton(onClick = { if (cars.size == 1) open(cars.first()) else menu = true }) {
            Icon(
                painterResource(if (saved) R.drawable.ic_parking_saved else R.drawable.ic_parking),
                contentDescription = tr(R.string.where_car),
                tint = if (saved) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            cars.forEach { car ->
                val parked = car.parked
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(car.name, style = MaterialTheme.typography.bodyLarge)
                            Hint(
                                if (parked != null && car.outdated) tr(R.string.parked_outdated)
                                else if (parked != null) tr(R.string.parked, dateTimeText(parked.time))
                                else tr(R.string.will_be_saved)
                            )
                        }
                    },
                    onClick = { open(car) },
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
            Text(tr(R.string.permissions_needed), style = MaterialTheme.typography.titleMedium)
            Hint(
                tr(R.string.permissions_text)
            )
            Button(onClick = { launcher.launch(missing.toTypedArray()) }) { Text(tr(R.string.allow)) }
        }
    }
}

@Composable
fun LogLine(entry: LogEntry) {
    val time = remember(entry.time) {
        dateTimeText(entry.time)
    }
    Hint("$time · «${entry.rule}» · ${entry.what}", Modifier.fillMaxWidth().padding(vertical = 4.dp))
}
