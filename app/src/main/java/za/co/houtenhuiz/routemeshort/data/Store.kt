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

enum class Voice { ENGLISH, AFRIKAANS }
enum class Prompt { SOUND, VOICE, BOTH, SILENT }
/** How to let the next client know; the user always presses send. */
enum class Tell { OFF, WHATSAPP, SMS }
enum class AppLang { ENGLISH, AFRIKAANS }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Field(val label: String) {
    TIME("Arrive between"), DATE("Date"), PRIORITY("Priority"), LOCK("Place in route"),
    CONTACT("Contact person"), PHONE("Phone"), EMAIL("Email"), NOTE("Note"),
    BOOKED("Booked time"), LOAD("Weight"), TICKS("Tick list"), PARCELS("Parcels"), SIGN("Signature"), PHOTO("Photo")
}

data class Settings(
    val orsKey: String = "",
    val basePercent: Int = 10,
    val peakPercent: Int = 30,
    val defaultVisit: Int = 15,
    val voice: Voice = Voice.ENGLISH,
    val drivePrompt: Prompt = Prompt.SOUND,
    val walkPrompt: Prompt = Prompt.SOUND,
    val vibrate: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val southAfricaOnly: Boolean = true,
    val phoneLookup: Boolean = true,
    val showStreet: Boolean = true,
    val lang: AppLang = AppLang.ENGLISH,
    val weather: Boolean = true,
    val vehicles: List<Vehicle> = emptyList(),
    val drivers: List<Driver> = emptyList(),
    /** The ones used unless a route says otherwise. */
    val mainVehicle: String? = null,
    val mainDriver: String? = null,
    val business: Business = Business(),
    val tell: Tell = Tell.WHATSAPP,
    val limits: Boolean = true,
    val checkFirst: Boolean = false,
    val detect: Boolean = false,
    val reminded: Set<String> = emptySet(),
    /** The welcome screen has been answered. */
    val welcomed: Boolean = false,
    /** Asked once to let navigation run with the screen off. */
    val askedBattery: Boolean = false,
    val backupFolder: String? = null,
    val lastBackup: Long = 0,
    val fields: Set<Field> = emptySet(),
    val customNames: List<String> = emptyList(),
    val home: Place? = null,
) {
    fun prompt(walking: Boolean) = if (walking) walkPrompt else drivePrompt
    val car get() = vehicles.firstOrNull { it.id == mainVehicle } ?: vehicles.firstOrNull()
    val me get() = drivers.firstOrNull { it.id == mainDriver } ?: drivers.firstOrNull()
    fun car(t: Trip) = if (t.mode == TravelMode.WALK) null else vehicles.firstOrNull { it.id == t.vehicle } ?: car
    fun driver(t: Trip) = drivers.firstOrNull { it.id == t.driver } ?: me
    /** Drives logged before there were several vehicles belong to the first one. */
    fun carOf(e: LogEntry) = e.vehicle ?: vehicles.firstOrNull()?.id
}

data class LogEntry(
    val id: String = newId(), val startedAt: Long, val endedAt: Long,
    val from: String, val to: String, val meters: Double, val trip: String, val walking: Boolean = false,
    val business: Boolean = true, val reason: String = "",
    val vehicle: String? = null, val driver: String? = null,
    /** Noticed by the phone and not looked at yet. */
    val auto: Boolean = false,
)

data class SavedRoute(val ids: List<String>, val legs: List<RouteLeg>)

/** Everything lives in small JSON files in the app's private storage. */
class Store private constructor(private val context: Context) {
    private val dir = File(context.filesDir, "data").apply { mkdirs() }
    private val routes = File(context.filesDir, "routes").apply { mkdirs() }
    val photos = File(context.filesDir, "photos").apply { mkdirs() }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _trips = MutableStateFlow(load("trips", Json::trip))
    private val _places = MutableStateFlow(load("places", Json::place))
    private val _log = MutableStateFlow(load("log", Json::log))
    private val _visits = MutableStateFlow(load("visits", Json::visit))
    /** A list in its own file; one with the same id is replaced. */
    inner class Shelf<T>(private val file: String, private val id: (T) -> String, read: (JSONObject) -> T, private val write: (T) -> JSONObject) {
        private val _all = MutableStateFlow(load(file, read)); val all: StateFlow<List<T>> = _all
        fun put(x: T) { _all.update { l -> if (l.any { id(it) == id(x) }) l.map { if (id(it) == id(x)) x else it } else l + x }; keep() }
        fun remove(k: String) { _all.update { l -> l.filter { id(it) != k } }; keep() }
        fun merge(n: List<T>) { _all.update { l -> l.filter { x -> n.none { id(it) == id(x) } } + n }; keep() }
        private fun keep() = save(file) { Json.array(_all.value, write).toString() }
        fun json() = Json.array(_all.value, write)
    }
    val slips = Shelf("slips", Expense::id, Json::expense, Json::expense)
    val checks = Shelf("checks", Check::id, Json::check, Json::check)
    val invoices = Shelf("invoices", Invoice::id, Json::invoice, Json::invoice)

    private val _settings = MutableStateFlow(
        runCatching { Json.settings(JSONObject(read("settings")!!)) }.getOrDefault(Settings())
    )
    val trips: StateFlow<List<Trip>> = _trips
    val places: StateFlow<List<Place>> = _places
    val log: StateFlow<List<LogEntry>> = _log
    val visits: StateFlow<List<Visit>> = _visits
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

    private fun saveTrips() { save("trips") { Json.array(_trips.value, Json::trip).toString() }; za.co.houtenhuiz.routemeshort.sys.NextStopWidget.refresh(context) }

    fun trip(id: String) = _trips.value.firstOrNull { it.id == id }

    fun putTrip(t: Trip) {
        _trips.update { l -> if (l.any { it.id == t.id }) l.map { if (it.id == t.id) t else it } else l + t }
        saveTrips()
    }

    fun editTrip(id: String, f: (Trip) -> Trip) {
        _trips.update { l -> l.map { if (it.id == id) f(it) else it } }
        saveTrips()
    }

    fun removeTrip(id: String) {
        _trips.update { l -> l.filter { it.id != id } }
        saveTrips()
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

    fun addVisit(v: Visit) { _visits.update { (it + v).takeLast(5000) }; save("visits") { Json.array(_visits.value, Json::visit).toString() } }

    /** Which trip is being driven, so it can carry on after Android closed the app. */
    var driving: Pair<String, Long>?
        get() = runCatching { JSONObject(File(dir, "driving.json").readText()).let { it.getString("trip") to it.getLong("day") } }.getOrNull()
        set(v) { File(dir, "driving.json").let { f -> if (v == null) f.delete() else f.writeText(JSONObject().put("trip", v.first).put("day", v.second).toString()) } }

    /** The drive in progress, so its kilometres and time survive when Android closes the app. */
    data class Leg(val trip: String, val day: Long, val stop: String, val meters: Double, val run: Run)
    var leg: Leg?
        get() = runCatching { JSONObject(File(dir, "leg.json").readText()).let { Leg(it.getString("trip"), it.getLong("day"), it.getString("stop"), it.getDouble("m"), Run(it.getDouble("d"), it.getDouble("v"), it.getDouble("t"), it.optDouble("o", 0.0))) } }.getOrNull()
        set(v) { File(dir, "leg.json").let { f -> if (v == null) f.delete() else f.writeText(JSONObject().put("trip", v.trip).put("day", v.day).put("stop", v.stop).put("m", v.meters).put("d", v.run.drive).put("v", v.run.moving).put("t", v.run.top).put("o", v.run.over).toString()) } }

    fun editVehicle(id: String, f: (Vehicle) -> Vehicle) = editSettings { s -> s.copy(vehicles = s.vehicles.map { if (it.id == id) f(it) else it }) }
    fun editDriver(id: String, f: (Driver) -> Driver) = editSettings { s -> s.copy(drivers = s.drivers.map { if (it.id == id) f(it) else it }) }

    private fun dayOf(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()

    /** Best guess of the odometer now: the newest reading from a slip, a check or 1 March, plus the drives since. */
    fun odometer(v: Vehicle): Double? {
        val s = settings.value; val first = s.vehicles.firstOrNull()?.id
        val readings = slips.all.value.filter { (it.vehicle ?: first) == v.id }.map { Care.Reading(it.date, it.odometer) } + checks.all.value.filter { it.vehicle == v.id }.map { Care.Reading(dayOf(it.at), it.odometer) } +
            v.odometer.mapNotNull { (y, o) -> o.open?.let { Care.Reading(Logbook.first(y).toEpochDay(), it) } }
        return Care.odometer(readings) { d -> log.value.filter { !it.walking && s.carOf(it) == v.id && dayOf(it.startedAt) > d }.sumOf { it.meters } / 1000 }
    }
    fun due(): List<Due> = settings.value.let { Care.due(it.vehicles, it.drivers, java.time.LocalDate.now().toEpochDay(), ::odometer) }

    fun putLog(e: LogEntry) { _log.update { l -> if (l.any { it.id == e.id }) l.map { if (it.id == e.id) e else it } else l + e }; saveLog() }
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
        .put("app", "RoutMeShort").put("developer", "Houtenhuiz Development Studio").put("version", 1)
        .put("trips", Json.array(_trips.value, Json::trip)).put("places", Json.array(_places.value, Json::place))
        .put("log", Json.array(_log.value, Json::log)).put("visits", Json.array(_visits.value, Json::visit)).put("slips", slips.json()).put("checks", checks.json()).put("invoices", invoices.json()).put("settings", Json.settings(_settings.value.copy(orsKey = "")))
        .toString(1)

    /** Merges a backup into what is already here. Items in the backup win when both have the same one. */
    fun restore(text: String): Int {
        val o = JSONObject(text)
        require(o.optString("app") in setOf("RoutMeShort", "Route Me Short")) // backups from before the new name still restore
        val t = Json.list(o.getJSONArray("trips"), Json::trip)
        val p = Json.list(o.getJSONArray("places"), Json::place)
        val g = Json.list(o.getJSONArray("log"), Json::log)
        val v = o.optJSONArray("visits")?.let { Json.list(it, Json::visit) } ?: emptyList()
        val s = o.optJSONObject("settings")?.let { Json.settings(it) }
        _trips.update { l -> l.filter { x -> t.none { it.id == x.id } } + t }
        _places.update { l -> l.filter { x -> p.none { it.id == x.id } } + p }
        _log.update { l -> l.filter { x -> g.none { it.id == x.id } } + g }
        saveTrips()
        _visits.update { l -> l.filter { x -> v.none { it.id == x.id } } + v }
        o.optJSONArray("slips")?.let { slips.merge(Json.list(it, Json::expense)) }; o.optJSONArray("checks")?.let { checks.merge(Json.list(it, Json::check)) }; o.optJSONArray("invoices")?.let { invoices.merge(Json.list(it, Json::invoice)) }
        savePlaces(); saveLog(); save("visits") { Json.array(_visits.value, Json::visit).toString() }
        if (s != null) editSettings { s.copy(orsKey = it.orsKey, backupFolder = it.backupFolder, lastBackup = it.lastBackup, detect = it.detect) }
        return t.size
    }

    /** A zip with everything, photos and signatures included. */
    fun backupZip(out: java.io.OutputStream) = java.util.zip.ZipOutputStream(out).use { z ->
        z.putNextEntry(java.util.zip.ZipEntry("backup.json")); z.write(backup().encodeToByteArray()); z.closeEntry()
        photos.listFiles()?.forEach { f -> z.putNextEntry(java.util.zip.ZipEntry("photos/" + f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
    }

    /** Takes a zip backup, or the plain file that version 1.0 made. */
    fun restoreAny(input: java.io.InputStream): Int {
        val b = java.io.BufferedInputStream(input); b.mark(4); val zip = b.read() == 'P'.code; b.reset()
        if (!zip) return restore(b.readBytes().decodeToString())
        var text: String? = null
        java.util.zip.ZipInputStream(b).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "backup.json") text = z.readBytes().decodeToString()
                // Only the file name is used, so a damaged backup can't write outside the photo folder
                else if (e.name.startsWith("photos/") && !e.isDirectory) File(photos, File(e.name).name).outputStream().use { z.copyTo(it) }
            }
        }
        return restore(requireNotNull(text))
    }

    companion object {
        @Volatile private var it: Store? = null
        fun get(c: Context): Store = it ?: synchronized(this) { it ?: Store(c.applicationContext).also { s -> it = s } }
    }
}
