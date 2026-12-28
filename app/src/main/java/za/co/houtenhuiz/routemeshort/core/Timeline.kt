package za.co.houtenhuiz.routemeshort.core

import kotlin.math.max

/** All times are seconds after midnight of the day being planned. */
data class Row(
    val stop: Stop,
    val driveSec: Double,
    val meters: Double,
    val estimated: Boolean,
    val arrive: Double,
    val wait: Double,
    val depart: Double,
    val late: Double,
)

data class DayTimeline(
    val start: Double,
    val rows: List<Row>,
    val endArrive: Double?,
    val endDrive: Double,
    val endMeters: Double,
    val totalMeters: Double,
    val totalDrive: Double,
    val finish: Double,
    val estimated: Boolean,
)

object Timeline {
    /**
     * @param dayStartMs epoch ms of midnight, used to convert actual arrival times
     * @param nowSec current time for a trip that is under way, or null while only planning
     * @param nextLegSec live travel time to the next open stop from the phone's position, when known
     */
    fun build(
        trip: Trip, day: Long, traffic: Traffic,
        dayStartMs: Long = 0, nowSec: Double? = null, nextLegSec: Double? = null,
    ): DayTimeline {
        val walking = trip.mode == TravelMode.WALK
        val stops = trip.stopsOn(day).filter { it.active }
        fun leg(aId: String, a: LatLng?, bId: String, b: LatLng): LegCost {
            trip.legs[legKey(aId, bId)]?.let { return it }
            if (a == null) return LegCost(0.0, 0.0, true)
            return LegCost(Geo.estimateSeconds(a, b, walking), Geo.estimateMeters(a, b), true)
        }
        fun actual(ms: Long) = (ms - dayStartMs) / 1000.0

        val started = trip.startedAt[day]
        val start = started?.let { actual(it) } ?: (trip.departMin * 60.0)
        var t = start
        var prevId = START; var prev = trip.startOn(day)?.pos
        var meters = 0.0; var drive = 0.0; var est = false; var nextOpen = true
        val rows = stops.map { s ->
            val l = leg(prevId, prev, s.id, s.pos)
            var d = l.seconds * traffic.at(t)
            val arrive: Double
            if (s.arrivedAt != null) {
                arrive = actual(s.arrivedAt)
                d = max(0.0, arrive - t)
            } else if (nextOpen && started != null && nowSec != null) {
                val left = max(t, nowSec)
                arrive = if (nextLegSec != null) nowSec + nextLegSec else left + if (nowSec > t) max(60.0, t + d - nowSec) else d
            } else arrive = t + d
            if (s.departedAt == null) nextOpen = false
            val wait = if (s.arrivedAt == null) max(0.0, (s.from ?: 0) * 60.0 - arrive) else 0.0
            val depart = when {
                s.departedAt != null -> actual(s.departedAt)
                s.arrivedAt != null -> max(arrive + s.visitMin * 60.0, nowSec ?: 0.0)
                else -> arrive + wait + s.visitMin * 60.0
            }
            val late = s.to?.let { max(0.0, arrive - it * 60.0) } ?: 0.0
            meters += l.meters; drive += d; est = est || l.estimated
            t = depart; prevId = s.id; prev = s.pos
            Row(s, d, l.meters, l.estimated, arrive, wait, depart, late)
        }
        val endPos = trip.endPos()
        var endArrive: Double? = null; var endDrive = 0.0; var endMeters = 0.0
        if (endPos != null && rows.isNotEmpty()) {
            val l = leg(prevId, prev, END, endPos)
            endDrive = l.seconds * traffic.at(t); endMeters = l.meters
            val came = trip.ends[day]?.arrivedAt
            endArrive = if (came != null) actual(came).also { endDrive = max(0.0, it - t) }
                else if (nextOpen && started != null && nowSec != null) nowSec + (nextLegSec ?: max(60.0, t + endDrive - nowSec)) else t + endDrive
            meters += l.meters; drive += endDrive; est = est || l.estimated
            t = endArrive
        }
        return DayTimeline(start, rows, endArrive, endDrive, endMeters, meters, drive, t, est)
    }
}

object Fmt {
    fun clock(sec: Double): String {
        val m = Math.round(sec / 60.0).toInt()
        val d = Math.floorDiv(m, 1440)
        val x = Math.floorMod(m, 1440)
        return "%02d:%02d".format(x / 60, x % 60) + if (d > 0) " +$d" else ""
    }
    fun clockMin(min: Int) = "%02d:%02d".format(min / 60, min % 60)
    fun duration(sec: Double): String {
        val m = Math.round(sec / 60.0).toInt()
        return when { m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" }
    }
    fun km(m: Double): String = if (m < 1000) "${Math.round(m / 10) * 10} m" else if (m < 100_000) "%.1f km".format(java.util.Locale.US, m / 1000) else "${Math.round(m / 1000)} km"
    /** Distance as shown while navigating: rounded so it does not flicker. */
    fun nav(m: Double): String = when {
        m < 20 -> "Now"
        m < 300 -> "${Math.round(m / 10) * 10} m"
        m < 1000 -> "${Math.round(m / 50) * 50} m"
        m < 10_000 -> "%.1f km".format(java.util.Locale.US, m / 1000)
        else -> "${Math.round(m / 1000)} km"
    }.replace("1000 m", "1.0 km")
}
