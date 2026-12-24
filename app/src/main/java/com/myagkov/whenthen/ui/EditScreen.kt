package com.myagkov.whenthen.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Source
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.data.Trigger
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers

private val DAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд")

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
        title = if (isNew) "Нове правило" else "Правило",
        onBack = { nav.back() },
        actions = {
            if (!isNew) {
                IconButton(onClick = { nav.clone(rule) }) {
                    Icon(painterResource(R.drawable.ic_copy), contentDescription = "Клонувати правило")
                }
                IconButton(onClick = { askDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Видалити правило")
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
                            toast("Сповіщення заборонені. Дозвольте їх у налаштуваннях.")
                        } else if (rule.sound && Notifier.quietNow()) {
                            toast("Зараз тихі години, тому пуш прийшов без звуку")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Перевірити") }
                Button(
                    onClick = {
                        when {
                            !rule.hasSource -> toast(if (place) "Виберіть місце" else if (wifi) "Виберіть мережу" else "Виберіть пристрій")
                            !rule.hasPush && rule.appPackage.isEmpty() -> toast("Напишіть текст нагадування або виберіть застосунок")
                            rule.window && rule.days.isEmpty() -> toast("Виберіть хоча б один день")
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
                ) { Text("Зберегти") }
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
                label = { Text("Назва") },
                placeholder = { Text("Сів у машину") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )

            SectionTitle("Коли")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Source.BLUETOOTH to "Bluetooth",
                    Source.WIFI to "Wi-Fi",
                    Source.PLACE to "Місце на карті",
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
                            Store.sourceName(rule).ifEmpty { if (place) "Вибрати місце" else if (wifi) "Вибрати мережу" else "Вибрати пристрій" },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Hint(
                            when {
                                place && rule.places.size > 1 -> "Спрацює будь-яке з них"
                                place && rule.hasSource ->
                                    "Радіус ${RuleLogic.radiusText(Store.place(rule.places.first())?.radius ?: 0)}"
                                place -> "Одне або кілька, зі списку чи на карті"
                                wifi -> "Одна або кілька мереж Wi-Fi"
                                rule.address.isEmpty() -> "Один або кілька зі списку телефона"
                                rule.devices.size > 1 -> "Спрацює будь-який із них"
                                else -> rule.address
                            }
                        )
                    }
                }
            }

            if (wifi && rule.trigger == Trigger.DISCONNECT) {
                Hint("Спрацює, якщо мережі немає 2 хвилини поспіль. Короткі обриви не рахуються.")
            }

            if (place) {
                Hint("Android помічає вхід або вихід за кілька хвилин, а не миттєво. Так він береже батарею.")
            }

            SectionTitle("Пуш-сповіщення")
            OutlinedTextField(
                value = rule.title,
                onValueChange = { change(rule.copy(title = it)) },
                label = { Text("Заголовок") },
                placeholder = { Text("Як назва правила") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = rule.text,
                onValueChange = { change(rule.copy(text = it)) },
                label = { Text("Текст") },
                placeholder = { Text("Взяв перепустку й ключі?") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(if (place) "{місце}" else if (wifi) "{мережа}" else "{пристрій}", "{час}").forEach { mark ->
                    AssistChip(
                        onClick = {
                            val gap = if (rule.text.isEmpty() || rule.text.endsWith(" ")) "" else " "
                            change(rule.copy(text = rule.text + gap + mark))
                        },
                        label = { Text("+ $mark") },
                    )
                }
            }
            SwitchRow("Зі звуком і вібрацією", null, rule.sound) { change(rule.copy(sound = it)) }
            SwitchRow(
                "Повторювати до «Готово»",
                "Якщо змахнути, пуш з’явиться знову, але без звуку",
                rule.repeatUntilDone,
            ) { change(rule.copy(repeatUntilDone = it)) }

            SectionTitle("Відкрити застосунок")
            Panel(Modifier.clickable { nav.screen = Screen.APP }) {
                Row(
                    Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        rule.appLabel.ifEmpty { "Вибрати, наприклад навігатор" },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (rule.appPackage.isNotEmpty()) {
                        TextButton(
                            onClick = { change(rule.copy(appPackage = "", appLabel = "", autoOpen = false)) }
                        ) { Text("Прибрати") }
                    }
                }
            }
            if (rule.appPackage.isNotEmpty()) {
                SwitchRow(
                    "Відкривати самому",
                    if (rule.autoOpen) "Працює, коли екран увімкнено й телефон розблоковано"
                    else "Зараз у пуші буде кнопка «Відкрити»",
                    rule.autoOpen,
                ) { change(rule.copy(autoOpen = it)) }
                val overlay = remember(nav.resumed) { Settings.canDrawOverlays(context) }
                if (rule.autoOpen && !overlay) {
                    Hint("Потрібен дозвіл «Показ поверх інших застосунків». Без нього Android не дає відкривати застосунки з фону.")
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        }
                    ) { Text("Дати дозвіл") }
                }
            }

            SectionTitle("Додатково")
            SwitchRow(
                "Лише один раз",
                "Правило спрацює і саме вимкнеться",
                rule.once,
            ) { change(rule.copy(once = it)) }
            SwitchRow(
                "Не частіше ніж раз на 10 хвилин",
                if (wifi || place) "Щоб не нагадувати повторно, якщо вийшли ненадовго" else "Машина може перепідключатися на світлофорі",
                rule.cooldown,
            ) { change(rule.copy(cooldown = it)) }
            SwitchRow("Лише у вибраний час", null, rule.window) {
                change(rule.copy(window = it))
                if (it) showWindow++
            }
            if (rule.window) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("З", rule.fromMinute, Modifier.weight(1f)) { change(nav.draft.copy(fromMinute = it)) }
                    TimeButton("До", rule.toMinute, Modifier.weight(1f)) { change(nav.draft.copy(toMinute = it)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAYS.forEachIndexed { index, label ->
                        val day = index + 1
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
            title = "Видалити правило?",
            text = "Правило «${rule.name}» зникне назавжди.",
            yes = "Видалити",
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
            title = "Вийти без збереження?",
            text = "Зміни в правилі буде втрачено.",
            yes = "Вийти",
            onYes = {
                nav.askDiscard = false
                nav.screen = Screen.RULES
            },
            onNo = { nav.askDiscard = false },
        )
    }
}

private fun named(rule: Rule): Rule =
    if (rule.name.isBlank()) rule.copy(name = Store.sourceName(rule).ifBlank { "Нове правило" }) else rule

@Composable
fun TimeButton(label: String, minutes: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context, { _, hour, minute -> onPick(hour * 60 + minute) }, minutes / 60, minutes % 60, true
            ).show()
        },
        modifier = modifier,
    ) { Text("$label ${RuleLogic.clock(minutes)}") }
}

@Composable
fun Confirm(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes) } },
        dismissButton = { TextButton(onClick = onNo) { Text("Скасувати") } },
    )
}
