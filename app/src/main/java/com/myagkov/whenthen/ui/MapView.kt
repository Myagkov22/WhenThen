package com.myagkov.whenthen.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myagkov.whenthen.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Карта OpenStreetMap через безкоштовний OpenFreeMap: без ключа й акаунта. */
private const val STYLE = "https://tiles.openfreemap.org/styles/liberty"

data class Spot(val lat: Double, val lon: Double)

/** Куди перевести камеру. Нове значення – новий рух. Якщо є [other], показуємо обидві точки. */
data class Look(val spot: Spot, val zoom: Double, val other: Spot? = null)

private val BLUE = Color.rgb(0, 101, 142)
private val ME = Color.rgb(26, 115, 232)

@Composable
fun MapCanvas(
    look: Look,
    point: Spot?,
    radius: Int,
    modifier: Modifier = Modifier,
    /** Де людина зараз. Тоді [point] – машина, і вона позначена знаком «P». */
    me: Spot? = null,
    parking: Boolean = false,
    onTap: ((Spot) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tap by rememberUpdatedState(onTap)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var touched by remember { mutableStateOf(false) }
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
            ready.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) touched = true
            }
            ready.addOnMapClickListener { at ->
                tap?.invoke(Spot(at.latitude, at.longitude))
                true
            }
            ready.setStyle(Style.Builder().fromUri(STYLE)) { loaded ->
                loaded.addSource(GeoJsonSource("zone", GeoJsonOptions().withTolerance(0f)))
                loaded.addSource(GeoJsonSource("point"))
                loaded.addLayer(
                    FillLayer("zone-fill", "zone")
                        .withProperties(PropertyFactory.fillColor(BLUE), PropertyFactory.fillOpacity(0.2f))
                )
                loaded.addLayer(
                    LineLayer("zone-line", "zone")
                        .withProperties(PropertyFactory.lineColor(BLUE), PropertyFactory.lineWidth(2f))
                )
                loaded.addSource(GeoJsonSource("me"))
                if (parking) {
                    // Просто «parking» уже є серед значків самої карти.
                    loaded.addImage("whenthen-parking", parkingSign(context))
                    loaded.addLayer(
                        SymbolLayer("point-sign", "point").withProperties(
                            PropertyFactory.iconImage("whenthen-parking"),
                            PropertyFactory.iconAllowOverlap(true),
                            PropertyFactory.iconIgnorePlacement(true),
                        )
                    )
                } else {
                    loaded.addLayer(dot("point", BLUE))
                }
                loaded.addLayer(dot("me", ME))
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
        val ready = map ?: return@LaunchedEffect
        val other = look.other
        if (other == null) {
            ready.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(look.spot.lat, look.spot.lon), look.zoom))
        } else if (!touched) {
            // Карту вже рухали самі – не відбираємо її.
            val bounds = LatLngBounds.Builder()
                .include(LatLng(look.spot.lat, look.spot.lon)).include(LatLng(other.lat, other.lon)).build()
            val edge = (56 * context.resources.displayMetrics.density).toInt()
            val camera = ready.getCameraForLatLngBounds(bounds, intArrayOf(edge, edge, edge, edge))
                ?: return@LaunchedEffect
            val center = camera.target ?: return@LaunchedEffect
            // Коли людина біля самої машини, без межі карта наблизилася б упритул.
            ready.animateCamera(CameraUpdateFactory.newLatLngZoom(center, camera.zoom.coerceAtMost(look.zoom)))
        }
    }
    LaunchedEffect(style, point, radius) {
        val ready = style ?: return@LaunchedEffect
        val at = point ?: return@LaunchedEffect
        ready.getSourceAs<GeoJsonSource>("point")?.setGeoJson(Point.fromLngLat(at.lon, at.lat))
        ready.getSourceAs<GeoJsonSource>("zone")?.setGeoJson(circle(at, radius))
    }

    LaunchedEffect(style, me) {
        val at = me ?: return@LaunchedEffect
        style?.getSourceAs<GeoJsonSource>("me")?.setGeoJson(Point.fromLngLat(at.lon, at.lat))
    }

    AndroidView(factory = { view }, modifier = modifier)
}

private fun dot(source: String, color: Int) = CircleLayer("$source-dot", source).withProperties(
    PropertyFactory.circleColor(color),
    PropertyFactory.circleRadius(8f),
    PropertyFactory.circleStrokeColor(Color.WHITE),
    PropertyFactory.circleStrokeWidth(3f),
)

/** Той самий знак «P», що й на головному екрані, на білому тлі. */
private fun parkingSign(context: Context): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (34 * density).toInt()
    val inset = (2 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), 8 * density, 8 * density, white)
    ContextCompat.getDrawable(context, R.drawable.ic_parking_saved)!!.mutate().apply {
        setTint(BLUE)
        setBounds(inset, inset, size - inset, size - inset)
        draw(canvas)
    }
    return bitmap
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
