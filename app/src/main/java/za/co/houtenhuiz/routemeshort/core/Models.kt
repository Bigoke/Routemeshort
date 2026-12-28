package za.co.houtenhuiz.routemeshort.core

import java.util.UUID

enum class TravelMode { DRIVE, WALK }
enum class Lock { NONE, FIRST, LAST, POSITION }
enum class EndMode { LAST_STOP, RETURN, PLACE }

data class CustomField(val name: String, val value: String)
data class Tick(val text: String, val done: Boolean = false)
data class Parcel(val code: String, val done: Boolean = false)

/** Times of day are minutes after midnight, dates are epoch days, actual times are epoch milliseconds. */
data class Stop(
    val id: String = newId(),
    val name: String,
    val address: String = "",
    val pos: LatLng,
    val approx: Boolean = false,
    val visitMin: Int = 15,
    val from: Int? = null,
    val to: Int? = null,
    val date: Long? = null,
    val optional: Boolean = false,
    val lock: Lock = Lock.NONE,
    val lockPos: Int = 1,
    val contact: String = "",
    val phone: String = "",
    val note: String = "",
    val remind: Boolean = false,
    val custom: List<CustomField> = emptyList(),
    val photo: String? = null,
    val leftOut: Boolean = false,
    val arrivedAt: Long? = null,
    val departedAt: Long? = null,
    val skipped: Boolean = false,
    val drivenMeters: Double = 0.0,
    val email: String = "",
    val ticks: List<Tick> = emptyList(),
    val parcels: List<Parcel> = emptyList(),
    /** File names of proof-of-visit pictures and the signature. */
    val proof: List<String> = emptyList(),
    val signature: String? = null,
    val signedBy: String = "",
    val arrivedPos: LatLng? = null,
    val plan: Planned? = null,
    val run: Run? = null,
    /** Weight of the load for this stop in kg. */
    val load: Double = 0.0,
    /** A booked time (minutes after midnight) and how many minutes before it to be there. Sets the arrival window. */
    val booked: Int? = null,
    val early: Int = 10,
) {
    val closed get() = departedAt != null || skipped
    val active get() = !leftOut && !skipped
    /** A clean copy for a new trip: the plan stays, everything that happened is removed. */
    fun fresh() = copy(
        id = newId(), arrivedAt = null, departedAt = null, skipped = false, leftOut = false, drivenMeters = 0.0,
        proof = emptyList(), signature = null, signedBy = "", arrivedPos = null, plan = null, run = null, parcels = emptyList(), ticks = ticks.map { it.copy(done = false) },
    )
}

data class Place(
    val id: String = newId(),
    val name: String,
    val address: String = "",
    val pos: LatLng,
    val contact: String = "",
    val phone: String = "",
    val note: String = "",
    val uses: Int = 1,
    val email: String = "",
)

data class LegCost(val seconds: Double, val meters: Double, val estimated: Boolean = false)

data class Trip(
    val id: String = newId(),
    val name: String,
    val date: Long,
    val departMin: Int = 8 * 60,
    val mode: TravelMode = TravelMode.DRIVE,
    /** null = use the phone's current location when optimising */
    val start: Place? = null,
    val endMode: EndMode = EndMode.LAST_STOP,
    val end: Place? = null,
    val finishBy: Int? = null,
    val stops: List<Stop> = emptyList(),
    val legs: Map<String, LegCost> = emptyMap(),
    /** Days (epoch day) whose order is up to date. */
    val optimised: Set<Long> = emptySet(),
    val startedAt: Map<Long, Long> = emptyMap(),
    val repeat: Repeat? = null,
    /** Trips made by the same repeating route share this. */
    val series: String? = null,
    /** null = the usual vehicle and driver; filled in when the drive starts. */
    val vehicle: String? = null,
    val driver: String? = null,
    /** The drive to the end point, per day, recorded like a stop. */
    val ends: Map<Long, Stop> = emptyMap(),
    /** A touring route: each day after the first starts where the day before ended, at the night's stop. */
    val chain: Boolean = false,
    /** The ready-made route this was made from, if any. */
    val scenic: String? = null,
    /** Days put on hold part way, to carry on later. */
    val paused: Set<Long> = emptySet(),
) {
    fun dayOf(s: Stop) = s.date ?: date
    fun days(): List<Long> = stops.map { dayOf(it) }.distinct().sorted().ifEmpty { listOf(date) }
    fun stopsOn(day: Long) = stops.filter { dayOf(it) == day }
    /** Where a day starts: the start point, or on a touring route the last stop of the day before. */
    fun startOn(day: Long): Place? {
        if (!chain) return start
        val before = days().filter { it < day }.maxOrNull() ?: return start
        val s = stopsOn(before).lastOrNull { it.active } ?: return start
        return Place(id = "night-$before", name = s.name, address = s.address, pos = s.pos)
    }
    fun endPos(): LatLng? = when (endMode) {
        EndMode.LAST_STOP -> null
        EndMode.RETURN -> start?.pos
        EndMode.PLACE -> end?.pos
    }
}

/** The end point as a stop, when the route has one that isn't simply the last stop. */
fun Trip.endStop(day: Long): Stop? = ends[day] ?: endPos()?.let { p ->
    val e = if (endMode == EndMode.RETURN) start else end
    Stop(id = END, name = e?.name.orEmpty(), address = e?.address.orEmpty(), pos = p, visitMin = 0)
}
fun Trip.target(id: String, day: Long): Stop? = if (id == END) endStop(day) else stops.firstOrNull { it.id == id }
/** All stops are done, but the drive to the end point isn't. */
fun Trip.headingBack(day: Long) = endPos() != null && ends[day]?.arrivedAt == null && stopsOn(day).let { l -> l.any { it.departedAt != null } && l.none { !it.closed && !it.leftOut } }

/** Books the stop for a fixed time: you arrive [early] minutes before it, and the planner keeps that time. */
fun Stop.book(at: Int?, early: Int = this.early): Stop = if (at == null) copy(booked = null, from = null, to = null) else (at - early).coerceAtLeast(0).let { t -> copy(booked = at, early = early, from = t, to = t) }

const val START = "start"
const val END = "end"
fun legKey(a: String, b: String) = "$a>$b"
fun newId(): String = UUID.randomUUID().toString().take(12)

/** What happens at the start of a step. */
enum class Turn {
    STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT,
    UTURN, ROUNDABOUT, DEPART, ARRIVE
}

data class Step(
    val turn: Turn,
    val street: String,
    val exit: Int,
    val startIndex: Int,
    val meters: Double,
    val seconds: Double,
)

data class RouteLeg(val points: List<LatLng>, val steps: List<Step>, val meters: Double, val seconds: Double)
