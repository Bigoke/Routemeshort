package za.co.houtenhuiz.routemeshort.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*
import java.util.Locale

private fun f(d: Double) = String.format(Locale.US, "%.4f", d)

/** Hourly forecast of Open-Meteo. Free for non-commercial use, no key. */
class WeatherService {
    private val cache = HashMap<String, Pair<Long, Forecast>>()
    private fun key(p: LatLng) = String.format(Locale.US, "%.1f,%.1f", p.lat, p.lng)

    /** One forecast for each point, in the same order; null where none is available. */
    suspend fun forecasts(points: List<LatLng>): List<Forecast?> {
        val now = System.currentTimeMillis()
        val need = points.distinctBy { key(it) }.filter { p -> cache[key(p)]?.let { now - it.first > 30 * 60_000 } != false }
        for (part in need.chunked(40)) try {
            val json = Http.get("https://api.open-meteo.com/v1/forecast?latitude=${part.joinToString(",") { f(it.lat) }}&longitude=${part.joinToString(",") { f(it.lng) }}" +
                "&hourly=temperature_2m,precipitation,precipitation_probability,weather_code,wind_gusts_10m,visibility&timeformat=unixtime&forecast_days=8")
            parse(json).forEachIndexed { i, h -> cache[key(part[i])] = now to Forecast(part[i], h) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Weather", "$e") }
        return points.map { cache[key(it)]?.second }
    }

    companion object {
        fun parse(json: String): List<List<Hour>> {
            val a = if (json.trimStart().startsWith("[")) JSONArray(json) else JSONArray().put(JSONObject(json))
            return (0 until a.length()).map { i ->
                val h = a.getJSONObject(i).getJSONObject("hourly"); val t = h.getJSONArray("time")
                fun d(n: String, k: Int) = h.optJSONArray(n)?.let { if (it.isNull(k)) null else it.getDouble(k) }
                (0 until t.length()).mapNotNull { k ->
                    Hour(t.getLong(k), d("temperature_2m", k) ?: return@mapNotNull null, d("precipitation", k) ?: 0.0, d("precipitation_probability", k)?.toInt() ?: 0, d("weather_code", k)?.toInt() ?: 0, d("wind_gusts_10m", k) ?: 0.0, d("visibility", k))
                }
            }
        }
    }
}

enum class Kind(val label: String, val filters: List<String>, val tags: List<String>) {

    FUEL("Fuel", "[amenity=fuel]", listOf("amenity:fuel")),
    FOOD("Food", "[amenity~\"^(restaurant|fast_food|cafe)$\"]", listOf("amenity:restaurant", "amenity:fast_food", "amenity:cafe")),
    SHOPS("Shops", "[shop~\"^(supermarket|convenience|mall|department_store|bakery|butcher|hardware|doityourself|general|clothes)$\"]", listOf("shop:supermarket", "shop:convenience", "shop:mall", "shop:hardware", "shop:bakery", "shop:butcher")),
    SLEEP("Sleep", "[tourism~\"^(hotel|guest_house|motel|hostel|chalet|apartment|camp_site)$\"]", listOf("tourism:hotel", "tourism:guest_house", "tourism:motel", "tourism:hostel", "tourism:chalet")),
    CASH("Cash", "[amenity~\"^(atm|bank)$\"]", listOf("amenity:atm", "amenity:bank")),
    FUN("Things to do", listOf("[tourism~\"^(attraction|museum|gallery|zoo|theme_park|viewpoint|aquarium)$\"]", "[amenity~\"^(cinema|theatre|arts_centre|casino)$\"]", "[leisure~\"^(water_park|amusement_arcade|bowling_alley|nature_reserve|miniature_golf)$\"][name]", "[historic~\"^(castle|monument|ruins|fort|archaeological_site)$\"][name]"),
        listOf("tourism:attraction", "tourism:museum", "tourism:gallery", "tourism:zoo", "tourism:theme_park", "tourism:viewpoint", "amenity:cinema", "amenity:theatre", "historic:castle", "historic:monument")),
    TRANSIT("Transport", listOf("[railway~\"^(station|halt)$\"]", "[aeroway=aerodrome][iata]", "[amenity~\"^(bus_station|ferry_terminal|taxi)$\"]", "[highway=bus_stop][name]", "[railway=tram_stop]"),
        listOf("railway:station", "railway:halt", "aeroway:aerodrome", "amenity:bus_station", "amenity:ferry_terminal", "highway:bus_stop", "railway:tram_stop")),
    WINE("Wine farms", listOf("[craft=winery]", "[tourism=wine_cellar]", "[amenity=winery]"), listOf("craft:winery", "tourism:wine_cellar")),
    HELP("Help", "[amenity~\"^(hospital|clinic|doctors|pharmacy|police)$\"]", listOf("amenity:hospital", "amenity:clinic", "amenity:doctors", "amenity:pharmacy", "amenity:police")),;

    constructor(label: String, filter: String, tags: List<String>) : this(label, listOf(filter), tags)
    val filter get() = filters.first()
}

data class Spot(val name: String, val type: String, val address: String, val phone: String, val hours: String, val web: String, val pos: LatLng, val meters: Double)

/** Fuel, food, shops and places to sleep, from OpenStreetMap through the Overpass servers. */
object Nearby {
    private val servers = listOf("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
    private var best = 0
    private val cache = HashMap<String, List<Spot>>()

    /** A fast first list from Photon: names, places and distances, without opening hours or phone numbers. */
    suspend fun quick(kind: Kind, at: LatLng): List<Spot> =
        photon(JSONObject(Http.get("https://photon.komoot.io/reverse?lat=${f(at.lat)}&lon=${f(at.lng)}&radius=50&limit=40&lang=en" + kind.tags.joinToString("") { "&osm_tag=$it" }, fast = true)), at)

    fun photon(o: JSONObject, at: LatLng): List<Spot> {
        val a = o.getJSONArray("features")
        return (0 until a.length()).map { i ->
            val x = a.getJSONObject(i); val p = x.getJSONObject("properties"); val c = x.getJSONObject("geometry").getJSONArray("coordinates")
            fun s(k: String) = p.optString(k).takeIf { !it.contains(Regex("Ward \\d")) }.orEmpty()
            val type = s("osm_value").replace('_', ' ').replaceFirstChar { it.uppercase() }; val pos = LatLng(c.getDouble(1), c.getDouble(0))
            Spot(s("name").ifBlank { type }, type, listOf(listOf(s("housenumber"), s("street")).filter { it.isNotBlank() }.joinToString(" "), s("district"), s("city")).filter { it.isNotBlank() }.joinToString(", "), "", "", "", pos, Geo.distance(at, pos))
        }.sortedBy { it.meters }
    }

    /** Looks close by first and further out when a small town has little. */
    suspend fun find(kind: Kind, at: LatLng): List<Spot> {
        val key = "${kind.name} ${String.format(Locale.US, "%.2f,%.2f", at.lat, at.lng)}"
        cache[key]?.let { l -> return l.map { it.copy(meters = Geo.distance(at, it.pos)) }.sortedBy { it.meters } }
        var found = emptyList<Spot>()
        for (r in listOf(4_000, 15_000, 50_000)) { found = ask(kind, at, r); if (found.size >= 5) break }
        cache[key] = found
        return found
    }

    private suspend fun ask(kind: Kind, at: LatLng, radius: Int): List<Spot> {
        val q = "[out:json][timeout:20];(" + kind.filters.joinToString("") { "nwr(around:$radius,${f(at.lat)},${f(at.lng)})$it;" } + ");out center tags 150;"
        var last: Exception? = null
        for (i in servers.indices) {
            val k = (best + i) % servers.size
            try {
                val o = JSONObject(Http.form(servers[k], "data", q))
                if (o.optString("remark").contains("error")) throw java.io.IOException(o.optString("remark"))
                best = k
                return parse(o, at)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { last = e; android.util.Log.w("Nearby", "${servers[k]}: $e") }
        }
        throw last ?: SearchFailed()
    }

    fun parse(o: JSONObject, at: LatLng): List<Spot> {
        val a = o.getJSONArray("elements")
        return (0 until a.length()).mapNotNull { i ->
            val e = a.getJSONObject(i); val t = e.optJSONObject("tags") ?: return@mapNotNull null
            val c = e.optJSONObject("center") ?: e
            if (!c.has("lat")) return@mapNotNull null
            fun s(vararg k: String) = k.firstNotNullOfOrNull { t.optString(it).takeIf { v -> v.isNotBlank() } }.orEmpty()
            val type = s("aeroway", "railway", "amenity", "shop", "tourism", "historic", "leisure", "highway", "craft").replace("aerodrome", "airport").replace("bus stop", "Bus stop").replace("halt", "station").replace('_', ' ').replaceFirstChar { it.uppercase() }
            val p = LatLng(c.getDouble("lat"), c.getDouble("lon"))
            Spot(s("name", "brand", "operator").ifBlank { type }, type, listOf(listOf(s("addr:housenumber"), s("addr:street")).filter { it.isNotBlank() }.joinToString(" "), s("addr:suburb"), s("addr:city")).filter { it.isNotBlank() }.joinToString(", "),
                s("phone", "contact:phone", "contact:mobile").substringBefore(';'), s("opening_hours"), s("website", "contact:website"), p, Geo.distance(at, p))
        }.sortedBy { it.meters }.fold(ArrayList()) { l, x -> if (l.none { it.name == x.name && Geo.distance(it.pos, x.pos) < 120 }) l += x; l }
    }
}
