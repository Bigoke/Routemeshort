package za.co.houtenhuiz.routemeshort

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import java.net.URLEncoder

/** A handful of requests to the real services. Only runs when LIVE=1. */
class LiveTest {
    private val pts = listOf(LatLng(-29.1170, 26.2230), LatLng(-29.1080, 26.1890), LatLng(-29.0940, 26.2300), LatLng(-29.1500, 26.2100))

    @Test fun routingWorks() { runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        for (walk in listOf(false, true)) {
            val (s, m) = OsrmRouter.table(pts, walk) {}
            println("LIVE table walk=$walk ${s.map { it.toList() }} ${m[0].toList()}")
            assertTrue(s[0][1] > 60 && m[0][1] > 1000)
            val legs = OsrmRouter.route(pts, walk)
            assertEquals(3, legs.size)
            legs.forEach { l -> println("LIVE leg ${l.meters} m ${l.seconds} s: " + l.steps.joinToString { "${it.turn}${if (it.exit > 0) "#${it.exit}" else ""} ${it.street} ${it.meters.toInt()}" }) }
            // Follow the whole first leg through the navigation engine
            val l = legs[0]; val e = NavEngine(l, walk); var t = 0L; val alerts = ArrayList<String>(); var arrived = false
            for (i in 1 until l.points.size) for (k in 0..4) {
                val a = l.points[i - 1]; val b = l.points[i]
                val p = e.update(LatLng(a.lat + (b.lat - a.lat) * k / 5, a.lng + (b.lng - a.lng) * k / 5), 6.0, if (walk) 1.3 else 13.0, t); t += 1000
                assertFalse(p.offRoute); p.alerts.forEach { alerts += "$it ${p.turn}" }; arrived = arrived || p.arrived
            }
            println("LIVE alerts $alerts"); assertTrue(arrived)
        }
    } }

    @Test fun searchWorks() { runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        for (q in listOf("Loch Logan Waterfront", "Nelson Mandela Drive Bloemfontein", "12 Church Street Bloemfontein", "Universitas Hospital", "President Brand Street")) {
            val url = "https://photon.komoot.io/api/?limit=8&lang=en&q=" + URLEncoder.encode(q, "UTF-8") + "&lat=-29.1170&lon=26.2230&bbox=16.3,-35.0,33.0,-22.0"
            val hits = Geocoding.parse(Http.get(url), PlaceParser.houseNumber(q), true)
            println("LIVE $q -> " + hits.take(4).joinToString(" | ") { "${it.name}, ${it.address}${if (it.approx) " (approx)" else ""}" })
            assertTrue(q, hits.isNotEmpty()); Thread.sleep(500)
        }
    } }

    @Test fun weatherAndPlacesWork() { runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        val f = WeatherService.parse(Http.get("https://api.open-meteo.com/v1/forecast?latitude=-29.1170,-33.9200&longitude=26.2230,18.4200&hourly=temperature_2m,precipitation,precipitation_probability,weather_code,wind_gusts_10m,visibility&timeformat=unixtime&forecast_days=8"))
        println("LIVE weather ${f.size} places, ${f[0].size} hours, first ${f[0][12]}"); assertEquals(2, f.size); assertTrue(f[0].size >= 168)
        runCatching { val leg = OsrmRouter.route(listOf(pts[0], LatLng(-29.0964, 26.2980)), false).first(); val l = SpeedLimits.of(leg); println("LIVE limits ${leg.meters.toInt()} m: ${l.map { "${it.from.toInt()}-${it.to.toInt()}=${it.kmh}" }}") }.onFailure { println("LIVE limits $it") }
        for (k in Kind.entries) { val l = Nearby.quick(k, if (k == Kind.WINE) za.co.houtenhuiz.routemeshort.core.LatLng(-33.9346, 18.8610) else pts[0]); println("LIVE quick ${k.label} ${l.size}: ${l.take(4).map { it.name + " (" + it.type + ") " + it.meters.toInt() }}"); assertTrue(l.isNotEmpty()); Thread.sleep(700) }
        val q = "[out:json][timeout:20];nwr(around:4000,-29.1170,26.2230)${Kind.FUEL.filter};out center tags 20;"
        val o = runCatching { Nearby.parse(org.json.JSONObject(Http.form("https://overpass-api.de/api/interpreter", "data", q)), pts[0]) }
        println("LIVE fuel ${o.getOrNull()?.take(5)?.map { it.name + " " + it.meters.toInt() } ?: o.exceptionOrNull()}")
    } }
}
