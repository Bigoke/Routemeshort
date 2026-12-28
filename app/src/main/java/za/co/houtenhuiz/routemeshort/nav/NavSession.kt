package za.co.houtenhuiz.routemeshort.nav

import android.content.Context
import android.content.Intent
import android.location.Location
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import za.co.houtenhuiz.routemeshort.ui.Say
import za.co.houtenhuiz.routemeshort.ui.tr
import java.time.LocalDate
import java.time.ZoneId

data class NavState(
    val tripId: String,
    val day: Long,
    val stopId: String,
    val walking: Boolean,
    val number: Int,
    val count: Int,
    val progress: NavProgress? = null,
    val leg: RouteLeg? = null,
    val pos: LatLng? = null,
    val bearing: Float = 0f,
    val arriveAt: Long? = null,
    val arrived: Boolean = false,
    val offline: Boolean = false,
    val late: String? = null,
    val weather: String? = null,
    /** Speed limit here when the map knows it, and whether you are clearly above it. */
    val limit: Int? = null,
    val over: Boolean = false,
    /** Standing still, so reading and tapping is safe. */
    val still: Boolean = false,
    /** Just left a stop: offer to tell the next client. */
    val tell: Boolean = false,
) {
    /** On the way to the end point, after the last stop. */
    val home get() = stopId == END
}

/** The trip being driven right now. Lives outside the screen so it carries on with the display off. */
object NavSession {
    private val _state = MutableStateFlow<NavState?>(null)
    val state: StateFlow<NavState?> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private lateinit var store: Store
    private lateinit var routing: Routing
    private var sounds: Sounds? = null
    private var engine: NavEngine? = null
    private var job: Job? = null
    private var last: Location? = null
    private var driven = 0.0
    private var meter = RunMeter(false)
    private var savedAt = 0L
    private var limits: List<Limit> = emptyList()
    private var overSince = 0L
    private var overTold = false
    private var legStart = 0L
    private var fromName = ""
    private var lastRoute = 0L
    private val lateTold = HashSet<String>()
    private val weatherTold = HashSet<Danger>()
    private val weather = WeatherService()
    private var weatherAt = 0L

    /** Carries on with a drive that was cut off, for example because Android closed the app. */
    fun resume(c: Context): Boolean {
        if (_state.value != null) return true
        val s = Store.get(c); val (trip, day) = s.driving ?: return false
        if (day != LocalDate.now().toEpochDay() || s.trip(trip)?.stopsOn(day)?.any { !it.closed && !it.leftOut } != true && s.trip(trip)?.headingBack(day) != true) { s.driving = null; return false }
        start(c, trip, day)
        return _state.value != null
    }

    fun dayStart(day: Long): Long = LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun start(c: Context, tripId: String, day: Long) {
        app = c.applicationContext; store = Store.get(app); routing = Routing { store.settings.value }
        val t = store.trip(tripId) ?: return
        sounds?.close(); sounds = Sounds(app, t.mode == TravelMode.WALK) { store.settings.value }
        store.driving = tripId to day; weatherAt = 0; weatherTold.clear()
        if (day in t.paused) store.editTrip(tripId) { it.copy(paused = it.paused - day) }
        lateTold.clear(); last = null
        val set = store.settings.value
        if (t.startedAt[day] == null) {
            // Keep what was planned, so the report can compare it with what happened
            val plan = Timeline.build(t, day, traffic(day, t.mode == TravelMode.WALK)); val zero = dayStart(day)
            fun ms(sec: Double) = zero + (sec * 1000).toLong()
            val by = plan.rows.associateBy { it.stop.id }
            store.editTrip(tripId) { x ->
                x.copy(startedAt = x.startedAt + (day to System.currentTimeMillis()), stops = x.stops.map { s -> by[s.id]?.let { r -> s.copy(plan = Planned(ms(r.arrive), r.driveSec, r.meters)) } ?: s },
                    ends = plan.endArrive?.let { e -> x.endStop(day)?.let { s -> x.ends + (day to s.copy(plan = Planned(ms(e), plan.endDrive, plan.endMeters))) } } ?: x.ends)
            }
        }
        store.editTrip(tripId) { it.copy(vehicle = set.car(it)?.id, driver = set.driver(it)?.id) }
        val done = t.stopsOn(day).lastOrNull { it.departedAt != null }
        fromName = done?.name ?: t.startOn(day)?.name ?: "Start"
        if (next(tripId, day)) ContextCompat.startForegroundService(app, Intent(app, NavService::class.java))
    }

    /** Moves on to the next open stop. Returns false when the day is finished. */
    private fun next(tripId: String, day: Long): Boolean {
        val t = store.trip(tripId) ?: return false
        val list = t.stopsOn(day).filter { !it.leftOut }
        val s = list.firstOrNull { !it.closed } ?: if (t.headingBack(day)) t.endStop(day) else null
        job?.cancel(); engine = null; limits = emptyList(); overSince = 0; overTold = false; driven = 0.0; legStart = System.currentTimeMillis(); lastRoute = 0
        if (s == null) { stop(); return false }
        val walk = t.mode == TravelMode.WALK
        val kept = store.leg?.takeIf { it.trip == tripId && it.day == day && it.stop == s.id }
        driven = kept?.meters ?: 0.0; meter = RunMeter(walk, kept?.run ?: Run(0.0, 0.0, 0.0))
        // The order may have changed since the start: compare with the leg that is really being driven
        if (s.arrivedAt == null) {
            val now = Timeline.build(t, day, traffic(day, walk), dayStart(day), (System.currentTimeMillis() - dayStart(day)) / 1000.0); val r = now.rows.firstOrNull { it.stop.id == s.id }
            val drive = if (s.id == END) now.endDrive else r?.driveSec; val m = if (s.id == END) now.endMeters else r?.meters; val arrive = if (s.id == END) now.endArrive else r?.arrive
            if (drive != null && m != null && arrive != null) editStop(tripId, day, s.id) { it.copy(plan = Planned(it.plan?.arrive ?: (dayStart(day) + (arrive * 1000).toLong()), drive, m)) }
        }
        _state.value = NavState(tripId, day, s.id, t.mode == TravelMode.WALK, if (s.id == END) list.size else list.indexOf(s) + 1, list.size, pos = last?.let { LatLng(it.latitude, it.longitude) }, arrived = s.arrivedAt != null)
        last?.let { if (s.arrivedAt == null) reroute(LatLng(it.latitude, it.longitude)) }
        return true
    }

    fun onLocation(l: Location) {
        val st = _state.value ?: return
        val p = LatLng(l.latitude, l.longitude)
        val prev = last
        if (prev != null && l.accuracy < 40) {
            val d = prev.distanceTo(l)
            // Ignore jitter while standing still and jumps after losing the signal in a garage or tunnel
            if (d > 8 && d < 5000) { driven += d; last = l }
        } else if (l.accuracy < 60 || prev == null) last = l
        if (!st.arrived) {
            meter.add(p, if (l.hasSpeed()) l.speed.toDouble() else null, l.accuracy.toDouble(), l.elapsedRealtimeNanos / 1_000_000, st.limit)
            if (System.currentTimeMillis() - savedAt > 15_000) { savedAt = System.currentTimeMillis(); keepLeg(st) }
        }
        if (st.arrived) { _state.update { it?.copy(pos = p) }; return }
        val e = engine
        if (e == null) {
            _state.update { it?.copy(pos = p) }
            if (job?.isActive != true && System.currentTimeMillis() - lastRoute > 8000) reroute(p)
            return
        }
        val g = e.update(p, l.accuracy.toDouble(), if (l.hasSpeed()) l.speed.toDouble() else 0.0, System.currentTimeMillis())
        g.alerts.forEach { sounds?.alert(it, g) }
        val sec = g.remainingSec * traffic(st.day).at((System.currentTimeMillis() - dayStart(LocalDate.now().toEpochDay())) / 1000.0)
        val eta = System.currentTimeMillis() + (sec * 1000).toLong()
        _state.update { it?.copy(progress = g, pos = p, bearing = if (l.hasBearing()) l.bearing else it.bearing, arriveAt = eta, late = checkLate(st, sec)) }
        checkSpeed(l, g)
        checkWeather(st, p)
        if (g.arrived) arrive()
        else if (g.offRoute && job?.isActive != true && System.currentTimeMillis() - lastRoute > 8000) { sounds?.offRoute(); reroute(p) }
    }

    /** Warns once each time the limit is passed for three seconds; a little over or a moment over is left alone. */
    private fun checkSpeed(l: Location, g: NavProgress) {
        val set = store.settings.value; val whole = _state.value?.leg?.points?.let { total } ?: 0.0
        val lim = if (set.limits) Limits.at(limits, whole - g.remaining) else null
        val kmh = if (l.hasSpeed()) l.speed * 3.6 else 0.0; val now = l.elapsedRealtimeNanos / 1_000_000
        val fast = lim != null && kmh > lim + 5
        if (fast) { if (overSince == 0L) overSince = now } else { overSince = 0; if (lim == null || kmh < lim) overTold = false }
        val over = fast && now - overSince >= 3000
        if (over && !overTold) { overTold = true; sounds?.warn(tr("The limit is {0}", lim)) }
        _state.update { it?.copy(limit = lim, over = over, still = l.hasSpeed() && l.speed < 1, tell = it.tell && driven < 150) }
    }
    private var total = 0.0

    fun told() = _state.update { it?.copy(tell = false) }

    private fun keepLeg(st: NavState) { val x = Store.Leg(st.tripId, st.day, st.stopId, driven, meter.run()); scope.launch(Dispatchers.IO) { runCatching { store.leg = x } } }

    private fun traffic(day: Long, walking: Boolean = _state.value?.walking == true): Traffic {
        val s = store.settings.value
        if (walking) return Traffic.NONE
        return Traffic(s.basePercent, s.peakPercent, LocalDate.ofEpochDay(day).dayOfWeek.value <= 5)
    }

    private fun checkLate(st: NavState, legSec: Double): String? {
        val t = store.trip(st.tripId) ?: return null
        val start = dayStart(st.day)
        val d = Timeline.build(t, st.day, traffic(st.day), start, (System.currentTimeMillis() - start) / 1000.0, legSec)
        val r = d.rows.firstOrNull { !it.stop.closed && it.stop.arrivedAt == null && it.late > 60 } ?: return null
        if (lateTold.add(r.stop.id)) sounds?.warn(tr("You are running late"))
        return tr("{0} late for {1}", Fmt.duration(r.late), r.stop.name)
    }

    /** Every 20 minutes: is there bad weather here within the hour, or at the next stop when we get there? */
    private fun checkWeather(st: NavState, here: LatLng) {
        val now = System.currentTimeMillis()
        if (!store.settings.value.weather || now - weatherAt < 20 * 60_000) return
        weatherAt = now
        scope.launch {
            val stop = store.trip(st.tripId)?.target(st.stopId, st.day) ?: return@launch
            val f = withContext(Dispatchers.IO) { weather.forecasts(listOf(here, stop.pos)) }
            val sec = now / 1000
            val there = (_state.value?.arriveAt ?: now) / 1000
            val a = Weather.alarms(listOf(Weather.Spot("", here, sec) to f[0]?.at(sec), Weather.Spot("", here, sec + 3000) to f[0]?.at(sec + 3000), Weather.Spot(stop.name, stop.pos, there) to f[1]?.at(there))).firstOrNull()
            _state.update { it?.copy(weather = a?.let { x -> Say.ahead(x) }) }
            if (a != null && weatherTold.add(a.danger)) sounds?.warn(Say.name(a.danger) + ". " + Say.advice(a.danger))
        }
    }

    private fun reroute(from: LatLng) {
        val st = _state.value ?: return
        val t = store.trip(st.tripId) ?: return
        val s = t.target(st.stopId, st.day) ?: return
        lastRoute = System.currentTimeMillis()
        job = scope.launch {
            val live = withContext(Dispatchers.IO) { routing.route(listOf(from, s.pos), st.walking)?.firstOrNull() }
            val leg = (live ?: withContext(Dispatchers.IO) { savedLeg(st, from) })?.let { if (st.walking) Walk.calm(it) else it }
            if (leg == null || leg.points.size < 2) {
                _state.update { if (it?.stopId == st.stopId) it.copy(offline = true, progress = null, leg = null, arriveAt = null) else it }
                engine = null
                return@launch
            }
            if (_state.value?.stopId != st.stopId) return@launch
            // Keep a working route instead of swapping it for an old one
            if (live == null && engine != null) return@launch
            engine = NavEngine(leg, st.walking); limits = emptyList(); total = leg.points.zipWithNext { a, b -> Geo.distance(a, b) }.sum()
            if (!st.walking && store.settings.value.limits) scope.launch {
                val l = runCatching { withContext(Dispatchers.IO) { SpeedLimits.of(leg) } }.onFailure { android.util.Log.w("Routing", "limits: $it") }.getOrDefault(emptyList())
                if (_state.value?.leg === leg) limits = l
            }
            _state.update { it?.copy(leg = leg, offline = live == null) }
            last?.let { onLocation(it) }
        }
    }

    /** The leg stored when the route was planned, if we are close enough to join it. */
    private fun savedLeg(st: NavState, from: LatLng): RouteLeg? {
        val r = store.route(st.tripId, st.day) ?: return null
        val i = r.ids.indexOf(st.stopId); if (i < 1) return null
        val leg = r.legs.getOrNull(i - 1) ?: return null
        return leg.takeIf { l -> l.points.any { Geo.distance(it, from) < 150 } }
    }

    private fun editStop(f: (Stop) -> Stop) {
        val st = _state.value ?: return
        editStop(st.tripId, st.day, st.stopId, f)
    }

    private fun editStop(trip: String, day: Long, id: String, f: (Stop) -> Stop) = store.editTrip(trip) { t ->
        if (id == END) t.endStop(day)?.let { t.copy(ends = t.ends + (day to f(it))) } ?: t else t.copy(stops = t.stops.map { if (it.id == id) f(it) else it })
    }

    fun arrive() {
        val st = _state.value ?: return
        if (st.arrived) return
        val t = store.trip(st.tripId); val s = t?.target(st.stopId, st.day)
        val now = System.currentTimeMillis()
        editStop { it.copy(arrivedAt = now, drivenMeters = driven, run = meter.run(), arrivedPos = last?.let { l -> LatLng(l.latitude, l.longitude) }) }
        if (s != null && driven > 50) store.addLog(LogEntry(startedAt = legStart, endedAt = now, from = fromName, to = s.name, meters = driven, trip = t.name, walking = st.walking, reason = t.name, vehicle = t.vehicle, driver = t.driver))
        if (s != null) fromName = s.name
        store.leg = null
        _state.update { it?.copy(arrived = true) }
    }

    /** Finished at this stop: record the time and go to the next one. */
    fun done() {
        val st = _state.value ?: return
        arrive()
        val now = System.currentTimeMillis()
        editStop { it.copy(departedAt = now) }
        if (st.home) { stop(); return }
        store.trip(st.tripId)?.let { t -> t.stops.firstOrNull { it.id == st.stopId }?.let { s -> store.addVisit(Visit(name = s.name, pos = s.pos, arrived = s.arrivedAt ?: now, left = now, trip = t.name, note = s.note)) } }
        if (next(st.tripId, st.day)) store.trip(st.tripId)?.target(_state.value!!.stopId, st.day)?.let { n -> if (!_state.value!!.home && store.settings.value.tell != Tell.OFF && PlaceParser.whatsappNumber(n.phone) != null) _state.update { it?.copy(tell = true) } }
    }

    fun skip() {
        val st = _state.value ?: return
        if (st.home) { stop(); return }
        editStop { it.copy(skipped = true) }
        // The road so far counts towards the next stop, so no kilometres go missing
        carry { next(st.tripId, st.day) }
    }

    private fun carry(f: () -> Boolean) { val here = _state.value?.arrived != true; val d = driven; val t0 = legStart; val m = meter; if (f() && here) { driven = d; legStart = t0; meter = m } }

    /** Plans were changed while driving: follow the new order. */
    fun refresh(force: Boolean = false) {
        val st = _state.value ?: return
        val open = store.trip(st.tripId)?.stopsOn(st.day)?.filter { !it.leftOut } ?: return
        if (force) { next(st.tripId, st.day); return }
        if (st.arrived) return
        val s = open.firstOrNull { !it.closed }
        if (s == null && st.home) return
        // Same next stop: keep the route that is already running, only the counter can change
        if (s?.id == st.stopId) _state.update { it?.copy(number = open.indexOf(s) + 1, count = open.size) } else { carry { next(st.tripId, st.day) } }
    }

    /**
     * Ends navigation for today without a resume: the road driven since the last stop goes into the logbook,
     * so no kilometres are lost when the rest moves to another day or the route ends.
     */
    fun halt() {
        val st = _state.value ?: return
        val t = store.trip(st.tripId)
        if (t != null && !st.arrived && driven > 50) {
            val road = st.progress?.road?.takeIf { it.isNotBlank() }
            store.addLog(LogEntry(startedAt = legStart, endedAt = System.currentTimeMillis(), from = fromName, to = road?.let { tr("Near {0}", it) } ?: tr("Stopped on the way"), meters = driven, trip = t.name, walking = st.walking, reason = t.name, vehicle = t.vehicle, driver = t.driver))
        }
        driven = 0.0; store.leg = null; stop()
    }

    fun stop() {
        _state.value?.let { if (!it.arrived && driven > 50) store.leg = Store.Leg(it.tripId, it.day, it.stopId, driven, meter.run()) }
        job?.cancel(); engine = null; sounds?.close(); sounds = null; _state.value = null; last = null
        if (::store.isInitialized) store.driving = null
        // The service watches the state and stops itself. Stopping it from here could hit it before it has started.
    }
}
