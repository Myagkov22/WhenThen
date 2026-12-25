package com.myagkov.whenthen.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Language
import com.myagkov.whenthen.MainActivity
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.clockText
import com.myagkov.whenthen.data.QuietHours
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.event.UpdateState
import com.myagkov.whenthen.event.Updates
import com.myagkov.whenthen.tr

/** Головний екран налаштувань: розділи з коротким станом, подробиці на окремих екранах. */
@Composable
fun SettingsScreen(nav: Nav) {
    val context = LocalContext.current
    val missing = remember(nav.resumed) { missingAccess(context) }
    val quiet = Store.quiet
    val phone = tr(R.string.language_phone)
    Section(nav, R.string.settings) {
        Panel {
            Entry(
                R.drawable.ic_moon, R.string.quiet_hours,
                if (quiet.enabled) clockText(quiet.fromMinute) + " – " + clockText(quiet.toMinute) else tr(R.string.off),
            ) { nav.screen = Screen.QUIET }
            Entry(
                R.drawable.ic_car, R.string.section_parking,
                if (Store.cars.isEmpty()) tr(R.string.off) else Store.cars.joinToString(", ") { it.name },
            ) { nav.screen = Screen.CARS }
        }
        Panel {
            Entry(
                R.drawable.ic_sun, R.string.look,
                themes().first { it.first == Store.theme }.second.let { theme ->
                    val language = Language.ALL.firstOrNull { it.first == Language.chosen() }?.second ?: phone
                    if (theme == language) theme else "$theme · $language"
                },
            ) { nav.screen = Screen.LOOK }
            Entry(
                R.drawable.ic_shield, R.string.permissions,
                if (missing == 0) tr(R.string.access_ok) else tr(R.string.access_missing, missing.toString()),
            ) { nav.screen = Screen.ACCESS }
            Entry(R.drawable.ic_save, R.string.backup) { nav.screen = Screen.BACKUP }
        }
        Panel {
            Entry(R.drawable.ic_list, R.string.log_title) { nav.screen = Screen.LOG }
            val update = Updates.state
            Entry(
                R.drawable.ic_refresh, R.string.section_updates,
                if (update is UpdateState.Available) tr(R.string.update_available, update.release.title)
                else tr(R.string.version, version(context)),
            ) { nav.screen = Screen.UPDATES }
        }
    }
}

@Composable
fun QuietScreen(nav: Nav) {
    val context = LocalContext.current
    fun update(hours: QuietHours) {
        Store.updateQuiet(hours)
        Triggers.sync(context)
    }
    Section(nav, R.string.quiet_hours) {
        Panel {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                val quiet = Store.quiet
                SwitchRow(tr(R.string.quiet_switch), tr(R.string.quiet_hint), quiet.enabled) {
                    update(quiet.copy(enabled = it))
                }
                if (quiet.enabled) {
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeButton(R.string.from, quiet.fromMinute, Modifier.weight(1f)) {
                            update(Store.quiet.copy(fromMinute = it))
                        }
                        TimeButton(R.string.to, quiet.toMinute, Modifier.weight(1f)) {
                            update(Store.quiet.copy(toMinute = it))
                        }
                    }
                    SwitchRow(tr(R.string.quiet_pause), tr(R.string.quiet_pause_hint), quiet.pause) {
                        update(quiet.copy(pause = it))
                    }
                }
            }
        }
    }
}

@Composable
fun CarsScreen(nav: Nav) {
    Section(nav, R.string.section_parking) {
        if (Store.cars.isNotEmpty()) LocationAccess(nav)
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val chosen = Store.cars.isNotEmpty()
                Text(
                    if (chosen) Store.cars.joinToString(", ") { it.name } else tr(R.string.no_car),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Hint(tr(R.string.parking_hint))
                Row {
                    TextButton(onClick = { nav.screen = Screen.CAR }) {
                        Text(if (chosen) tr(R.string.change) else tr(R.string.choose_cars))
                    }
                    if (chosen) {
                        TextButton(onClick = { Store.updateCars(emptyList()) }) { Text(tr(R.string.turn_off)) }
                    }
                }
            }
        }
    }
}

@Composable
fun LookScreen(nav: Nav) = Section(nav, R.string.look) {
    SectionTitle(tr(R.string.theme))
    ThemePanel()
    SectionTitle(tr(R.string.language))
    LanguagePanel()
}

@Composable
fun BackupScreen(nav: Nav) = Section(nav, R.string.backup) { BackupPanel() }

@Composable
fun UpdatesScreen(nav: Nav) {
    val context = LocalContext.current
    Section(nav, R.string.section_updates) {
        UpdatePanel(version(context), compact = false)
        Panel {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                var notify by remember { mutableStateOf(Store.updateNotify) }
                SwitchRow(tr(R.string.update_notify), tr(R.string.update_notify_hint), notify) {
                    notify = it
                    Store.updateNotify = it
                    Updates.schedule(context)
                }
            }
        }
    }
}

@Composable
fun AccessScreen(nav: Nav) {
    val context = LocalContext.current
    val bluetooth = remember(nav.resumed) { Permissions.bluetooth(context) }
    val notifications = remember(nav.resumed) { Notifier.allowed(context) }
    val neverPaused = remember(nav.resumed) { neverPaused(context) }
    val wifiReady = remember(nav.resumed) { Permissions.wifiStep(context) == WifiStep.READY }
    val hidden = remember(nav.resumed) { Notifier.monitorHidden(context) }
    val battery = remember(nav.resumed) { Permissions.batteryUnrestricted(context) }
    Section(nav, R.string.permissions) {
        Panel {
            Status(tr(R.string.perm_nearby), tr(R.string.perm_nearby_hint), bluetooth) {
                Permissions.openAppSettings(context)
            }
            Status(tr(R.string.perm_notifications), tr(R.string.perm_notifications_hint), notifications) {
                Permissions.openNotificationSettings(context)
            }
            Status(tr(R.string.perm_unused), tr(R.string.perm_unused_hint), neverPaused) {
                Permissions.openAppSettings(context)
            }
        }
        SectionTitle(tr(R.string.section_wifi))
        LocationAccess(nav)
        Panel {
            Status(tr(R.string.perm_location), tr(R.string.perm_location_hint), wifiReady) {
                Permissions.openAppSettings(context)
            }
            Status(tr(R.string.hide_monitor), tr(R.string.hide_monitor_hint), hidden) {
                context.startActivity(Notifier.monitorSettings(context))
            }
            Status(tr(R.string.perm_battery), tr(R.string.perm_battery_hint), battery) {
                if (battery) Permissions.openAppSettings(context) else Permissions.requestBattery(context)
            }
        }
    }
}

/** Скільки дозволів бракує. Геолокацію й батарею рахуємо, лише коли вони справді потрібні. */
private fun missingAccess(context: Context): Int = listOfNotNull(
    Permissions.bluetooth(context),
    Notifier.allowed(context),
    neverPaused(context),
    if (Store.needsLocation()) Permissions.wifiStep(context) == WifiStep.READY else null,
    if (Store.needsLocation()) Permissions.batteryUnrestricted(context) else null,
).count { !it }

private fun version(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

@Composable
private fun Section(nav: Nav, @StringRes title: Int, content: @Composable ColumnScope.() -> Unit) =
    Page(title = tr(title), onBack = { nav.back() }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }

@Composable
private fun Entry(@DrawableRes icon: Int, @StringRes title: Int, state: String? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(title), style = MaterialTheme.typography.bodyLarge)
            if (state != null) Hint(state)
        }
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = scheme.outline,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun themes(): List<Pair<String, String>> = listOf(
    "" to tr(R.string.language_phone),
    Store.LIGHT to tr(R.string.theme_light),
    Store.DARK to tr(R.string.theme_dark),
)

@Composable
private fun ThemePanel() {
    val activity = LocalContext.current as? MainActivity
    ChoicePanel(
        title = tr(R.string.theme),
        options = themes(),
        chosen = Store.theme,
    ) {
        Store.updateTheme(it)
        activity?.applyTheme()
    }
}

@Composable
private fun LanguagePanel() {
    val activity = LocalContext.current as? Activity
    val chosen = Language.chosen()
    ChoicePanel(
        title = tr(R.string.language),
        options = listOf("" to tr(R.string.language_phone)) + Language.ALL,
        chosen = chosen,
        hint = if (chosen.isEmpty()) Language.ALL.first { it.first == tr(R.string.lang) }.second else null,
    ) { tag -> activity?.let { Language.choose(it, tag) } }
}

/** Плитка з вибраним значенням, яка відкриває список. */
@Composable
private fun ChoicePanel(
    title: String,
    options: List<Pair<String, String>>,
    chosen: String,
    hint: String? = null,
    onChoose: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Panel(Modifier.clickable { open = true }) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(options.firstOrNull { it.first == chosen }?.second ?: chosen, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Hint(hint)
        }
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (value, name) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = value == chosen, role = Role.RadioButton) {
                                open = false
                                if (value != chosen) onChoose(value)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == chosen, onClick = null)
                        Text(name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr(R.string.cancel)) } },
    )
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
        TextButton(onClick = onFix) { Text(if (ok) tr(R.string.ok) else tr(R.string.open)) }
    }
}

@Composable
fun LogScreen(nav: Nav) {
    Page(
        title = tr(R.string.log_short),
        onBack = { nav.back() },
        actions = {
            if (Store.log.isNotEmpty()) {
                TextButton(onClick = { Store.clearLog() }) { Text(tr(R.string.clear)) }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            if (Store.log.isEmpty()) item { Hint(tr(R.string.log_empty)) }
            items(Store.log) { LogLine(it) }
        }
    }
}
