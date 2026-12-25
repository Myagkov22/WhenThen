package com.myagkov.whenthen

import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.myagkov.whenthen.data.BtDevice
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.Rule
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.event.Updates
import com.myagkov.whenthen.event.WifiMonitor
import com.myagkov.whenthen.ui.AccessScreen
import com.myagkov.whenthen.ui.AppScreen
import com.myagkov.whenthen.ui.AppTheme
import com.myagkov.whenthen.ui.BackupScreen
import com.myagkov.whenthen.ui.CarsScreen
import com.myagkov.whenthen.ui.DeviceScreen
import com.myagkov.whenthen.ui.EditScreen
import com.myagkov.whenthen.ui.LogScreen
import com.myagkov.whenthen.ui.LookScreen
import com.myagkov.whenthen.ui.NetworkScreen
import com.myagkov.whenthen.ui.ParkingScreen
import com.myagkov.whenthen.ui.PlaceScreen
import com.myagkov.whenthen.ui.PlacesScreen
import com.myagkov.whenthen.ui.QuietScreen
import com.myagkov.whenthen.ui.RulesScreen
import com.myagkov.whenthen.ui.SettingsScreen
import com.myagkov.whenthen.ui.UpdatesScreen
import com.myagkov.whenthen.ui.isDark

enum class Screen { RULES, EDIT, DEVICE, NETWORK, PLACES, PLACE, APP, CAR, PARKING, SETTINGS, QUIET, CARS, LOOK, ACCESS, BACKUP, UPDATES, LOG }

class Nav : ViewModel() {
    var screen by mutableStateOf(Screen.RULES)
    var original by mutableStateOf(Rule())
    var draft by mutableStateOf(Rule())
    var askDiscard by mutableStateOf(false)

    /** Росте при кожному поверненні в застосунок, щоб екрани перечитали дозволи. */
    var resumed by mutableIntStateOf(0)

    /** Яку машину показуємо на карті. */
    var car by mutableStateOf("")

    /** Позначені у списку місця, доки не натиснули «Готово». */
    var picked by mutableStateOf<List<Int>>(emptyList())

    /** Місце, яке створюємо або змінюємо на карті. */
    var place by mutableStateOf(Place())

    /** Місць ще немає – список порожній, тож одразу відкриваємо карту. */
    fun choosePlaces() {
        picked = draft.places
        if (Store.places.isEmpty()) editPlace(Place()) else screen = Screen.PLACES
    }

    fun editPlace(target: Place) {
        place = target
        screen = Screen.PLACE
    }

    /** Росте, коли курсор треба поставити в назву. */
    var focusName by mutableIntStateOf(0)

    fun clone(rule: Rule) {
        edit(Rule())
        draft = rule.opposite(tr(R.string.copy_name, rule.name))
        focusName++
    }

    fun edit(rule: Rule) {
        original = rule
        draft = rule
        askDiscard = false
        screen = Screen.EDIT
    }

    fun back() {
        when (screen) {
            Screen.EDIT -> if (draft != original) askDiscard = true else screen = Screen.RULES
            Screen.DEVICE, Screen.NETWORK, Screen.PLACES, Screen.APP -> screen = Screen.EDIT
            Screen.PLACE -> screen = if (Store.places.isEmpty()) Screen.EDIT else Screen.PLACES
            Screen.CAR -> screen = Screen.CARS
            Screen.QUIET, Screen.CARS, Screen.LOOK, Screen.ACCESS, Screen.BACKUP, Screen.UPDATES, Screen.LOG ->
                screen = Screen.SETTINGS
            else -> screen = Screen.RULES
        }
    }
}

class MainActivity : ComponentActivity() {
    private val nav: Nav by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme()
        WifiMonitor.remember(this)
        if (savedInstanceState == null) acknowledge(intent)
        Notifier.createChannels(this) // мову могли змінити
        setContent {
            AppTheme {
                BackHandler(enabled = nav.screen != Screen.RULES) { nav.back() }
                when (nav.screen) {
                    Screen.RULES -> RulesScreen(nav)
                    Screen.EDIT -> EditScreen(nav)
                    Screen.DEVICE -> DeviceScreen(nav, nav.draft.devices, tr(R.string.devices_hint), false) { picked ->
                        nav.draft = nav.draft.copy(
                            devices = picked,
                            address = picked.first().address,
                            deviceName = picked.joinToString(", ") { it.name },
                        )
                        nav.screen = Screen.EDIT
                    }
                    Screen.CAR -> DeviceScreen(
                        nav,
                        Store.cars.map { BtDevice(it.address, it.name) },
                        tr(R.string.cars_hint),
                        true,
                    ) { picked ->
                        Store.updateCars(picked)
                        nav.screen = Screen.CARS
                    }
                    Screen.PLACES -> PlacesScreen(nav)
                    Screen.PLACE -> PlaceScreen(nav)
                    Screen.APP -> AppScreen(nav)
                    Screen.PARKING -> ParkingScreen(nav)
                    Screen.NETWORK -> NetworkScreen(nav)
                    Screen.SETTINGS -> SettingsScreen(nav)
                    Screen.QUIET -> QuietScreen(nav)
                    Screen.CARS -> CarsScreen(nav)
                    Screen.LOOK -> LookScreen(nav)
                    Screen.ACCESS -> AccessScreen(nav)
                    Screen.BACKUP -> BackupScreen(nav)
                    Screen.UPDATES -> UpdatesScreen(nav)
                    Screen.LOG -> LogScreen(nav)
                }
            }
        }
    }

    /** Значки годинника й батареї мають читатися на тлі вибраної теми, а не теми телефона. */
    fun applyTheme() {
        val system = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val dark = isDark(system == Configuration.UI_MODE_NIGHT_YES)
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        enableEdgeToEdge(bars, bars)
        // З Android 12 тему пам'ятає і система, тож заставка при запуску того самого кольору.
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (Store.theme) {
                    Store.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    Store.DARK -> UiModeManager.MODE_NIGHT_YES
                    else -> UiModeManager.MODE_NIGHT_AUTO
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acknowledge(intent)
    }

    override fun onResume() {
        super.onResume()
        nav.resumed++
        Triggers.sync(this)
        Notifier.remindOverdue(this)
        Updates.continueInstall(this)
        Updates.checkSometimes(this)
    }

    /** Натиснули на звичайне сповіщення: воно зникає, отже нагадування побачили. */
    private fun acknowledge(intent: Intent?) {
        // Відкрили зі списку недавніх: це старий намір, а не щойно натиснуте сповіщення.
        if ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val rule = Store.rule(intent?.getIntExtra(Notifier.EXTRA_RULE, 0) ?: 0) ?: return
        if (!rule.repeatUntilDone) Store.setActive(rule.id, false)
    }
}
