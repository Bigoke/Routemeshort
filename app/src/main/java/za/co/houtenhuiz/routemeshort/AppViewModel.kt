package za.co.houtenhuiz.routemeshort

import za.co.houtenhuiz.routemeshort.ui.bookedText
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.sys.Backup
import za.co.houtenhuiz.routemeshort.sys.DailyWork
import za.co.houtenhuiz.routemeshort.ui.Lang
import za.co.houtenhuiz.routemeshort.ui.stops
import za.co.houtenhuiz.routemeshort.ui.tr
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class Purpose { STOP, START, END, HOME }

sealed interface Screen {
    data object Home : Screen
    data object Explore : Screen
    data object ScenicList : Screen
    data class ScenicView(val id: String) : Screen
    data object WineDay : Screen
    data class TripView(val id: String) : Screen
    data class Add(val tripId: String?, val target: Purpose, val query: String = "") : Screen
    data class StopView(val tripId: String, val stopId: String) : Screen
    /** Move a pin. stopId null = pick a new spot for the target. */
    data class Pin(val tripId: String?, val stopId: String?, val target: Purpose, val at: LatLng?) : Screen
    data class NearbyView(val kind: Kind) : Screen
    data object SettingsView : Screen
    data object LogView : Screen
    data object PlacesView : Screen
    data object About : Screen
    data object Vehicles : Screen
    data object Drivers : Screen
    data class VehicleView(val id: String) : Screen
    data class DriverView(val id: String) : Screen
    data object Setup : Screen
    data class Scan(val tripId: String? = null) : Screen
    data object Slips : Screen
    data class SlipView(val id: String) : Screen
    data object Month : Screen
    data object Invoices : Screen
    data class InvoiceView(val id: String) : Screen
    data object BusinessView : Screen
    data class Checks(val vehicle: String) : Screen
    data class CheckView(val id: String) : Screen
    data class ReportView(val tripId: String, val day: Long) : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    val geocoding = Geocoding(app, store)
    private val routing = Routing { store.settings.value }

    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen get() = stack.last()
    fun open(s: Screen) { stack += s }
    fun tab(s: Screen) { stack.clear(); stack += s }

    init {
        Lang.use(store.settings.value.lang)
        Repeats.due(store.trips.value, LocalDate.now()).forEach { store.putTrip(it) }
        DailyWork.plan(app)
        za.co.houtenhuiz.routemeshort.sys.Detect.sync(app)
        // Catches up when the phone was off or asleep at backup time
        if (store.settings.value.backupFolder != null && System.currentTimeMillis() - store.settings.value.lastBackup > 24 * 3600_000L) viewModelScope.launch(Dispatchers.IO) { Backup.run(app) }
    }
    fun back() {
        if (stack.size <= 1) return
        val s = stack.removeAt(stack.size - 1)
        // A route nobody added anything to isn't worth keeping
        if (s is Screen.TripView && store.trip(s.id)?.stops?.isEmpty() == true) store.removeTrip(s.id)
        // Nothing was filled in, so there is nothing to keep
        if (s is Screen.SlipView) store.slips.all.value.firstOrNull { it.id == s.id && it.amount == 0.0 && it.photo == null && it.litres == 0.0 }?.let { store.slips.remove(it.id) }
        if (s is Screen.InvoiceView) store.invoices.all.value.firstOrNull { it.id == s.id && it.client.isBlank() && it.lines.isEmpty() }?.let { store.invoices.remove(it.id) }
        if (s is Screen.CheckView) store.checks.all.value.firstOrNull { c -> c.id == s.id && !c.done && c.items.all { it.ok == null } }?.let { store.checks.remove(it.id) }
        if (s is Screen.VehicleView && store.settings.value.vehicles.any { it.id == s.id && it.blank }) store.editSettings { x -> x.copy(vehicles = x.vehicles.filter { it.id != s.id }) }
        if (s is Screen.DriverView && store.settings.value.drivers.any { it.id == s.id && it.name.isBlank() }) store.editSettings { x -> x.copy(drivers = x.drivers.filter { it.id != s.id }) }
    }

    // ---- bookings

    /** A ticket or booking as a stop with a fixed time, on the given route or on a new one. */
    fun addBooking(tripId: String?, day: Long, h: Hit, kind: Booking, time: Int, early: Int, note: String) {
        val s = Stop(name = h.name, address = h.address, pos = h.pos, visitMin = if (kind == Booking.APPOINTMENT || kind == Booking.OTHER) store.settings.value.defaultVisit else 0, note = note).book(time, early)
        val t = tripId?.let { store.trip(it) } ?: newTrip(tr(kind.label) + ", " + h.name, store.trip(tripId ?: "")?.mode ?: TravelMode.DRIVE, day)
        store.editTrip(t.id) { x -> x.copy(stops = x.stops + s.copy(date = if (day == x.date) null else day), optimised = x.optimised - day) }
        tab(Screen.Home); open(Screen.TripView(t.id))
        message = tr("Booked stop added: {0}.", listOfNotNull(h.name, bookedText(s)).joinToString(", "))
    }

    // ---- scenic routes

    /** A ready-made route as one of the user's routes: the stops in their order, a day each from [date], each night where the day ends. */
    fun useScenic(r: Scenic, date: Long, days: Int, keep: Set<Int>, fromHere: Boolean): Trip {
        val kept = r.stops.filterIndexed { i, _ -> i in keep }.ifEmpty { r.stops }
        val day = ScenicPlanner.split(kept, days)
        val last = day.last()
        val base = newTrip(r.name, TravelMode.DRIVE, date)
        val stops = kept.mapIndexed { i, k ->
            val d = day[i]; val pos = day.take(i).count { it == d } + 1
            val night = d < last && day.getOrNull(i + 1) != d
            val note = listOf(if (Lang.af && k.noteAf.isNotBlank()) k.noteAf else k.note, if (night) tr("Sleep over here.") else "").filter { it.isNotBlank() }.joinToString(" ")
            Stop(name = k.name, address = r.region, pos = k.pos, visitMin = if (k.pass) 0 else k.visit, date = if (d == 0) null else date + d, lock = Lock.POSITION, lockPos = pos, note = note)
        }
        val first = kept.first()
        val t = base.copy(
            start = if (fromHere) null else Place(name = first.name, address = r.region, pos = first.pos), endMode = EndMode.LAST_STOP, end = null,
            departMin = if (r.wine) 10 * 60 else 8 * 60, stops = stops, chain = true, scenic = r.id,
        )
        store.putTrip(t)
        tab(Screen.Home); open(Screen.TripView(t.id))
        message = if (days > 1) tr("{0} is planned over {1} days. Each day starts where the night before was.", r.name, days) else tr("{0} is ready. Tap Optimise to get the times.", r.name)
        return t
    }

    /** A day of tastings at the chosen wine farms, starting from [from], in the best order. */
    fun wineDay(area: String, from: LatLng?, farms: List<Spot>, date: Long) {
        val base = newTrip(tr("Wine day, {0}", area), TravelMode.DRIVE, date)
        val stops = farms.map { f -> Stop(name = f.name, address = f.address, pos = f.pos, visitMin = 60, phone = f.phone, note = listOf(f.hours, f.web).filter { it.isNotBlank() }.joinToString("\n")) }
        val t = base.copy(start = from?.let { Place(name = area, pos = it) } ?: base.start, departMin = 10 * 60, stops = stops)
        store.putTrip(t)
        tab(Screen.Home); open(Screen.TripView(t.id))
        message = "Enjoy the day. Tasting and driving don't mix: choose someone to drive, or book a shuttle or taxi."
    }

    // ---- pausing a day

    /** The stops still open on [day] move to [to]; the order is worked out again there. Returns how many moved. */
    fun moveRest(id: String, day: Long, to: Long): Int {
        if (NavSession.state.value?.tripId == id) NavSession.halt()
        var n = 0
        store.editTrip(id) { t ->
            val open = t.stopsOn(day).filter { !it.closed && it.arrivedAt == null }.map { it.id }.toSet(); n = open.size
            t.copy(stops = t.stops.map { s -> if (s.id in open) s.copy(date = if (to == t.date) null else to, leftOut = false, plan = null, run = null, drivenMeters = 0.0) else s }, optimised = t.optimised - to)
        }
        if (n > 0) message = tr(if (n == 1) "1 stop moved to {1}." else "{0} stops moved to {1}.", n, za.co.houtenhuiz.routemeshort.ui.dateLong(to))
        return n
    }

    /** The day is over: what is left is skipped, and the report is shown. */
    /** A short note at the bottom of the screen, with an action such as Undo. */
    class Undo(val text: String, val action: String? = null, val run: () -> Unit = {})
    var undo by mutableStateOf<Undo?>(null)

    /** Puts a day on hold where it is: the drive so far goes in the logbook, and Continue picks it up later. With [another], a new route starts straight away. */
    fun pauseTrip(id: String, day: Long, another: Boolean = false) {
        val t = store.trip(id) ?: return
        if (NavSession.state.value?.tripId == id) NavSession.halt()
        store.editTrip(id) { it.copy(paused = it.paused + day) }
        if (another) { tab(Screen.Home); startNew = true }
        undo = Undo(if (another) tr("{0} is paused. Plan the other trip, then tap Continue on it later.", t.name) else tr("{0} is paused. Tap Continue when you are ready.", t.name))
    }

    /** Deletes a route at once, with Undo for a few seconds. */
    fun deleteTrip(id: String) {
        val t = store.trip(id) ?: return
        if (NavSession.state.value?.tripId == id) NavSession.stop()
        stack.removeAll { s -> (s is Screen.TripView && s.id == id) || (s is Screen.StopView && s.tripId == id) }
        if (stack.isEmpty()) stack.add(Screen.Home)
        store.removeTrip(id)
        undo = Undo(tr("{0} deleted.", t.name), "Undo") { store.putTrip(t) }
    }

    fun endDay(id: String, day: Long) {
        if (NavSession.state.value?.tripId == id) NavSession.halt()
        store.editTrip(id) { t -> t.copy(stops = t.stops.map { s -> if (t.dayOf(s) == day && !s.closed && s.arrivedAt == null) s.copy(skipped = true) else s }) }
        showReport(id, day)
    }

    // ---- first start

    var setupStep by mutableIntStateOf(0)
    /** Home opens the new-route sheet once when this is set. */
    var startNew by mutableStateOf(false)
    fun startSetup() { setupStep = 0; store.editSettings { it.copy(welcomed = true) }; tab(Screen.Home); open(Screen.Setup) }
    fun justPlan() { store.editSettings { it.copy(welcomed = true) }; tab(Screen.Home); startNew = true }
    fun finishSetup(plan: Boolean) { tab(Screen.Home); if (plan) startNew = true }

    fun addVehicle() { val v = Vehicle(); store.editSettings { it.copy(vehicles = it.vehicles + v) }; open(Screen.VehicleView(v.id)) }
    fun addDriver() { val d = Driver(); store.editSettings { it.copy(drivers = it.drivers + d) }; open(Screen.DriverView(d.id)) }

    // ---- slips, invoices and checks

    fun newSlip(e: Expense) { store.slips.put(e); open(Screen.SlipView(e.id)) }
    fun newCheck(car: String, driver: String? = store.settings.value.me?.id) { val c = Check(vehicle = car, driver = driver, at = System.currentTimeMillis()); store.checks.put(c); open(Screen.CheckView(c.id)) }
    fun checkedToday(car: String) = store.checks.all.value.any { it.vehicle == car && it.done && za.co.houtenhuiz.routemeshort.ui.dayOf(it.at) == LocalDate.now().toEpochDay() }

    fun nextInvoice() = (store.invoices.all.value.maxOfOrNull { it.number } ?: 0) + 1
    /** A new invoice; with a visit, the kilometres and time are filled in from what was driven. */
    fun newInvoice(l: ReportLeg? = null, from: String = "", day: Long = LocalDate.now().toEpochDay()) {
        val b = store.settings.value.business; val today = LocalDate.now().toEpochDay(); val on = za.co.houtenhuiz.routemeshort.ui.date(day)
        val lines = if (l == null) emptyList() else listOfNotNull(
            InvoiceLine(tr("Call-out fee, {0}", on), 1.0, "", b.callOut).takeIf { b.callOut > 0 },
            l.meters?.let { InvoiceLine(tr("Travel from {0}, {1}", from, on), Math.round(it / 100) / 10.0, "km", b.perKm) },
            l.visit?.let { InvoiceLine(tr("Time on site, {0}", on), Math.round(it / 900) / 4.0, "h", b.perHour) }?.takeIf { it.qty > 0 && b.perHour > 0 },
        )
        val i = Invoice(number = maxOf(b.next, nextInvoice()), date = today, due = today + b.termDays, client = l?.stop?.name.orEmpty(), address = l?.stop?.address.orEmpty(), email = l?.stop?.email.orEmpty(), lines = lines, vat = b.vatNo.isNotBlank())
        store.invoices.put(i); open(Screen.InvoiceView(i.id))
    }

    fun month(m: java.time.YearMonth): Pair<List<Pair<String, MonthRow>>, List<Pair<String, MonthRow>>> {
        val s = store.settings.value; val first = s.vehicles.firstOrNull()?.id
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val moves = store.log.value.filter { !it.walking }.map { Moved(s.carOf(it), it.driver, it.startedAt, it.endedAt, it.meters, it.business) }
        val slips = store.slips.all.value.filter { !it.travel }.map { it.copy(vehicle = it.vehicle ?: first) }
        val reports = store.trips.value.filter { it.mode == TravelMode.DRIVE }.flatMap { t -> t.startedAt.keys.map { d -> Triple(t.vehicle ?: first, t.driver, Reports.build(t, d, NavSession.dayStart(d))) } }
        fun rows(people: Boolean) = Monthly.build(m, people, moves, slips, reports, ::day).map { r -> (if (people) s.drivers.firstOrNull { it.id == r.id }?.name else s.vehicles.firstOrNull { it.id == r.id }?.title).orEmpty().ifBlank { tr(if (people) "No driver" else "No vehicle") } to r }
        return rows(false) to rows(true)
    }

    /** One list of stops, divided over several vehicles; each part is then planned like any other route. */
    fun split(id: String, day: Long, cars: List<Vehicle>) {
        work?.cancel(); refresh?.cancel()
        work = viewModelScope.launch {
            busy = 0f; busyText = "Dividing the stops"
            try {
                val t = store.trip(id) ?: return@launch; val open = t.stopsOn(day).filter { !it.closed && it.arrivedAt == null }
                val from = t.startOn(day)?.pos ?: Locator.now(getApplication()) ?: here
                if (from == null) { message = "Choose a start point, or allow location so the app can use where you are."; busy = null; return@launch }
                val end = t.endPos(); val walking = t.mode == TravelMode.WALK
                val table = withContext(Dispatchers.IO) { routing.table(listOf(from) + open.map { it.pos } + listOfNotNull(end), walking) { p -> viewModelScope.launch { if (busy != null) busy = p * 0.5f } } }
                val parts = withContext(Dispatchers.Default) {
                    val plan = DayPlanner.plan(open.map { it.copy(lock = Lock.NONE, optional = false) }, table.seconds, end != null, t.departMin * 60.0, null, traffic(t, day), 2000L)
                    val at = open.withIndex().associate { (i, s) -> s.id to i + 1 }
                    Splitter.split(plan.order.map { at.getValue(it.id) }, table.seconds, if (end != null) open.size + 1 else null, { open[it - 1].visitMin * 60.0 }, { open[it - 1].load }, { open[it - 1].parcels.size }, cars.map { it.room })
                }
                if (parts == null) { message = "These stops don't fit in the vehicles you chose. Add a vehicle, or check the weights and load limits."; busy = null; return@launch }
                val made = parts.zip(cars).filter { it.first.isNotEmpty() }.map { (p, v) ->
                    val stops = p.map { k -> open[k - 1].let { s -> s.fresh().copy(date = null, lock = Lock.NONE, parcels = s.parcels) } }
                    t.copy(id = newId(), name = t.name + ", " + v.title, date = day, stops = stops, legs = emptyMap(), optimised = emptySet(), startedAt = emptyMap(), ends = emptyMap(), repeat = null, series = null, vehicle = v.id, driver = null).also { store.putTrip(it) }
                }
                tab(Screen.Home)
                made.forEach { plan(it.id, day) }
                message = made.joinToString(" ") { m -> val x = store.trip(m.id)!!; tr("{0}: {1}, done at {2}.", x.name.removePrefix(t.name + ", "), stops(x.stops.size), Fmt.clock(timeline(x, day).finish)) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.e("Plan", "split", e); message = "Couldn't split this route. Try again." }
            busy = null
        }
    }

    /** After the last stop: straight to the report of the day. */
    fun showReport(tripId: String, day: Long) { tab(Screen.Home); open(Screen.TripView(tripId)); open(Screen.ReportView(tripId, day)) }

    /** null = not busy; otherwise progress 0..1 */
    var busy by mutableStateOf<Float?>(null); private set
    var busyText by mutableStateOf(""); private set
    var message by mutableStateOf<String?>(null)
    var here by mutableStateOf<LatLng?>(null); private set
    var routeVersion by mutableIntStateOf(0); private set
    private var work: Job? = null
    private var refresh: Job? = null

    fun locate() = viewModelScope.launch { here = Locator.last(getApplication()) ?: here; here = Locator.now(getApplication()) ?: here; here?.let { p -> geocoding.town(p)?.let { town = it } } }

    // ---- weather

    class Local(val hour: Hour, val alarm: Alarm?)
    class Sky(val at: Map<String, Hour>, val alarms: List<Alarm>)
    private val weather = WeatherService()
    var town by mutableStateOf<String?>(null); private set
    var local by mutableStateOf<Local?>(null); private set

    /** Now and the next six hours where the phone is. */
    suspend fun weatherHere() {
        val p = here ?: return
        if (!store.settings.value.weather) { local = null; return }
        val f = withContext(Dispatchers.IO) { weather.forecasts(listOf(p)) }.first() ?: return
        val now = System.currentTimeMillis() / 1000
        local = Local(f.at(now) ?: return, Weather.alarms((0..6).map { k -> (now + k * 3600).let { Weather.Spot("", p, it) to f.at(it) } }).firstOrNull())
    }

    suspend fun weatherFor(t: Trip, day: Long, plan: DayTimeline): Sky? {
        if (!store.settings.value.weather || plan.rows.isEmpty() || day < LocalDate.now().toEpochDay()) return null
        val lines = withContext(Dispatchers.IO) { store.route(t.id, day) }?.let { r -> r.legs.mapIndexed { i, l -> r.ids[i + 1] to l.points }.toMap() } ?: emptyMap()
        val spots = Weather.spots(plan, NavSession.dayStart(day) / 1000, lines)
        val f = withContext(Dispatchers.IO) { weather.forecasts(spots.map { it.pos }) }
        val both = spots.mapIndexed { i, s -> s to f[i]?.at(s.at) }
        val byPos = both.associate { (s, h) -> s.pos to h }
        return Sky(plan.rows.mapNotNull { r -> byPos[r.stop.pos]?.let { r.stop.id to it } }.toMap(), Weather.alarms(both))
    }

    // ---- nearby

    /** Adds a place from the Nearby list: as the very next stop, or at the end to be optimised. */
    fun addNearby(s: Spot, next: Boolean, name: String? = null) {
        val today = LocalDate.now().toEpochDay()
        val nav = NavSession.state.value
        val id = nav?.tripId ?: (stack.lastOrNull { it is Screen.TripView } as? Screen.TripView)?.id
            ?: store.trips.value.filter { t -> today in t.days() && t.stopsOn(today).any { !it.closed } }.maxByOrNull { it.startedAt.size }?.id
        val stop = Stop(name = s.name, address = s.address.ifBlank { tr(s.type) }, pos = s.pos, visitMin = 10, phone = s.phone)
        if (id == null) {
            val t = Trip(name = name ?: s.name, date = today, departMin = LocalTime.now().let { it.hour * 60 + it.minute }, start = here?.let { Place(name = tr("My location"), pos = it) }, stops = listOf(stop), optimised = setOf(today))
            store.putTrip(t); stack.clear(); stack += Screen.Home; open(Screen.TripView(t.id)); refreshRoute(t.id, today)
            return
        }
        val day = nav?.day ?: today
        store.editTrip(id) { t ->
            val i = t.stops.indexOfFirst { t.dayOf(it) == day && !it.closed && it.arrivedAt == null }
            val x = stop.copy(date = day.takeIf { it != t.date })
            if (next && i >= 0) t.copy(stops = t.stops.take(i) + x + t.stops.drop(i)) else t.copy(stops = t.stops + x, optimised = t.optimised - day)
        }
        if (next) { NavSession.refresh(); refreshRoute(id, day) }
        if (screen !is Screen.TripView || (screen as Screen.TripView).id != id) { stack.clear(); stack += Screen.Home; open(Screen.TripView(id)) }
    }

    /** Reads an Excel or CSV file into lines for the paste list. */
    suspend fun readSheet(uri: Uri): List<PlaceParser.Line> = withContext(Dispatchers.IO) {
        runCatching { SheetReader.lines(SheetReader.read(getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes() })) }.getOrDefault(emptyList())
    }

    fun editStop(tripId: String, stopId: String, f: (Stop) -> Stop) { store.trip(tripId)?.stops?.firstOrNull { it.id == stopId }?.let { saveStop(tripId, f(it)) } }

    suspend fun saveBitmap(b: android.graphics.Bitmap): String = withContext(Dispatchers.IO) { val n = "sign-" + newId() + ".png"; File(store.photos, n).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; n }

    // ---- trips

    fun suggestedDay(): Long = LocalDate.now().plusDays(if (LocalTime.now().hour >= 17) 1 else 0).toEpochDay()

    fun newTrip(name: String = "", mode: TravelMode = TravelMode.DRIVE, on: Long = suggestedDay()): Trip {
        val now = LocalTime.now(); val today = LocalDate.now()
        val late = on != today.toEpochDay()
        val depart = if (late || now.hour < 7) 8 * 60 else ((now.hour * 60 + now.minute + 14) / 15 * 15)
        val day = LocalDate.ofEpochDay(on)
        val home = store.settings.value.home
        val t = Trip(
            mode = mode, name = name.ifBlank { tr("Route") + " " + day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }, date = day.toEpochDay(), departMin = depart,
            start = home, endMode = if (home != null) EndMode.RETURN else EndMode.LAST_STOP,
        )
        store.putTrip(t)
        return t
    }

    fun createTrip(name: String, mode: TravelMode, day: Long, vehicle: String? = null, driver: String? = null) { val t = newTrip(name, mode, day); store.editTrip(t.id) { it.copy(vehicle = vehicle, driver = driver) }; open(Screen.TripView(t.id)); open(Screen.Add(t.id, Purpose.STOP)) }

    /** A new route from an old one, without anything that happened on the old one. */
    fun copyTrip(t: Trip, name: String, day: Long, keep: Set<String>, vehicle: String?, driver: String?) {
        val ids = HashMap(mapOf(START to START, END to END))
        val stops = t.stops.filter { it.id in keep }.map { s -> s.fresh().copy(date = null).also { ids[s.id] = it.id } }
        // Known driving times still hold between stops that stay neighbours
        val legs = t.legs.mapNotNull { (k, v) -> val (a, b) = k.split('>'); val x = ids[a]; val y = ids[b]; if (x != null && y != null) legKey(x, y) to v else null }.toMap()
        val c = t.copy(id = newId(), name = name, date = day, stops = stops, legs = legs, optimised = emptySet(), startedAt = emptyMap(), ends = emptyMap(), repeat = null, series = null, vehicle = vehicle, driver = driver)
        store.putTrip(c); tab(Screen.Home); open(Screen.TripView(c.id)); if (stops.isEmpty()) open(Screen.Add(c.id, Purpose.STOP))
    }

    fun resetProgress(id: String) {
        if (NavSession.state.value?.tripId == id) NavSession.stop()
        store.leg = null
        store.editTrip(id) { t ->
            t.copy(startedAt = emptyMap(), ends = emptyMap(), stops = t.stops.map { it.copy(arrivedAt = null, departedAt = null, skipped = false, drivenMeters = 0.0, plan = null, run = null) })
        }
    }

    fun editTrip(id: String, replan: Boolean = true, f: (Trip) -> Trip) {
        store.editTrip(id) { old ->
            val t = f(old)
            if (!replan) t else t.copy(optimised = emptySet(), legs = t.legs.filterKeys { k ->
                (t.start?.pos == old.start?.pos || !k.startsWith("$START>")) && (t.endPos() == old.endPos() || !k.endsWith(">$END")) && t.mode == old.mode
            })
        }
    }

    // ---- stops

    fun pick(tripId: String?, target: Purpose, h: Hit, line: PlaceParser.Line? = null) {
        val name = line?.name.orEmpty(); val phone = line?.phone.orEmpty()
        val place = h.saved ?: Place(name = h.name, address = h.address, pos = h.pos)
        when (target) {
            Purpose.HOME -> store.editSettings { it.copy(home = place.copy(id = newId())) }
            Purpose.START -> editTrip(tripId!!) { it.copy(start = place) }
            Purpose.END -> editTrip(tripId!!) { it.copy(end = place, endMode = EndMode.PLACE) }
            Purpose.STOP -> {
                val s = Stop(
                    name = name.ifBlank { h.name },
                    address = if (name.isBlank()) h.address else listOf(h.name, h.address).filter { it.isNotBlank() }.joinToString(", "),
                    pos = h.pos, approx = h.approx, visitMin = line?.visit ?: History.usual(History.at(store.visits.value, name.ifBlank { h.name }, h.pos)) ?: store.settings.value.defaultVisit,
                    from = line?.from, to = line?.to,
                    contact = line?.contact.orEmpty().ifBlank { h.saved?.contact.orEmpty() }, email = line?.email.orEmpty().ifBlank { h.saved?.email.orEmpty() }, phone = phone.ifBlank { h.saved?.phone.orEmpty() }, note = line?.note.orEmpty().ifBlank { h.saved?.note.orEmpty() },
                )
                store.editTrip(tripId!!) { t -> t.copy(stops = t.stops + s, optimised = t.optimised - t.date) }
                h.saved?.let { store.remember(it) }
            }
        }
    }

    fun dropPin(tripId: String, p: LatLng) = viewModelScope.launch { pick(tripId, Purpose.STOP, geocoding.named(p)) }

    fun saveStop(tripId: String, s: Stop) {
        val old = store.trip(tripId)?.stops?.firstOrNull { it.id == s.id } ?: return
        if (old == s) return
        val moved = old.pos != s.pos
        val replan = moved || old.from != s.from || old.to != s.to || old.date != s.date || old.lock != s.lock || old.lockPos != s.lockPos ||
            old.optional != s.optional || old.skipped != s.skipped
        store.editTrip(tripId) { t ->
            t.copy(
                stops = t.stops.map { if (it.id == s.id) s.copy(leftOut = if (replan) false else s.leftOut) else it },
                legs = if (moved) t.legs.filterKeys { k -> s.id !in k.split('>') } else t.legs,
                optimised = if (replan) t.optimised - setOf(t.dayOf(old), t.dayOf(s)) else t.optimised,
            )
        }
        // A corrected pin is worth remembering for next time
        if (moved) store.remember(Place(name = s.name, address = s.address, pos = s.pos, contact = s.contact, phone = s.phone, note = s.note, email = s.email))
    }

    fun removeStop(tripId: String, stopId: String) {
        val day = store.trip(tripId)?.let { t -> t.stops.firstOrNull { it.id == stopId }?.let { t.dayOf(it) } }
        store.editTrip(tripId) { t -> t.copy(stops = t.stops.filter { it.id != stopId }) }
        if (NavSession.state.value?.stopId == stopId) NavSession.refresh(true)
        if (day != null) refreshRoute(tripId, day)
    }

    fun reorder(tripId: String, day: Long, ids: List<String>) {
        store.editTrip(tripId) { t ->
            val by = t.stops.associateBy { it.id }
            t.copy(stops = ids.mapNotNull { by[it] } + t.stops.filter { it.id !in ids })
        }
        NavSession.refresh()
        refreshRoute(tripId, day)
    }

    // ---- planning

    private fun traffic(t: Trip, day: Long): Traffic {
        if (t.mode == TravelMode.WALK) return Traffic.NONE
        val s = store.settings.value
        return Traffic(s.basePercent, s.peakPercent, LocalDate.ofEpochDay(day).dayOfWeek.value <= 5)
    }

    fun timeline(t: Trip, day: Long, nextLegSec: Double? = null): DayTimeline {
        val start = NavSession.dayStart(day)
        val now = if (t.startedAt[day] != null && LocalDate.now().toEpochDay() == day) (System.currentTimeMillis() - start) / 1000.0 else null
        return Timeline.build(t, day, traffic(t, day), start, now, nextLegSec)
    }

    fun cancelWork() { work?.cancel(); busy = null }

    fun optimise(id: String, day: Long) {
        work?.cancel(); refresh?.cancel()
        work = viewModelScope.launch {
            busy = 0f; busyText = "Finding your start point"
            try { plan(id, day) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                android.util.Log.e("Plan", "failed", e); message = "Couldn't plan this route. Try again."
            }
            busy = null
        }
    }

    private suspend fun plan(id: String, day: Long) {
        var t = store.trip(id) ?: return
        val all = t.stopsOn(day)
        val done = all.filter { it.arrivedAt != null || it.closed }
        val open = all.filter { it !in done }.map { it.copy(leftOut = false) }
        if (open.isEmpty()) { message = "There are no open stops on this day."; return }
        val underway = t.startedAt[day] != null && LocalDate.now().toEpochDay() == day
        val atStop = done.lastOrNull { it.arrivedAt != null && it.departedAt == null }
        if (t.startOn(day) == null) {
            val p = Locator.now(getApplication())
            if (p == null) { message = "Choose a start point, or allow location so the app can use where you are."; return }
            val h = geocoding.named(p)
            store.editTrip(id) { it.copy(start = Place(name = tr("My location"), address = listOf(h.name, h.address).filter { s -> s.isNotBlank() }.joinToString(", "), pos = p)) }
            t = store.trip(id)!!
        }
        val nowSec = (System.currentTimeMillis() - NavSession.dayStart(day)) / 1000.0
        val from = when {
            atStop != null -> atStop.pos
            underway -> Locator.now(getApplication()) ?: done.lastOrNull { it.departedAt != null }?.pos ?: t.startOn(day)!!.pos
            else -> t.startOn(day)!!.pos
        }
        val startSec = when {
            atStop != null -> maxOf(nowSec, (atStop.arrivedAt!! - NavSession.dayStart(day)) / 1000.0 + atStop.visitMin * 60)
            underway -> nowSec
            else -> t.departMin * 60.0
        }
        val end = t.endPos()
        busyText = tr("Getting travel times for {0}", stops(open.size))
        val points = listOf(from) + open.map { it.pos } + listOfNotNull(end)
        val table = withContext(Dispatchers.IO) { routing.table(points, t.mode == TravelMode.WALK) { viewModelScope.launch { if (busy != null) busy = it * 0.6f } } }
        busyText = "Finding the best order"; busy = 0.65f
        val offset = done.count { it.active }
        val input = open.map { s -> if (s.lock == Lock.POSITION) s.copy(lockPos = s.lockPos - offset) else if (s.lock == Lock.FIRST && offset > 0) s.copy(lock = Lock.NONE) else s }
        val budget = when { open.size <= 12 -> 300L; open.size <= 40 -> 1200L; open.size <= 120 -> 3000L; else -> 7000L }
        val result = withContext(Dispatchers.Default) { DayPlanner.plan(input, table.seconds, end != null, startSec, t.finishBy, traffic(t, day), budget) }

        val by = open.associateBy { it.id }
        val ordered = result.order.map { by.getValue(it.id) }
        val left = result.leftOut.map { by.getValue(it.id).copy(leftOut = true) }
        val at = open.withIndex().associate { (i, s) -> s.id to i + 1 }
        val legs = HashMap<String, LegCost>()
        var pi = 0; var pid = done.lastOrNull { it.active }?.id ?: START
        for (s in ordered) {
            val i = at.getValue(s.id)
            legs[legKey(pid, s.id)] = LegCost(table.seconds[pi][i].toDouble(), table.meters[pi][i].toDouble(), table.estimated); pi = i; pid = s.id
        }
        if (end != null) legs[legKey(pid, END)] = LegCost(table.seconds[pi][open.size + 1].toDouble(), table.meters[pi][open.size + 1].toDouble(), table.estimated)
        store.editTrip(id) { x ->
            // Stops added while this was running are kept, and need another round
            val known = all.map { it.id }.toSet()
            val extra = x.stopsOn(day).filter { it.id !in known }
            x.copy(
                stops = done + ordered.filter { o -> x.stops.any { it.id == o.id } } + left + extra + x.stops.filter { x.dayOf(it) != day },
                legs = x.legs + legs, optimised = if (extra.isEmpty()) x.optimised + day else x.optimised,
            )
        }
        NavSession.refresh()
        val notes = ArrayList<String>()
        if (table.estimated) notes += tr("No connection to the routing service, so times are rough estimates.")
        table.unreachable.filter { it in 1..open.size }.forEach { notes += tr("No road found to {0}. Check its pin.", open[it - 1].name) }
        if (left.isNotEmpty()) notes += tr("Left out to fit the day: {0}.", left.joinToString { it.name })
        val late = timeline(store.trip(id)!!, day).rows.filter { it.late > 60 && !it.stop.closed }
        if (late.isNotEmpty()) notes += late.joinToString(" ") { tr("{0} can't be reached in time: {1} late.", it.stop.name, Fmt.duration(it.late)) }
        if (notes.isNotEmpty()) message = notes.joinToString(" ")
        busyText = "Drawing the route"; busy = 0.9f
        if (!table.estimated) loadRoute(id, day)
    }

    /** Gets road distances and the line on the map for the current order. */
    fun refreshRoute(id: String, day: Long) {
        refresh?.cancel()
        if (store.trip(id)?.optimised?.contains(day) != true) return
        refresh = viewModelScope.launch { delay(1200); loadRoute(id, day) }
    }

    private suspend fun loadRoute(id: String, day: Long) {
        val t = store.trip(id) ?: return
        val start = t.startOn(day) ?: return
        val ids = routeIds(t, day); if (ids.size < 2) return
        val pos = t.stops.associate { it.id to it.pos }
        val pts = ids.map { if (it == START) start.pos else if (it == END) t.endPos()!! else pos.getValue(it) }
        val legs = withContext(Dispatchers.IO) { routing.route(pts, t.mode == TravelMode.WALK) } ?: return
        val now = store.trip(id) ?: return
        if (routeIds(now, day) != ids) return
        withContext(Dispatchers.IO) { store.saveRoute(id, day, SavedRoute(ids, legs)) }
        store.editTrip(id) { x -> x.copy(legs = x.legs + legs.mapIndexed { i, l -> legKey(ids[i], ids[i + 1]) to LegCost(l.seconds, l.meters) }) }
        routeVersion++
    }

    fun routeIds(t: Trip, day: Long) = listOf(START) + t.stopsOn(day).filter { it.active }.map { it.id } + if (t.endPos() != null) listOf(END) else emptyList()

    // ---- lists, sharing and photos

    data class Pasted(val line: PlaceParser.Line, val hit: Hit?)

    suspend fun lookUp(lines: List<PlaceParser.Line>, progress: (Int) -> Unit): List<Pasted> = lines.mapIndexed { i, l ->
        progress(i)
        Pasted(l, try { geocoding.search(l.address, here).firstOrNull() } catch (e: CancellationException) { throw e } catch (e: Exception) { null })
    }

    fun addAll(tripId: String, l: List<Pasted>) = l.forEach { p -> p.hit?.let { pick(tripId, Purpose.STOP, it, p.line) } }

    /** Text or a link shared from another app, such as Google Maps. */
    fun incoming(text: String) {
        val q = PlaceParser.link(text) ?: text.trim()
        val current = (stack.lastOrNull { it is Screen.TripView } as? Screen.TripView)?.id
        val id = current ?: store.trips.value.filter { it.date >= LocalDate.now().toEpochDay() && it.startedAt.isEmpty() }.maxByOrNull { it.date }?.id ?: newTrip().id
        while (stack.size > 1 && screen !is Screen.TripView) back()
        if (screen !is Screen.TripView) open(Screen.TripView(id))
        open(Screen.Add(id, Purpose.STOP, q))
    }

    fun pinDone(s: Screen.Pin, p: LatLng) {
        back()
        if (s.stopId != null) {
            store.trip(s.tripId!!)?.stops?.firstOrNull { it.id == s.stopId }?.let { saveStop(s.tripId, it.copy(pos = p, approx = false)) }
            return
        }
        viewModelScope.launch { pick(s.tripId, s.target, geocoding.named(p)); if (s.target != Purpose.STOP && screen is Screen.Add) back() }
    }

    suspend fun savePhoto(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(store.photos, newId() + ".jpg")
            getApplication<Application>().contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
            f.name
        }.getOrNull()
    }
}
