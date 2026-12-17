package za.co.houtenhuiz.routemeshort.ui

import android.graphics.Color as AColor
import android.os.Bundle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import za.co.houtenhuiz.routemeshort.core.LatLng
import org.maplibre.android.geometry.LatLng as MLatLng

data class Marker(val id: String, val label: String, val pos: LatLng, val color: Int, val text: Int = AColor.WHITE)

private fun pt(p: LatLng) = Point.fromLngLat(p.lng, p.lat)

private fun routeData(l: List<LatLng>) = FeatureCollection.fromFeatures(if (l.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(l.map(::pt)))))
private fun hereData(p: LatLng?) = FeatureCollection.fromFeatures(listOfNotNull(p).map { Feature.fromGeometry(pt(it)) })

@Composable
fun MapPane(
    modifier: Modifier,
    markers: List<Marker> = emptyList(),
    line: List<LatLng> = emptyList(),
    here: LatLng? = null,
    /** Changing this moves the camera so that everything is in view. */
    fit: Any? = null,
    center: LatLng? = null,
    zoom: Double = 15.0,
    padding: Int = 44,
    /** Part of the map that something else covers. */
    topCover: Dp = 0.dp,
    bottomCover: Dp = 0.dp,
    onTap: ((String) -> Unit)? = null,
    onLongPress: ((LatLng) -> Unit)? = null,
    onMove: ((LatLng) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = LocalDark.current
    val route = if (dark) AColor.rgb(92, 201, 160) else AColor.rgb(0, 105, 75)
    val edge = if (dark) AColor.BLACK else AColor.WHITE
    val pad = with(LocalDensity.current) { padding.dp.roundToPx() }
    val top = with(LocalDensity.current) { topCover.roundToPx() }; val low = with(LocalDensity.current) { bottomCover.roundToPx() }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val tap by rememberUpdatedState(onTap); val press by rememberUpdatedState(onLongPress); val moved by rememberUpdatedState(onMove)
    val pins by rememberUpdatedState(markers); val route0 by rememberUpdatedState(line); val here0 by rememberUpdatedState(here)
    /** Goes up whenever the camera moves, so the pins are drawn in their new place. */
    var frame by remember { mutableIntStateOf(0) }
    val view = remember {
        MapLibre.getInstance(context)
        // A texture view can be clipped and animated with the rest of the screen
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(Bundle()) }
    }

    val life = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life, view) {
        val o = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart(); Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause(); Lifecycle.Event.ON_STOP -> view.onStop(); else -> {}
            }
        }
        life.addObserver(o)
        onDispose {
            life.removeObserver(o)
            if (life.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (life.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            map = null; style = null
            view.onDestroy()
        }
    }
    LaunchedEffect(view) {
        view.getMapAsync { m ->
            m.uiSettings.apply { isRotateGesturesEnabled = false; isTiltGesturesEnabled = false; isLogoEnabled = false; isAttributionEnabled = false; isCompassEnabled = false }
            m.cameraPosition = CameraPosition.Builder().target(center?.let { MLatLng(it.lat, it.lng) } ?: MLatLng(-29.0, 25.0)).zoom(if (center != null) zoom else 4.6).build()
            m.addOnMapClickListener { p ->
                val t = m.projection.toScreenLocation(p); val r = 26 * context.resources.displayMetrics.density
                val f = pins.map { it to m.projection.toScreenLocation(MLatLng(it.pos.lat, it.pos.lng)) }.map { (k, o) -> k to kotlin.math.hypot(o.x - t.x, o.y - t.y) }.filter { it.second < r }.minByOrNull { it.second }
                f?.let { tap?.invoke(it.first.id) }; f != null
            }
            m.addOnMapLongClickListener { p -> press?.invoke(LatLng(p.latitude, p.longitude)); press != null }
            m.addOnCameraMoveListener { frame++ }
            m.addOnCameraIdleListener { frame++; m.cameraPosition.target?.let { moved?.invoke(LatLng(it.latitude, it.longitude)) } }
            map = m
        }
    }
    val newest = remember { intArrayOf(0) }
    LaunchedEffect(map, dark) {
        style = null
        val mine = ++newest[0]
        map?.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + if (dark) "fiord" else "liberty")) { s ->
            // A style that was replaced while it was still loading must not be used
            if (mine != newest[0] || map == null) return@setStyle
            s.addSource(GeoJsonSource("route-src", routeData(route0))); s.addSource(GeoJsonSource("here-src", hereData(here0)))
            s.addLayer(LineLayer("route-edge", "route-src").withProperties(lineColor(edge), lineWidth(8.5f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
            s.addLayer(LineLayer("route-line", "route-src").withProperties(lineColor(route), lineWidth(5f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
            s.addLayer(CircleLayer("here", "here-src").withProperties(circleRadius(7f), circleColor(AColor.rgb(38, 110, 246)), circleStrokeWidth(3f), circleStrokeColor(AColor.WHITE)))
            style = s
        }
    }
    // The engine can ignore data that arrives while a style is still settling, so it is sent once more
    LaunchedEffect(style, line) {
        repeat(3) { k ->
            if (k > 0) delay(1200L * k)
            style?.getSourceAs<GeoJsonSource>("route-src")?.setGeoJson(routeData(line)); map?.triggerRepaint()
        }
    }
    LaunchedEffect(style, here) {
        repeat(2) { k ->
            if (k > 0) delay(1200)
            style?.getSourceAs<GeoJsonSource>("here-src")?.setGeoJson(hereData(here)); map?.triggerRepaint()
        }
    }
    LaunchedEffect(map, fit) {
        val m = map ?: return@LaunchedEffect
        if (fit == null) return@LaunchedEffect
        val all = (markers.map { it.pos } + line).ifEmpty { listOfNotNull(here) }.map { MLatLng(it.lat, it.lng) }
        view.post {
            runCatching {
                if (all.distinct().size >= 2) m.animateCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all).build(), pad, pad + top, pad, pad + low), 500)
                else all.firstOrNull()?.let { m.animateCamera(CameraUpdateFactory.newLatLngZoom(it, 13.0), 500) }
            }
        }
    }
    Box(modifier.clipToBounds()) {
        AndroidView({ view }, Modifier.fillMaxSize())
        val text = rememberTextMeasurer()
        Canvas(Modifier.fillMaxSize()) {
            if (frame < 0) return@Canvas
            val m = map ?: return@Canvas
            val rad = 14.dp.toPx()
            // Later stops first, so the next one ends up on top
            for (k in markers.asReversed()) {
                val o = m.projection.toScreenLocation(MLatLng(k.pos.lat, k.pos.lng))
                if (o.x < -rad || o.y < -rad || o.x > size.width + rad || o.y > size.height + rad) continue
                val c = Offset(o.x, o.y)
                drawCircle(Color(edge), rad + 2.dp.toPx(), c); drawCircle(Color(k.color), rad, c)
                val t = text.measure(k.label, TextStyle(fontFamily = Sign, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = if (k.label.length > 2) 12.sp else 16.sp, color = Color(k.text)))
                drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
            }
        }
        Raw(
            "© OpenStreetMap contributors · OpenFreeMap", fontSize = 10.sp, lineHeight = 12.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = bottomCover).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)).padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}
