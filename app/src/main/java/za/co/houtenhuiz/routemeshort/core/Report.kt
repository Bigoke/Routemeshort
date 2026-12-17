package za.co.houtenhuiz.routemeshort.core

/** What was planned for the drive to a stop. Kept from the moment it starts, so later changes can't rewrite it. */
data class Planned(val arrive: Long, val drive: Double, val meters: Double)

/** What the phone measured on the way: seconds on the road, seconds really moving, the top speed in km/h, and seconds clearly above a known limit. */
data class Run(val drive: Double, val moving: Double, val top: Double, val over: Double = 0.0)

/** Adds up one drive from the GPS positions. */
class RunMeter(private val walking: Boolean, start: Run = Run(0.0, 0.0, 0.0)) {
    var drive = start.drive; private set
    var moving = start.moving; private set
    var top = start.top; private set
    var over = start.over; private set
    private var at: LatLng? = null; private var ms = 0L; private var before = 0.0

    /** @param speed metres per second, or null when the phone doesn't know it */
    fun add(p: LatLng, speed: Double?, accuracy: Double, timeMs: Long, limit: Int? = null) {
        val old = at
        if (old != null && timeMs > ms) {
            val dt = (timeMs - ms) / 1000.0; drive += dt
            val v = speed ?: (Geo.distance(old, p) / dt)
            if (v > if (walking) 0.4 else 1.0) moving += dt
            if (limit != null && speed != null && speed * 3.6 > limit + 5) over += dt
            // One odd reading is not a top speed: it must hold for two readings in a row
            if (speed != null && accuracy <= 25 && speed < 70) { top = maxOf(top, minOf(before, speed) * 3.6); before = speed } else before = 0.0
        }
        at = p; ms = timeMs
    }
    fun run() = Run(drive, moving, top, over)
}

data class ReportLeg(
    val stop: Stop, val number: Int, val end: Boolean,
    val planArrive: Long?, val arrived: Long?, val left: Long?,
    val planDrive: Double?, val drive: Double?, val planMeters: Double?, val meters: Double?,
    val run: Run?, val planVisit: Double, val visit: Double?,
) {
    /** Seconds after the planned arrival; below zero is early. */
    val diff get() = if (planArrive != null && arrived != null) (arrived - planArrive) / 1000.0 else null
    /** Kept the promised arrival window, or came within ten minutes of the plan when there was none. */
    fun onTime(dayStart: Long): Boolean? = if (arrived == null || end) null else if (stop.to != null) arrived <= dayStart + stop.to * 60_000L + 59_999 else diff?.let { it <= 600 }
    val average get() = speed(meters, drive)
}

/** Average in km/h; null for a drive too short to say anything about. */
fun speed(meters: Double?, seconds: Double?): Double? = if (meters == null || seconds == null || meters < 50 || seconds < 5) null else meters / seconds * 3.6

data class TravelReport(val started: Long?, val finished: Long?, val legs: List<ReportLeg>, val planStops: Int, val skipped: List<Stop>, val open: List<Stop>, val onTime: Int, val judged: Int) {
    private val done = legs.filter { it.arrived != null }
    val visited get() = done.count { !it.end }
    val meters get() = done.sumOf { it.meters ?: 0.0 }
    val planMeters get() = done.sumOf { it.planMeters ?: 0.0 }
    val drive get() = done.sumOf { it.drive ?: 0.0 }
    val planDrive get() = done.sumOf { it.planDrive ?: 0.0 }
    val visit get() = done.sumOf { it.visit ?: 0.0 }
    val planVisit get() = done.filter { it.visit != null }.sumOf { it.planVisit }
    val moving get() = done.sumOf { it.run?.moving ?: 0.0 }
    val standing get() = done.sumOf { l -> l.run?.let { (it.drive - it.moving).coerceAtLeast(0.0) } ?: 0.0 }
    val over get() = done.sumOf { it.run?.over ?: 0.0 }
    val average get() = speed(meters, drive)
    val movingAverage get() = speed(done.filter { it.run != null }.sumOf { it.meters ?: 0.0 }, moving)
    val top get() = done.maxOfOrNull { it.run?.top ?: 0.0 }?.takeIf { it > 0 }
    val out get() = if (started != null && finished != null) (finished - started) / 1000.0 else null
    /** The stop that cost the most time against the plan. */
    val slowest get() = done.filter { it.visit != null }.maxByOrNull { it.visit!! - it.planVisit }?.takeIf { it.visit!! - it.planVisit > 300 }
}

object Reports {
    fun build(t: Trip, day: Long, dayStart: Long): TravelReport {
        val all = t.stopsOn(day); val active = all.filter { it.active }
        val rows = active + listOfNotNull(t.ends[day])
        val legs = rows.mapIndexed { i, s ->
            ReportLeg(
                s, i + 1, s.id == END, s.plan?.arrive, s.arrivedAt, s.departedAt,
                s.plan?.drive, s.run?.drive, s.plan?.meters, if (s.arrivedAt != null && s.run != null) s.drivenMeters else null,
                s.run, s.visitMin * 60.0, if (s.arrivedAt != null && s.departedAt != null && s.id != END) (s.departedAt - s.arrivedAt) / 1000.0 else null,
            )
        }
        val judged = legs.mapNotNull { it.onTime(dayStart) }
        return TravelReport(t.startedAt[day], legs.filter { it.arrived != null }.maxOfOrNull { it.left ?: it.arrived!! }, legs, all.size, all.filter { it.skipped }, active.filter { it.arrivedAt == null }, judged.count { it }, judged.size)
    }

    fun workbook(t: Trip, day: Long, r: TravelReport, v: Vehicle?, d: Driver?, time: (Long) -> String): ByteArray {
        val b = SheetWriter::Bold
        fun min(s: Double?) = s?.let { Math.round(it / 6) / 10.0 }
        fun km(m: Double?) = m?.let { Math.round(it / 100) / 10.0 }
        fun one(x: Double?) = x?.let { Math.round(it * 10) / 10.0 }
        val sum = listOf(
            listOf(b("Travel report")), listOf("Route", t.name), listOf("Date", java.time.LocalDate.ofEpochDay(day)),
            listOf("Driver", d?.name), listOf("Employee number", d?.staff), listOf("Vehicle", v?.full?.ifBlank { v.title }), listOf("Registration", v?.reg), emptyList(),
            listOf(null, b("Planned"), b("Actual")), listOf("Distance (km)", km(r.planMeters), km(r.meters)), listOf("Driving (min)", min(r.planDrive), min(r.drive)), listOf("At stops (min)", min(r.planVisit), min(r.visit)), emptyList(),
            listOf("Planned start", Fmt.clockMin(t.departMin)), listOf("Started", r.started?.let(time)), listOf("Finished", r.finished?.let(time)), listOf("Stops visited", r.visited.toDouble()), listOf("Stops skipped", r.skipped.size.toDouble()), listOf("On time", "${r.onTime} / ${r.judged}"),
            listOf("Average speed (km/h)", one(r.average)), listOf("Average while moving (km/h)", one(r.movingAverage)), listOf("Top speed (km/h)", one(r.top)), listOf("Standing in traffic (min)", min(r.standing)), listOf("Above a known speed limit (min)", min(r.over)),
            listOf("Fuel, estimated (l or kWh)", one(v?.used(r.meters))), listOf("Fuel cost, estimated (R)", one(v?.cost(r.meters))), emptyList(), listOf("Made with Route Me Short by Houtenhuiz Development Studio."),
        )
        val rows = listOf(listOf("No.", "Stop", "Address", "Planned arrival", "Arrived", "Difference (min)", "Left", "Planned km", "Actual km", "Planned drive (min)", "Actual drive (min)", "Average km/h", "Top km/h", "Planned visit (min)", "Actual visit (min)").map { b(it) }) +
            r.legs.map { l -> listOf(l.number.toDouble(), l.stop.name, l.stop.address, l.planArrive?.let(time), l.arrived?.let(time), min(l.diff), l.left?.takeIf { !l.end }?.let(time), km(l.planMeters), km(l.meters), min(l.planDrive), min(l.drive), one(l.average), one(l.run?.top), if (l.end) null else min(l.planVisit), min(l.visit)) }
        return SheetWriter().sheet("Summary", listOf(30, 22, 14), sum).sheet("Stops", listOf(6, 30, 34, 14, 10, 14, 10, 11, 10, 17, 16, 13, 10, 17, 16), rows).bytes()
    }
}
