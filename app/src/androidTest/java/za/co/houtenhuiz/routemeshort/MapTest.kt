package za.co.houtenhuiz.routemeshort

import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.*
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

class MapTest {
    @get:Rule val rule = ActivityScenarioRule(ComponentActivity::class.java)
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    @Test fun maps() {
        sh("mkdir -p /data/local/tmp/shots")
        for ((name, texture, style) in listOf(Triple("texture", true, "liberty"), Triple("surface", false, "liberty"), Triple("positron", true, "positron"))) {
            var v: MapView? = null
            rule.scenario.onActivity { a ->
                MapLibre.getInstance(a)
                v = MapView(a, MapLibreMapOptions.createFromAttributes(a).textureMode(texture)).apply { onCreate(Bundle()); onStart(); onResume() }
                a.setContentView(FrameLayout(a).apply { addView(v) })
                v!!.getMapAsync { m ->
                    m.cameraPosition = CameraPosition.Builder().target(LatLng(-29.117, 26.223)).zoom(14.0).build()
                    m.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/$style")) { s ->
                        s.addSource(GeoJsonSource("x", Point.fromLngLat(26.223, -29.117)))
                        s.addLayer(SymbolLayer("x", "x").withProperties(textField("HELLO 123"), textSize(30f), textFont(arrayOf("Noto Sans Regular")), textAllowOverlap(true)))
                        println("MAP $name style loaded")
                    }
                }
            }
            Thread.sleep(20000); sh("screencap -p /data/local/tmp/shots/map-$name.png")
            rule.scenario.onActivity { v!!.onPause(); v!!.onStop(); v!!.onDestroy() }
        }
    }
}
