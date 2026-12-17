package za.co.houtenhuiz.routemeshort.core

import java.util.UUID

enum class TravelMode { DRIVE, WALK }
enum class Lock { NONE, FIRST, LAST, POSITION }
enum class EndMode { LAST_STOP, RETURN, PLACE }

data class CustomField(val name: String, val value: String)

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
) {
    val closed get() = departedAt != null || skipped
    val active get() = !leftOut && !skipped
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
) {
    fun dayOf(s: Stop) = s.date ?: date
    fun days(): List<Long> = stops.map { dayOf(it) }.distinct().sorted().ifEmpty { listOf(date) }
    fun stopsOn(day: Long) = stops.filter { dayOf(it) == day }
    fun endPos(): LatLng? = when (endMode) {
        EndMode.LAST_STOP -> null
        EndMode.RETURN -> start?.pos
        EndMode.PLACE -> end?.pos
    }
}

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
