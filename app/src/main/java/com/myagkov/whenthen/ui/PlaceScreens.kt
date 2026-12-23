package com.myagkov.whenthen.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Locations
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.roundToInt

private val UKRAINE = Look(Spot(48.6, 31.4), 4.8)

/** Масштаб, за якого коло займає більшу частину карти завширшки близько 330 dp. */
private fun zoomFor(spot: Spot, radius: Int): Double {
    val metersPerDp = 2.5 * radius / 330
    return log2(78_271.5 * cos(spot.lat * PI / 180) / metersPerDp)
}

@Composable
fun PlaceScreen(nav: Nav) {
    val context = LocalContext.current
    val rule = nav.draft
    val had = rule.address.isNotEmpty()
    var point by remember { mutableStateOf(if (had) Spot(rule.lat, rule.lon) else null) }
    var radius by remember { mutableIntStateOf(rule.radius) }
    var name by remember { mutableStateOf(rule.deviceName) }
    var look by remember { mutableStateOf(point?.let { Look(it, zoomFor(it, rule.radius)) } ?: UKRAINE) }
    var searching by remember { mutableStateOf(false) }

    fun findMe(choose: Boolean) {
        searching = true
        Locations.now(context) { found ->
            searching = false
            if (found != null) {
                val here = Spot(found.latitude, found.longitude)
                if (choose) point = here
                if (choose || point == null) look = Look(here, zoomFor(here, radius))
            } else if (choose) {
                Toast.makeText(context, "Не вдалося визначити місце. Перевірте геолокацію.", Toast.LENGTH_LONG).show()
            }
        }
    }
    // Нове місце: одразу показуємо околиці, але точку лишаємо вибрати вам.
    LaunchedEffect(nav.resumed) { if (point == null && Locations.allowed(context)) findMe(choose = false) }

    Page(title = "Місце на карті", onBack = { nav.back() }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            MapCanvas(look, point, radius, Modifier.fillMaxWidth().weight(1f)) { point = it }
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LocationAccess(nav)
                if (point == null) {
                    Hint("Торкніться місця на карті або натисніть «Я тут».")
                } else {
                    Text("Радіус: ${RuleLogic.radiusText(radius)}", style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = RuleLogic.radiusIndex(radius).toFloat(),
                        onValueChange = { position ->
                            val next = RuleLogic.RADII[position.roundToInt()]
                            if (next != radius) {
                                radius = next
                                // Карта віддаляється або наближається, щоб коло було видно повністю.
                                point?.let { look = Look(it, zoomFor(it, next)) }
                            }
                        },
                        valueRange = 0f..RuleLogic.RADII.lastIndex.toFloat(),
                    )
                    if (radius < 100) {
                        Hint("Менше 100 м ненадійно: похибка геолокації може бути більшою за саму зону.")
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Назва місця") },
                        placeholder = { Text("Дача") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { findMe(choose = true) },
                        enabled = !searching,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (searching) "Шукаю…" else "Я тут") }
                    Button(
                        onClick = {
                            point?.let {
                                nav.draft = nav.draft.copy(
                                    address = "map", lat = it.lat, lon = it.lon, radius = radius,
                                    deviceName = name.trim().ifEmpty { "Місце на карті" },
                                )
                                nav.screen = Screen.EDIT
                            }
                        },
                        enabled = point != null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Готово") }
                }
            }
        }
    }
}

fun parkedAt(time: Long): String =
    SimpleDateFormat("dd.MM 'о' HH:mm", Locale.getDefault()).format(Date(time))

@Composable
fun ParkingScreen(nav: Nav) {
    val context = LocalContext.current
    val owner = Store.cars.firstOrNull { it.address == nav.car }
    val car = owner?.parked
    Page(
        title = "Де машина",
        onBack = { nav.back() },
        actions = {
            if (car != null) {
                TextButton(
                    onClick = {
                        Store.updateParked(nav.car, null)
                        nav.screen = Screen.RULES
                    }
                ) { Text("Забути") }
            }
        },
    ) { padding ->
        if (car == null) {
            Hint("Місце ще не збережено.", Modifier.padding(padding).padding(16.dp))
            return@Page
        }
        val spot = Spot(car.lat, car.lon)
        val look = remember(car) { Look(spot, 16.5) }
        Column(Modifier.fillMaxSize().padding(padding)) {
            MapCanvas(look, spot, car.accuracy.coerceAtLeast(5), Modifier.fillMaxWidth().weight(1f))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(owner.name, style = MaterialTheme.typography.titleMedium)
                Hint("Припарковано ${parkedAt(car.time)}. Коло показує похибку: близько ${car.accuracy} м.")
                Button(
                    onClick = {
                        val at = "${car.lat},${car.lon}"
                        val uri = Uri.parse("geo:$at?q=$at(${Uri.encode(owner.name)})")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure {
                            Toast.makeText(context, "Немає застосунку з картами", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Відкрити в картах") }
            }
        }
    }
}
