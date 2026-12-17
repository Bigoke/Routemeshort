package za.co.houtenhuiz.routemeshort.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*
import java.io.File

enum class Voice { OFF, ENGLISH, AFRIKAANS }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Field(val label: String) {
    TIME("Arrive between"), DATE("Date"), PRIORITY("Priority"), LOCK("Place in route"),
    CONTACT("Contact person"), PHONE("Phone"), NOTE("Note"), PHOTO("Photo")
}

data class Settings(
    val orsKey: String = "",
    val basePercent: Int = 10,
    val peakPercent: Int = 30,
    val defaultVisit: Int = 15,
    val voice: Voice = Voice.OFF,
    val sound: Boolean = true,
    val vibrate: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val southAfricaOnly: Boolean = true,
    val phoneLookup: Boolean = true,
    val showStreet: Boolean = false,
    val fields: Set<Field> = emptySet(),
    val customNames: List<String> = emptyList(),
    val home: Place? = null,
)

data class LogEntry(
    val id: String = newId(), val startedAt: Long, val endedAt: Long,
    val from: String, val to: String, val meters: Double, val trip: String, val walking: Boolean = false,
)

data class SavedRoute(val ids: List<String>, val legs: List<RouteLeg>)

/** Everything lives in small JSON files in the app's private storage. */
class Store private constructor(context: Context) {
    private val dir = File(context.filesDir, "data").apply { mkdirs() }
    private val routes = File(context.filesDir, "routes").apply { mkdirs() }
    val photos = File(context.filesDir, "photos").apply { mkdirs() }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _trips = MutableStateFlow(load("trips", Json::trip))
    private val _places = MutableStateFlow(load("places", Json::place))
    private val _log = MutableStateFlow(load("log", Json::log))
    private val _settings = MutableStateFlow(
        runCatching { Json.settings(JSONObject(read("settings")!!)) }.getOrDefault(Settings())
    )
    val trips: StateFlow<List<Trip>> = _trips
    val places: StateFlow<List<Place>> = _places
    val log: StateFlow<List<LogEntry>> = _log
    val settings: StateFlow<Settings> = _settings

    private fun file(n: String) = AtomicFile(File(dir, "$n.json"))
    private fun read(n: String): String? = runCatching { file(n).readFully().decodeToString() }.getOrNull()
    private fun <T> load(n: String, f: (JSONObject) -> T): List<T> =
        read(n)?.let { s -> runCatching { Json.list(JSONArray(s), f) }.getOrNull() } ?: emptyList()

    private fun save(n: String, text: () -> String) {
        io.launch {
            val f = file(n)
            val out = f.startWrite()
            try { out.write(text().encodeToByteArray()); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out) }
        }
    }

    fun trip(id: String) = _trips.value.firstOrNull { it.id == id }

    fun putTrip(t: Trip) {
        _trips.update { l -> if (l.any { it.id == t.id }) l.map { if (it.id == t.id) t else it } else l + t }
        save("trips") { Json.array(_trips.value, Json::trip).toString() }
    }

    fun editTrip(id: String, f: (Trip) -> Trip) {
        _trips.update { l -> l.map { if (it.id == id) f(it) else it } }
        save("trips") { Json.array(_trips.value, Json::trip).toString() }
    }

    fun removeTrip(id: String) {
        _trips.update { l -> l.filter { it.id != id } }
        save("trips") { Json.array(_trips.value, Json::trip).toString() }
        io.launch { routes.listFiles { f -> f.name.startsWith(id) }?.forEach { it.delete() } }
    }

    /** Adds a place to the address book, or updates the one at the same spot. */
    fun remember(p: Place) {
        _places.update { l ->
            val old = l.firstOrNull { it.id == p.id || (Geo.distance(it.pos, p.pos) < 25 && it.name.equals(p.name, true)) }
            if (old == null) l + p
            else l.map {
                if (it.id == old.id) p.copy(
                    id = old.id, uses = old.uses + 1,
                    contact = p.contact.ifBlank { old.contact }, phone = p.phone.ifBlank { old.phone }, note = p.note.ifBlank { old.note },
                ) else it
            }
        }
        savePlaces()
    }

    fun putPlace(p: Place) { _places.update { l -> l.filter { it.id != p.id } + p }; savePlaces() }
    fun removePlace(id: String) { _places.update { l -> l.filter { it.id != id } }; savePlaces() }
    private fun savePlaces() = save("places") { Json.array(_places.value, Json::place).toString() }

    fun addLog(e: LogEntry) { _log.update { it + e }; saveLog() }
    fun removeLog(id: String) { _log.update { l -> l.filter { it.id != id } }; saveLog() }
    private fun saveLog() = save("log") { Json.array(_log.value, Json::log).toString() }

    fun editSettings(f: (Settings) -> Settings) {
        _settings.update(f)
        save("settings") { Json.settings(_settings.value).toString() }
    }

    fun saveRoute(trip: String, day: Long, r: SavedRoute) =
        runCatching { File(routes, "${trip}_$day.json").writeText(Json.route(r.ids, r.legs).toString()) }

    fun route(trip: String, day: Long): SavedRoute? =
        runCatching { Json.route(JSONObject(File(routes, "${trip}_$day.json").readText())) }.getOrNull()

    /** The service key is left out so a shared backup never gives it away. */
    fun backup(): String = JSONObject()
        .put("app", "Route Me Short").put("developer", "Houtenhuiz Development Studio").put("version", 1)
        .put("trips", Json.array(_trips.value, Json::trip)).put("places", Json.array(_places.value, Json::place))
        .put("log", Json.array(_log.value, Json::log)).put("settings", Json.settings(_settings.value.copy(orsKey = "")))
        .toString(1)

    /** Merges a backup into what is already here. Items in the backup win when both have the same one. */
    fun restore(text: String): Int {
        val o = JSONObject(text)
        require(o.optString("app") == "Route Me Short")
        val t = Json.list(o.getJSONArray("trips"), Json::trip)
        val p = Json.list(o.getJSONArray("places"), Json::place)
        val g = Json.list(o.getJSONArray("log"), Json::log)
        val s = o.optJSONObject("settings")?.let { Json.settings(it) }
        _trips.update { l -> l.filter { x -> t.none { it.id == x.id } } + t }
        _places.update { l -> l.filter { x -> p.none { it.id == x.id } } + p }
        _log.update { l -> l.filter { x -> g.none { it.id == x.id } } + g }
        save("trips") { Json.array(_trips.value, Json::trip).toString() }
        savePlaces(); saveLog()
        if (s != null) editSettings { s.copy(orsKey = it.orsKey) }
        return t.size
    }

    companion object {
        @Volatile private var it: Store? = null
        fun get(c: Context): Store = it ?: synchronized(this) { it ?: Store(c.applicationContext).also { s -> it = s } }
    }
}
