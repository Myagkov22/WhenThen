package com.myagkov.whenthen.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.clockText
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import com.myagkov.whenthen.distanceText
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.tr
import com.myagkov.whenthen.weekDays

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(nav: Nav) {
    val context = LocalContext.current
    val rule = nav.draft
    val isNew = rule.id == 0
    val wifi = rule.source == Source.WIFI
    val place = rule.source == Source.PLACE
    val scroll = rememberScrollState()
    var showWindow by remember { mutableIntStateOf(0) }
    LaunchedEffect(showWindow) {
        if (showWindow > 0) {
            // Чекаємо, доки вибір часу з'явиться на екрані, і прокручуємо до нього.
            repeat(2) { withFrameNanos { } }
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(nav.focusName) {
        if (nav.focusName > 0) {
            withFrameNanos { }
            nameFocus.requestFocus()
            nav.focusName = 0 // останнім: зміна ключа перериває цей блок
        }
    }
    var askDelete by remember { mutableStateOf(false) }

    fun change(next: Rule) {
        nav.draft = next
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    Page(
        title = if (isNew) tr(R.string.new_rule) else tr(R.string.rule),
        onBack = { nav.back() },
        actions = {
            if (!isNew) {
                IconButton(onClick = { nav.clone(rule) }) {
                    Icon(painterResource(R.drawable.ic_copy), contentDescription = tr(R.string.clone_rule))
                }
                IconButton(onClick = { askDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = tr(R.string.delete_rule))
                }
            }
        },
        bottom = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (!Notifier.show(context, named(rule), test = true)) {
                            toast(tr(R.string.toast_blocked))
                        } else if (rule.sound && Notifier.quietNow()) {
                            toast(tr(R.string.toast_quiet))
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(tr(R.string.test)) }
                Button(
                    onClick = {
                        when {
                            !rule.hasSource -> toast(if (place) tr(R.string.choose_place) else if (wifi) tr(R.string.choose_network) else tr(R.string.choose_device))
                            !rule.hasPush && rule.appPackage.isEmpty() -> toast(tr(R.string.toast_no_action))
                            rule.window && rule.days.isEmpty() -> toast(tr(R.string.toast_no_day))
                            else -> {
                                if (!isNew) {
                                    // Старе сповіщення могло лишитися від попередніх налаштувань.
                                    Notifier.cancel(context, rule.id)
                                    Store.setActive(rule.id, false)
                                }
                                val saved = Store.save(named(rule).copy(enabled = true))
                                Store.resetFired(saved.id)
                                Triggers.sync(context)
                                nav.screen = Screen.RULES
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(tr(R.string.save)) }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = rule.name,
                onValueChange = { change(rule.copy(name = it)) },
                label = { Text(tr(R.string.name)) },
                placeholder = { Text(tr(R.string.name_example)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )

            SectionTitle(tr(R.string.section_when))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Source.BLUETOOTH to "Bluetooth",
                    Source.WIFI to "Wi-Fi",
                    Source.PLACE to tr(R.string.place_on_map),
                ).forEach { (source, label) ->
                    Tile(label, sourceIcon(source), rule.source == source, Modifier.weight(1f)) {
                        if (rule.source != source) {
                            change(
                                rule.copy(
                                    source = source, address = "", deviceName = "",
                                    networks = emptyList(), devices = emptyList(), places = emptyList(),
                                )
                            )
                        }
                    }
                }
            }
            EventSwitch(rule.source, rule.trigger) { change(rule.copy(trigger = it)) }
            Panel(Modifier.clickable {
                when (rule.source) {
                    Source.BLUETOOTH -> nav.screen = Screen.DEVICE
                    Source.WIFI -> nav.screen = Screen.NETWORK
                    Source.PLACE -> nav.choosePlaces()
                }
            }) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIcon(sourceIcon(rule.source), active = rule.hasSource)
                    Column {
                        Text(
                            Store.sourceName(rule).ifEmpty { if (place) tr(R.string.choose_place) else if (wifi) tr(R.string.choose_network) else tr(R.string.choose_device) },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Hint(
                            when {
                                place && rule.places.size > 1 -> tr(R.string.any_place)
                                place && rule.hasSource ->
                                    tr(R.string.radius, distanceText(Store.place(rule.places.first())?.radius ?: 0))
                                place -> tr(R.string.place_source_hint)
                                wifi -> tr(R.string.network_source_hint)
                                rule.address.isEmpty() -> tr(R.string.device_source_hint)
                                rule.devices.size > 1 -> tr(R.string.any_device)
                                else -> rule.address
                            }
                        )
                    }
                }
            }

            if (wifi && rule.trigger == Trigger.DISCONNECT) {
                Hint(tr(R.string.wifi_leave_hint))
            }

            if (place) {
                Hint(tr(R.string.place_delay_hint))
            }

            SectionTitle(tr(R.string.section_push))
            OutlinedTextField(
                value = rule.title,
                onValueChange = { change(rule.copy(title = it)) },
                label = { Text(tr(R.string.push_title)) },
                placeholder = { Text(tr(R.string.push_title_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = rule.text,
                onValueChange = { change(rule.copy(text = it)) },
                label = { Text(tr(R.string.push_text)) },
                placeholder = { Text(tr(R.string.push_text_example)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(if (place) tr(R.string.mark_place) else if (wifi) tr(R.string.mark_network) else tr(R.string.mark_device), tr(R.string.mark_time)).forEach { mark ->
                    AssistChip(
                        onClick = {
                            val gap = if (rule.text.isEmpty() || rule.text.endsWith(" ")) "" else " "
                            change(rule.copy(text = rule.text + gap + mark))
                        },
                        label = { Text("+ $mark") },
                    )
                }
            }
            SwitchRow(tr(R.string.with_sound), null, rule.sound) { change(rule.copy(sound = it)) }
            SwitchRow(
                tr(R.string.repeat),
                tr(R.string.repeat_hint),
                rule.repeatUntilDone,
            ) { change(rule.copy(repeatUntilDone = it)) }

            SectionTitle(tr(R.string.section_app))
            Panel(Modifier.clickable { nav.screen = Screen.APP }) {
                Row(
                    Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        rule.appLabel.ifEmpty { tr(R.string.choose_app) },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (rule.appPackage.isNotEmpty()) {
                        TextButton(
                            onClick = { change(rule.copy(appPackage = "", appLabel = "", autoOpen = false)) }
                        ) { Text(tr(R.string.remove)) }
                    }
                }
            }
            if (rule.appPackage.isNotEmpty()) {
                SwitchRow(
                    tr(R.string.auto_open),
                    if (rule.autoOpen) tr(R.string.auto_open_on)
                    else tr(R.string.auto_open_off),
                    rule.autoOpen,
                ) { change(rule.copy(autoOpen = it)) }
                val overlay = remember(nav.resumed) { Settings.canDrawOverlays(context) }
                if (rule.autoOpen && !overlay) {
                    Hint(tr(R.string.overlay_needed))
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        }
                    ) { Text(tr(R.string.give_permission)) }
                }
            }

            SectionTitle(tr(R.string.section_more))
            SwitchRow(
                tr(R.string.once),
                tr(R.string.once_hint),
                rule.once,
            ) { change(rule.copy(once = it)) }
            SwitchRow(
                tr(R.string.cooldown),
                if (wifi || place) tr(R.string.cooldown_place) else tr(R.string.cooldown_device),
                rule.cooldown,
            ) { change(rule.copy(cooldown = it)) }
            SwitchRow(tr(R.string.window), null, rule.window) {
                change(rule.copy(window = it))
                if (it) showWindow++
            }
            if (rule.window) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton(R.string.from, rule.fromMinute, Modifier.weight(1f)) { change(nav.draft.copy(fromMinute = it)) }
                    TimeButton(R.string.to, rule.toMinute, Modifier.weight(1f)) { change(nav.draft.copy(toMinute = it)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    weekDays().forEach { (day, label) ->
                        FilterChip(
                            selected = day in rule.days,
                            onClick = {
                                change(rule.copy(days = if (day in rule.days) rule.days - day else rule.days + day))
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    }

    if (askDelete) {
        Confirm(
            title = tr(R.string.delete_rule_q),
            text = tr(R.string.delete_rule_text, rule.name),
            yes = tr(R.string.delete),
            onYes = {
                Notifier.cancel(context, rule.id)
                Store.delete(rule.id)
                Triggers.sync(context)
                nav.screen = Screen.RULES
            },
            onNo = { askDelete = false },
        )
    }
    if (nav.askDiscard) {
        Confirm(
            title = tr(R.string.leave_q),
            text = tr(R.string.leave_text),
            yes = tr(R.string.leave),
            onYes = {
                nav.askDiscard = false
                nav.screen = Screen.RULES
            },
            onNo = { nav.askDiscard = false },
        )
    }
}

private fun named(rule: Rule): Rule =
    if (rule.name.isBlank()) rule.copy(name = Store.sourceName(rule).ifBlank { tr(R.string.new_rule) }) else rule

@Composable
fun TimeButton(@StringRes label: Int, minutes: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context, { _, hour, minute -> onPick(hour * 60 + minute) }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(context)
            ).show()
        },
        modifier = modifier,
    ) { Text(tr(label, clockText(minutes))) }
}

@Composable
fun Confirm(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes) } },
        dismissButton = { TextButton(onClick = onNo) { Text(tr(R.string.cancel)) } },
    )
}
