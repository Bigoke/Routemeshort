package za.co.houtenhuiz.routemeshort.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*
import java.util.Locale

class Table(val seconds: Array<FloatArray>, val meters: Array<FloatArray>, val estimated: Boolean, val unreachable: Set<Int>)

interface Router {
    val name: String
    suspend fun table(points: List<LatLng>, walking: Boolean, progress: (Float) -> Unit): Pair<Array<FloatArray>, Array<FloatArray>>
    suspend fun route(points: List<LatLng>, walking: Boolean): List<RouteLeg>
}

private fun n(d: Double) = String.format(Locale.US, "%.6f", d)
private fun cell(a: JSONArray, i: Int) = if (a.isNull(i)) Float.NaN else a.getDouble(i).toFloat()

/** The free OpenStreetMap routing servers of FOSSGIS. No key needed; at most one request per second. */
object OsrmRouter : Router {
    override val name = "OpenStreetMap routing (FOSSGIS)"
    private val pace = Pace(1100)
    private const val BLOCK = 45
    private fun base(walking: Boolean) = "https://routing.openstreetmap.de/" + if (walking) "routed-foot" else "routed-car"
    private fun coords(p: List<LatLng>) = p.joinToString(";") { "${n(it.lng)},${n(it.lat)}" }

    override suspend fun table(points: List<LatLng>, walking: Boolean, progress: (Float) -> Unit): Pair<Array<FloatArray>, Array<FloatArray>> {
        val size = points.size
        val sec = Array(size) { FloatArray(size) }; val met = Array(size) { FloatArray(size) }
        val blocks = if (size <= 2 * BLOCK) listOf(points.indices.toList()) else points.indices.chunked(BLOCK)
        var done = 0
        for (a in blocks) for (b in blocks) {
            val same = a === b
            val list = if (same) a else a + b
            val src = a.indices; val dst = if (same) a.indices else a.size until a.size + b.size
            pace.await()
            val o = JSONObject(Http.get("${base(walking)}/table/v1/driving/${coords(list.map { points[it] })}?annotations=duration,distance" +
                if (same) "" else "&sources=${src.joinToString(";")}&destinations=${dst.joinToString(";")}"))
            val d = o.getJSONArray("durations"); val m = o.optJSONArray("distances")
            for (i in a.indices) for (j in b.indices) {
                sec[a[i]][b[j]] = cell(d.getJSONArray(i), j)
                met[a[i]][b[j]] = m?.let { cell(it.getJSONArray(i), j) } ?: Float.NaN
            }
            progress(++done / (blocks.size * blocks.size).toFloat())
        }
        return sec to met
    }

    override suspend fun route(points: List<LatLng>, walking: Boolean): List<RouteLeg> = chunkRoute(points, 40) { part ->
        pace.await()
        parse(Http.get("${base(walking)}/route/v1/driving/${coords(part)}?overview=false&steps=true&geometries=polyline"))
    }

    fun parse(json: String): List<RouteLeg> {
        val legs = JSONObject(json).getJSONArray("routes").getJSONObject(0).getJSONArray("legs")
        return (0 until legs.length()).map { li ->
            val l = legs.getJSONObject(li); val arr = l.getJSONArray("steps")
            val pts = ArrayList<LatLng>(); val steps = ArrayList<Step>()
            for (si in 0 until arr.length()) {
                val s = arr.getJSONObject(si); val g = Geo.decode(s.getString("geometry"))
                val from = if (pts.isNotEmpty() && g.isNotEmpty() && pts.last() == g[0]) 1 else 0
                val at = if (from == 1) pts.size - 1 else pts.size
                for (k in from until g.size) pts += g[k]
                val m = s.getJSONObject("maneuver")
                steps += Step(
                    turn(m.optString("type"), m.optString("modifier")), s.optString("name"), m.optInt("exit"),
                    at, s.getDouble("distance"), s.getDouble("duration"),
                )
            }
            RouteLeg(pts, steps, l.getDouble("distance"), l.getDouble("duration"))
        }
    }

    private fun turn(type: String, mod: String): Turn = when (type) {
        "depart" -> Turn.DEPART
        "arrive" -> Turn.ARRIVE
        "roundabout", "rotary" -> Turn.ROUNDABOUT
        "new name", "notification", "exit roundabout", "exit rotary" -> Turn.STRAIGHT
        else -> when (mod) {
            "left" -> Turn.LEFT; "right" -> Turn.RIGHT; "slight left" -> Turn.SLIGHT_LEFT; "slight right" -> Turn.SLIGHT_RIGHT
            "sharp left" -> Turn.SHARP_LEFT; "sharp right" -> Turn.SHARP_RIGHT; "uturn" -> Turn.UTURN
            else -> Turn.STRAIGHT
        }
    }
}

/** openrouteservice, used when the user has added a free key. */
class OrsRouter(private val key: String) : Router {
    override val name = "openrouteservice"
    private val base = "https://api.heigit.org/openrouteservice/v2"
    private fun profile(walking: Boolean) = if (walking) "foot-walking" else "driving-car"
    private fun xy(p: List<LatLng>) = JSONArray().also { a -> p.forEach { a.put(JSONArray().put(it.lng).put(it.lat)) } }

    override suspend fun table(points: List<LatLng>, walking: Boolean, progress: (Float) -> Unit): Pair<Array<FloatArray>, Array<FloatArray>> {
        val size = points.size
        val sec = Array(size) { FloatArray(size) }; val met = Array(size) { FloatArray(size) }
        val rows = points.indices.chunked((3400 / size).coerceAtLeast(1))
        rows.forEachIndexed { k, src ->
            if (rows.size > 35) pace.await()
            val body = JSONObject().put("locations", xy(points)).put("metrics", JSONArray(listOf("duration", "distance")))
                .put("sources", JSONArray(src.map { it.toString() })).toString()
            val o = JSONObject(Http.post("$base/matrix/${profile(walking)}", body, key))
            val d = o.getJSONArray("durations"); val m = o.getJSONArray("distances")
            src.forEachIndexed { i, a -> for (b in 0 until size) { sec[a][b] = cell(d.getJSONArray(i), b); met[a][b] = cell(m.getJSONArray(i), b) } }
            progress((k + 1f) / rows.size)
        }
        return sec to met
    }

    override suspend fun route(points: List<LatLng>, walking: Boolean): List<RouteLeg> = chunkRoute(points, 48) { part ->
        val body = JSONObject().put("coordinates", xy(part)).put("radiuses", JSONArray(part.map { -1 })).toString()
        parse(Http.post("$base/directions/${profile(walking)}/geojson", body, key))
    }

    companion object {
        private val pace = Pace(1600)

        fun parse(json: String): List<RouteLeg> {
            val f = JSONObject(json).getJSONArray("features").getJSONObject(0)
            val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = (0 until c.length()).map { c.getJSONArray(it).let { p -> LatLng(p.getDouble(1), p.getDouble(0)) } }
            val p = f.getJSONObject("properties"); val seg = p.getJSONArray("segments"); val way = p.getJSONArray("way_points")
            return (0 until seg.length()).map { i ->
                val s = seg.getJSONObject(i); val a = way.getInt(i); val b = way.getInt(i + 1); val st = s.getJSONArray("steps")
                RouteLeg(pts.subList(a, b + 1).toList(), (0 until st.length()).map { k ->
                    val x = st.getJSONObject(k)
                    Step(turn(x.optInt("type", 6)), x.optString("name").takeIf { it != "-" } ?: "", x.optInt("exit_number"),
                        x.getJSONArray("way_points").getInt(0) - a, x.getDouble("distance"), x.getDouble("duration"))
                }, s.optDouble("distance", 0.0), s.optDouble("duration", 0.0))
            }
        }

        private fun turn(t: Int) = when (t) {
            0 -> Turn.LEFT; 1 -> Turn.RIGHT; 2 -> Turn.SHARP_LEFT; 3 -> Turn.SHARP_RIGHT; 4, 12 -> Turn.SLIGHT_LEFT; 5, 13 -> Turn.SLIGHT_RIGHT
            7 -> Turn.ROUNDABOUT; 9 -> Turn.UTURN; 10 -> Turn.ARRIVE; 11 -> Turn.DEPART; else -> Turn.STRAIGHT
        }
    }
}

private suspend fun chunkRoute(points: List<LatLng>, size: Int, f: suspend (List<LatLng>) -> List<RouteLeg>): List<RouteLeg> {
    val out = ArrayList<RouteLeg>(); var i = 0
    while (i < points.size - 1) { val e = minOf(i + size, points.size); out += f(points.subList(i, e)); i = e - 1 }
    return out
}

/** Tries each service in turn, and falls back to straight-line estimates when the phone is offline. */
class Routing(private val settings: () -> Settings) {
    private fun routers(): List<Router> = settings().orsKey.trim().let { if (it.isEmpty()) listOf(OsrmRouter) else listOf(OrsRouter(it), OsrmRouter) }

    suspend fun table(points: List<LatLng>, walking: Boolean, progress: (Float) -> Unit): Table {
        for (r in routers()) try {
            val (s, m) = r.table(points, walking, progress)
            val bad = HashSet<Int>()
            for (i in points.indices) {
                val others = points.indices.filter { it != i }
                if (others.isNotEmpty() && others.all { s[i][it].isNaN() || s[it][i].isNaN() }) bad += i
            }
            for (i in points.indices) for (j in points.indices) {
                if (i == j) { s[i][j] = 0f; m[i][j] = 0f }
                if (s[i][j].isNaN()) s[i][j] = Geo.estimateSeconds(points[i], points[j], walking).toFloat() * 2
                if (m[i][j].isNaN()) m[i][j] = Geo.estimateMeters(points[i], points[j]).toFloat()
            }
            return Table(s, m, false, bad)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Routing", "${r.name} table: $e") }
        val s = Array(points.size) { a -> FloatArray(points.size) { b -> Geo.estimateSeconds(points[a], points[b], walking).toFloat() } }
        val m = Array(points.size) { a -> FloatArray(points.size) { b -> Geo.estimateMeters(points[a], points[b]).toFloat() } }
        return Table(s, m, true, emptySet())
    }

    /** One leg per pair of points, or null when no service answered. */
    suspend fun route(points: List<LatLng>, walking: Boolean): List<RouteLeg>? {
        if (points.size < 2) return emptyList()
        for (r in routers()) try {
            val l = r.route(points, walking)
            if (l.size == points.size - 1) return l
        } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Routing", "${r.name} route: $e") }
        return null
    }
}

/** Speed limits from the map, where somebody has recorded them. Uses the public Valhalla server of FOSSGIS. */
object SpeedLimits {
    private val pace = Pace(1100)

    suspend fun of(leg: RouteLeg): List<Limit> {
        val edges = ArrayList<Pair<Double, Int?>>()
        for (part in parts(leg.points)) { pace.await(); edges += parse(Http.post("https://valhalla1.openstreetmap.de/trace_attributes", body(part))) }
        return Limits.along(edges, leg.points.zipWithNext { a, b -> Geo.distance(a, b) }.sum())
    }

    /** The server takes at most 200 km in one go. */
    private fun parts(p: List<LatLng>): List<List<LatLng>> {
        val out = ArrayList<List<LatLng>>(); var from = 0; var m = 0.0
        for (i in 1 until p.size) { m += Geo.distance(p[i - 1], p[i]); if (m > 120_000 || i == p.size - 1) { out += p.subList(from, i + 1); from = i; m = 0.0 } }
        return out
    }

    private fun body(p: List<LatLng>) = JSONObject().put("costing", "auto").put("shape_match", "map_snap")
        .put("shape", JSONArray().also { a -> p.forEach { a.put(JSONObject().put("lat", it.lat).put("lon", it.lng)) } })
        .put("filters", JSONObject().put("action", "include").put("attributes", JSONArray(listOf("edge.length", "edge.speed_limit")))).toString()

    fun parse(json: String): List<Pair<Double, Int?>> = JSONObject(json).getJSONArray("edges").let { e -> (0 until e.length()).map { i -> e.getJSONObject(i).let { x -> x.optDouble("length", 0.0) * 1000 to x.optInt("speed_limit", 0).takeIf { v -> v > 0 } } } }
}
