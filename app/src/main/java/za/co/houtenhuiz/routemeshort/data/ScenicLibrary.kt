package za.co.houtenhuiz.routemeshort.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*
import java.io.File
import java.util.Locale

/** Reads and writes the routes file (routes/scenic.json in the repository). */
object ScenicJson {
    fun read(text: String): ScenicBook {
        val o = JSONObject(text)
        val a = o.getJSONArray("routes")
        val routes = (0 until a.length()).mapNotNull { i -> runCatching { route(a.getJSONObject(i)) }.getOrNull() }
        return ScenicBook(o.getInt("version"), o.optString("updated"), routes)
    }

    private fun route(r: JSONObject): Scenic {
        val st = r.getJSONArray("stops")
        val stops = (0 until st.length()).map { j ->
            val s = st.getJSONObject(j)
            ScenicStop(s.getString("name"), LatLng(s.getDouble("lat"), s.getDouble("lng")), s.optInt("visit", 30), s.optBoolean("night"), s.optBoolean("pass"), s.optBoolean("wine"),
                s.optString("note"), s.optString("note_af"))
        }
        require(stops.size >= 2)
        return Scenic(r.getString("id"), r.getString("name"), r.optString("region"), runCatching { ScenicKind.valueOf(r.optString("kind")) }.getOrDefault(ScenicKind.SCENIC),
            r.optInt("days", 1).coerceIn(1, 14), r.optString("about"), r.optString("about_af"), r.optString("season"), r.optString("season_af"), stops)
    }

    /** One of the user's routes written as an entry for the routes file, ready to paste in. */
    fun export(t: Trip, region: String = "", wine: Boolean = false): String {
        val days = t.days()
        fun f(d: Double) = String.format(Locale.US, "%.4f", d).toDouble()
        val stops = JSONArray()
        days.forEachIndexed { k, day ->
            val list = t.stopsOn(day).filter { it.active }
            list.forEachIndexed { i, s ->
                stops.put(JSONObject().put("name", s.name).put("lat", f(s.pos.lat)).put("lng", f(s.pos.lng)).put("visit", s.visitMin.coerceIn(0, 600))
                    .apply { if (i == list.lastIndex && k < days.lastIndex) put("night", true); if (s.visitMin == 0) put("pass", true); if (wine) put("wine", true) }
                    .put("note", s.note).put("note_af", ""))
            }
        }
        val id = t.name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "route" }
        return JSONObject().put("id", id).put("name", t.name).put("region", region).put("kind", if (wine) "WINE" else "SCENIC").put("days", days.size.coerceIn(1, 14))
            .put("about", "").put("about_af", "").put("season", "").put("season_af", "").put("stops", stops).toString(2)
    }
}

/** The ready-made routes: shipped inside the app, and kept up to date from the routes file on GitHub. */
object ScenicLibrary {
    const val URL = "https://raw.githubusercontent.com/Bigoke/Routemeshort/main/routes/scenic.json"
    private const val WEEK = 7L * 24 * 3600 * 1000
    private val _book = MutableStateFlow<ScenicBook?>(null)
    val book: StateFlow<ScenicBook?> = _book

    private fun saved(c: Context) = File(c.filesDir, "scenic.json")
    private fun prefs(c: Context) = c.getSharedPreferences("scenic", Context.MODE_PRIVATE)

    /** The newest of the copy in the app and the last one downloaded. */
    fun load(c: Context): ScenicBook {
        _book.value?.let { return it }
        val inApp = runCatching { ScenicJson.read(c.assets.open("scenic.json").bufferedReader().use { it.readText() }) }.getOrNull()
        val kept = runCatching { ScenicJson.read(saved(c).readText()) }.getOrNull()
        val b = listOfNotNull(inApp, kept).maxByOrNull { it.version } ?: ScenicBook(0, "", emptyList())
        _book.value = b
        return b
    }

    /** Looks for a newer routes file, at most once a week unless [now]. Returns true when the routes changed. */
    suspend fun refresh(c: Context, now: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val have = load(c)
        val p = prefs(c)
        if (!now && System.currentTimeMillis() - p.getLong("checked", 0) < WEEK) return@withContext false
        try {
            val text = Http.get(URL)
            val b = ScenicJson.read(text)
            p.edit().putLong("checked", System.currentTimeMillis()).apply()
            if (b.version > have.version && b.routes.isNotEmpty()) { saved(c).writeText(text); _book.value = b; true } else false
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            android.util.Log.w("Scenic", "routes file: $e"); if (now) throw e; false
        }
    }
}
