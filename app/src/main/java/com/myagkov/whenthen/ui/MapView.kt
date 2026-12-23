package com.myagkov.whenthen.ui

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Карта OpenStreetMap через безкоштовний OpenFreeMap: без ключа й акаунта. */
private const val STYLE = "https://tiles.openfreemap.org/styles/liberty"

data class Spot(val lat: Double, val lon: Double)

/** Куди перевести камеру. Нове значення – новий рух. */
data class Look(val spot: Spot, val zoom: Double)

@Composable
fun MapCanvas(
    look: Look,
    point: Spot?,
    radius: Int,
    modifier: Modifier = Modifier,
    onTap: ((Spot) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tap by rememberUpdatedState(onTap)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        view.getMapAsync { ready ->
            ready.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(look.spot.lat, look.spot.lon), look.zoom))
            ready.addOnMapClickListener { at ->
                tap?.invoke(Spot(at.latitude, at.longitude))
                true
            }
            ready.setStyle(Style.Builder().fromUri(STYLE)) { loaded ->
                val blue = Color.rgb(0, 101, 142)
                loaded.addSource(GeoJsonSource("zone", GeoJsonOptions().withTolerance(0f)))
                loaded.addSource(GeoJsonSource("point"))
                loaded.addLayer(
                    FillLayer("zone-fill", "zone")
                        .withProperties(PropertyFactory.fillColor(blue), PropertyFactory.fillOpacity(0.2f))
                )
                loaded.addLayer(
                    LineLayer("zone-line", "zone")
                        .withProperties(PropertyFactory.lineColor(blue), PropertyFactory.lineWidth(2f))
                )
                loaded.addLayer(
                    CircleLayer("point-dot", "point").withProperties(
                        PropertyFactory.circleColor(blue),
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleStrokeColor(Color.WHITE),
                        PropertyFactory.circleStrokeWidth(3f),
                    )
                )
                style = loaded
            }
            map = ready
        }
        onDispose {
            lifecycle.removeObserver(observer)
            map = null
            style = null
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }

    LaunchedEffect(map, look) {
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(look.spot.lat, look.spot.lon), look.zoom))
    }
    LaunchedEffect(style, point, radius) {
        val ready = style ?: return@LaunchedEffect
        val at = point ?: return@LaunchedEffect
        ready.getSourceAs<GeoJsonSource>("point")?.setGeoJson(Point.fromLngLat(at.lon, at.lat))
        ready.getSourceAs<GeoJsonSource>("zone")?.setGeoJson(circle(at, radius))
    }

    AndroidView(factory = { view }, modifier = modifier)
}

private fun circle(center: Spot, meters: Int): Polygon {
    val dLat = meters / 111_320.0
    val dLon = dLat / cos(center.lat * PI / 180)
    val ring = (0..64).map { step ->
        val angle = 2 * PI * (step % 64) / 64
        Point.fromLngLat(center.lon + dLon * cos(angle), center.lat + dLat * sin(angle))
    }
    return Polygon.fromLngLats(listOf(ring))
}
