package com.myagkov.whenthen.ui

import android.content.Intent
import android.location.Location
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.data.Place
import com.myagkov.whenthen.data.RuleLogic
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.dateTimeText
import com.myagkov.whenthen.distanceText
import com.myagkov.whenthen.errorText
import com.myagkov.whenthen.event.Locations
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.tr
import com.myagkov.whenthen.trCount
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.roundToInt

/** До цієї відстані показуємо на карті і машину, і людину. */
private const val BOTH_METERS = 20_000f
private const val WALK_METERS = 3_000

/** Ближче відстань менша за похибку, показувати її немає сенсу. */
private const val NEAR_METERS = 10

private val UKRAINE = Look(Spot(48.6, 31.4), 4.8)

/** Масштаб, за якого коло займає більшу частину карти завширшки близько 330 dp. */
private fun zoomFor(spot: Spot, radius: Int): Double {
    val metersPerDp = 2.5 * radius / 330
    return log2(78_271.5 * cos(spot.lat * PI / 180) / metersPerDp)
}

@Composable
fun PlaceScreen(nav: Nav) {
    val context = LocalContext.current
    val old = remember { nav.place }
    val isNew = old.id == 0
    var point by remember { mutableStateOf(if (isNew) null else Spot(old.lat, old.lon)) }
    var radius by remember { mutableIntStateOf(old.radius) }
    var name by remember { mutableStateOf(old.name) }
    var look by remember { mutableStateOf(point?.let { Look(it, zoomFor(it, old.radius)) } ?: UKRAINE) }
    /** Похибка точки, знайденої кнопкою «Я тут». null – точку поставили на карті. */
    var error by remember { mutableStateOf<Int?>(null) }
    var stopSearch by remember { mutableStateOf<(() -> Unit)?>(null) }
    val searching = stopSearch != null
    DisposableEffect(Unit) { onDispose { stopSearch?.invoke() } }
    var askSave by remember { mutableStateOf<Place?>(null) }
    var askDelete by remember { mutableStateOf(false) }

    fun save(place: Place) {
        val first = Store.places.isEmpty()
        val saved = Store.savePlace(place)
        Triggers.sync(context)
        if (isNew) nav.picked = nav.picked + saved.id
        if (first) {
            // Вибирати ще нема з чого, тому список пропускаємо.
            nav.draft = nav.draft.copy(places = nav.picked)
            nav.screen = Screen.EDIT
        } else {
            nav.screen = Screen.PLACES
        }
    }

    askSave?.let { place ->
        Confirm(
            title = tr(R.string.change_place_q),
            text = tr(R.string.change_place_text, ruleNames(old.id)),
            yes = tr(R.string.change),
            onYes = {
                askSave = null
                save(place)
            },
            onNo = { askSave = null },
        )
    }
    if (askDelete && Store.rulesAt(old.id).isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(tr(R.string.place_used)) },
            text = { Text(tr(R.string.place_used_text, ruleNames(old.id))) },
            confirmButton = { TextButton(onClick = { askDelete = false }) { Text(tr(R.string.got_it)) } },
        )
    } else if (askDelete) {
        Confirm(
            title = tr(R.string.delete_place_q),
            text = tr(R.string.delete_place_text, old.name),
            yes = tr(R.string.delete),
            onYes = {
                askDelete = false
                Store.deletePlace(old.id)
                nav.picked = nav.picked - old.id
                nav.draft = nav.draft.copy(places = nav.draft.places - old.id)
                nav.back()
            },
            onNo = { askDelete = false },
        )
    }

    fun showAround() = Locations.now(context) { found ->
        if (found != null && point == null) {
            val here = Spot(found.latitude, found.longitude)
            look = Look(here, zoomFor(here, radius))
        }
    }

    fun findMe() {
        fun put(found: Location) {
            val here = Spot(found.latitude, found.longitude)
            point = here
            error = found.accuracy.roundToInt()
            look = Look(here, zoomFor(here, radius))
        }
        var done = false
        val stop = Locations.precise(context, 20_000, onBetter = ::put) { found ->
            done = true
            stopSearch = null
            if (found != null) {
                put(found)
            } else {
                Toast.makeText(context, tr(R.string.location_failed), Toast.LENGTH_LONG).show()
            }
        }
        if (!done) stopSearch = stop
    }
    // Нове місце: одразу показуємо околиці, але точку лишаємо вибрати вам.
    LaunchedEffect(nav.resumed) { if (point == null && Locations.allowed(context)) showAround() }

    Page(
        title = if (isNew) tr(R.string.new_place) else tr(R.string.place),
        onBack = { nav.back() },
        actions = {
            if (!isNew) {
                IconButton(onClick = { askDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = tr(R.string.delete_place))
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            MapCanvas(look, point, radius, Modifier.fillMaxWidth().weight(1f)) {
                // Точку поставили самі: пошук більше не потрібен.
                stopSearch?.invoke()
                stopSearch = null
                error = null
                point = it
            }
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LocationAccess(nav)
                if (point == null) {
                    Hint(tr(R.string.tap_map))
                } else {
                    error?.let {
                        Hint(
                            when {
                                searching -> tr(R.string.refining, errorText(it))
                                it > RuleLogic.ROUGH_METERS ->
                                    tr(R.string.accuracy_rough, errorText(it))
                                else -> tr(R.string.accuracy, errorText(it))
                            }
                        )
                    }
                    Text(tr(R.string.radius, distanceText(radius)), style = MaterialTheme.typography.bodyLarge)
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
                        Hint(tr(R.string.radius_small, distanceText(100)))
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(tr(R.string.place_name)) },
                        placeholder = { Text(tr(R.string.place_example)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { findMe() },
                        enabled = !searching,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (searching) tr(R.string.searching) else tr(R.string.im_here)) }
                    Button(
                        onClick = {
                            point?.let {
                                val place = Place(
                                    old.id, name.trim().ifEmpty { tr(R.string.place_number, (Store.places.size + 1).toString()) },
                                    it.lat, it.lon, radius,
                                )
                                // Про правило, яке редагуємо зараз, не перепитуємо.
                                val others = Store.rulesAt(old.id).any { rule -> rule.id != nav.draft.id }
                                if (place != old && others) askSave = place else save(place)
                            }
                        },
                        enabled = point != null,
                        modifier = Modifier.weight(1f),
                    ) { Text(tr(R.string.done)) }
                }
            }
        }
    }
}

private fun ruleNames(placeId: Int): String =
    Store.rulesAt(placeId).joinToString(", ") { "«${it.name}»" }

/** Збережені місця: позначаємо потрібні, карта лише для нового або для змін. */
@Composable
fun PlacesScreen(nav: Nav) {
    Page(
        title = tr(R.string.my_places),
        onBack = { nav.back() },
        bottom = {
            Button(
                onClick = {
                    nav.draft = nav.draft.copy(places = nav.picked)
                    nav.screen = Screen.EDIT
                },
                enabled = nav.picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            ) { Text(if (nav.picked.size > 1) tr(R.string.done_count, nav.picked.size.toString()) else tr(R.string.done)) }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { LocationAccess(nav) }
            item { Hint(tr(R.string.places_hint)) }
            items(Store.places, key = { it.id }) { place ->
                val selected = place.id in nav.picked
                val used = Store.rulesAt(place.id).size
                Panel(
                    Modifier.toggleable(selected, role = Role.Checkbox) { add ->
                        nav.picked = if (add) nav.picked + place.id else nav.picked - place.id
                    }
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundIcon(R.drawable.ic_place, active = selected)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(place.name, style = MaterialTheme.typography.bodyLarge)
                            Hint(
                                distanceText(place.radius) +
                                    if (used > 0) " · " + trCount(R.plurals.in_rules, used) else ""
                            )
                        }
                        IconButton(onClick = { nav.editPlace(place) }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = tr(R.string.edit_named, place.name),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(checked = selected, onCheckedChange = null)
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { nav.editPlace(Place()) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr(R.string.new_place_on_map)) }
            }
        }
    }
}

@Composable
fun ParkingScreen(nav: Nav) {
    val context = LocalContext.current
    val owner = Store.cars.firstOrNull { it.address == nav.car }
    val car = owner?.parked
    Page(
        title = tr(R.string.where_car),
        onBack = { nav.back() },
        actions = {
            if (car != null) {
                TextButton(
                    onClick = {
                        Store.updateParked(nav.car, null)
                        nav.screen = Screen.RULES
                    }
                ) { Text(tr(R.string.forget)) }
            }
        },
    ) { padding ->
        if (car == null) {
            Hint(tr(R.string.spot_not_saved), Modifier.padding(padding).padding(16.dp))
            return@Page
        }
        val spot = Spot(car.lat, car.lon)
        var me by remember { mutableStateOf<Spot?>(null) }
        var away by remember { mutableStateOf<Int?>(null) }
        var look by remember(car) { mutableStateOf(Look(spot, 16.5)) }
        LifecycleResumeEffect(car) {
            val stop = Locations.follow(context) { fix ->
                val here = Spot(fix.latitude, fix.longitude)
                val meters = FloatArray(1)
                Location.distanceBetween(here.lat, here.lon, spot.lat, spot.lon, meters)
                me = here
                away = meters[0].roundToInt()
                // Один раз показуємо і машину, і себе. Далеко від машини лишаємо на карті тільки її.
                if (look.other == null && meters[0] < BOTH_METERS) look = Look(spot, 16.5, here)
            }
            onPauseOrDispose { stop() }
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            MapCanvas(look, spot, car.accuracy.coerceAtLeast(5), Modifier.fillMaxWidth().weight(1f), me = me, parking = true)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LocationAccess(nav)
                Text(owner.name, style = MaterialTheme.typography.titleMedium)
                away?.takeIf { it >= NEAR_METERS }?.let { Text(tr(R.string.to_car, distanceText(it)), style = MaterialTheme.typography.bodyLarge) }
                if (owner.outdated) Text(tr(R.string.parked_outdated), color = MaterialTheme.colorScheme.error)
                Hint(tr(R.string.parked_detail, dateTimeText(car.time), distanceText(car.accuracy)))
                if (car.accuracy > RuleLogic.ROUGH_METERS) {
                    Hint(tr(R.string.parked_rough))
                }
                val at = "${car.lat},${car.lon}"
                fun show(uri: String) = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                }.isSuccess
                fun showPlace() {
                    if (!show("geo:$at?q=$at(${Uri.encode(owner.name)})")) {
                        Toast.makeText(context, tr(R.string.no_maps), Toast.LENGTH_LONG).show()
                    }
                }
                Button(
                    onClick = {
                        // Google Maps, а без них браузер. Поруч ідемо пішки, далеко хай вирішують карти.
                        val walk = if ((away ?: 0) < WALK_METERS) "&travelmode=walking" else ""
                        if (!show("https://www.google.com/maps/dir/?api=1&destination=$at$walk")) showPlace()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr(R.string.route_to_car)) }
                TextButton(onClick = { showPlace() }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(R.string.open_in_maps))
                }
            }
        }
    }
}
