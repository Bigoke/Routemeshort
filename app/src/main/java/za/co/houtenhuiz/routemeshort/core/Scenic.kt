package za.co.houtenhuiz.routemeshort.core

enum class ScenicKind { SCENIC, WINE }

/** One place on a ready-made route. [night] means you can sleep there, [pass] that you drive through without stopping long. */
data class ScenicStop(
    val name: String, val pos: LatLng, val visit: Int = 30, val night: Boolean = false, val pass: Boolean = false, val wine: Boolean = false,
    val note: String = "", val noteAf: String = "",
)

/** A ready-made tourist route, such as the Garden Route or a wine valley, from the routes file. */
data class Scenic(
    val id: String, val name: String, val region: String, val kind: ScenicKind, val days: Int,
    val about: String, val aboutAf: String = "", val season: String, val seasonAf: String = "", val stops: List<ScenicStop>,
) {
    /** Roughly how far by road: roads wind, so a quarter more than straight lines. */
    val meters: Double get() = ScenicPlanner.straight(stops) * 1.25
    val wine get() = kind == ScenicKind.WINE
}

/** The routes file: a version number so the app only ever moves to a newer one, and the routes. */
data class ScenicBook(val version: Int, val updated: String, val routes: List<Scenic>)

object ScenicPlanner {
    fun straight(stops: List<ScenicStop>) = stops.zipWithNext().sumOf { (a, b) -> Geo.distance(a.pos, b.pos) }

    /**
     * Which stops end a day, for a route of [days] days: days − 1 of them, chosen from the places you can sleep,
     * as close as possible to an equal share of driving and visiting each day. Falls back to any stop when there are too few.
     */
    fun nights(stops: List<ScenicStop>, days: Int): List<Int> {
        val n = stops.size
        val d = days.coerceIn(1, maxOf(1, n))
        if (d <= 1 || n < 2) return emptyList()
        // Minutes from the start until you leave each stop: winding roads at about 60 km/h, plus the time at each stop
        val at = DoubleArray(n); at[0] = stops[0].visit.toDouble()
        for (i in 1 until n) at[i] = at[i - 1] + Geo.distance(stops[i - 1].pos, stops[i].pos) * 1.25 / 1000.0 + stops[i].visit
        val total = at[n - 1].takeIf { it > 0 } ?: (n - 1).toDouble().also { for (i in 0 until n) at[i] = i.toDouble() }
        // A night can't be the last stop (that is where the trip ends anyway) nor the first
        var pool = (1 until n - 1).filter { stops[it].night }
        if (pool.size < d - 1) pool = (1 until n - 1).toList()
        if (pool.size < d - 1) return pool
        val picks = ArrayList<Int>()
        for (k in 1 until d) {
            val target = total * k / d
            val left = d - 1 - k // nights still to place after this one
            val room = pool.filter { p -> (picks.lastOrNull() ?: 0) < p && pool.count { it > p } >= left }
            picks += room.minBy { kotlin.math.abs(at[it] - target) }
        }
        return picks
    }

    /** The day (0 = first) each stop falls on: a night stop ends its day, the next stop starts the next. */
    fun split(stops: List<ScenicStop>, days: Int): List<Int> {
        val nights = nights(stops, days)
        return stops.indices.map { i -> nights.count { it < i } }
    }
}
