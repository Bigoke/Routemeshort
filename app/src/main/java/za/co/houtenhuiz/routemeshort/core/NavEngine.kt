package za.co.houtenhuiz.routemeshort.core

import kotlin.math.max

enum class Alert { FAR, NEAR, TURN, ARRIVED }

data class NavProgress(
    val turn: Turn,
    val exit: Int,
    val street: String,
    val toTurn: Double,
    val remaining: Double,
    val remainingSec: Double,
    val offRoute: Boolean,
    val arrived: Boolean,
    val alerts: List<Alert>,
    /** The road you are on now; [street] is the one after the turn. */
    val road: String = "",
)

/** Follows one leg of a route from GPS fixes. No Android code, so it can be tested on its own. */
class NavEngine(private val leg: RouteLeg, private val walking: Boolean) {
    private val pts = leg.points
    private val cum = DoubleArray(pts.size)
    private val total: Double
    private val stepStart: DoubleArray
    private val stepSec: DoubleArray
    private var along = 0.0
    private var offCount = 0
    private var offSince = 0L
    private var started = false
    private var arrived = false
    private val fired = HashSet<Pair<Int, Alert>>()

    init {
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + Geo.distance(pts[i - 1], pts[i])
        total = if (cum.isEmpty()) 0.0 else cum.last()
        stepStart = DoubleArray(leg.steps.size) { if (pts.isEmpty()) 0.0 else cum[leg.steps[it].startIndex.coerceIn(0, pts.size - 1)] }
        stepSec = DoubleArray(leg.steps.size) { leg.steps[it].seconds }
    }

    private fun snap(p: LatLng, lo: Double, hi: Double): Pair<Double, Double>? {
        var bestD = Double.MAX_VALUE; var bestA = 0.0
        for (i in 1 until pts.size) {
            if (cum[i] < lo || cum[i - 1] > hi) continue
            val (d, t) = Geo.toSegment(p, pts[i - 1], pts[i])
            if (d < bestD) { bestD = d; bestA = cum[i - 1] + t * (cum[i] - cum[i - 1]) }
        }
        return if (bestD == Double.MAX_VALUE) null else bestD to bestA
    }

    fun update(p: LatLng, accuracy: Double, speed: Double, nowMs: Long): NavProgress {
        val limit = max(if (walking) 30.0 else 45.0, minOf(accuracy * 1.5, 90.0))
        val dest = pts.lastOrNull() ?: p
        // Look close to the last known place first, so a road that doubles back does not jump ahead
        val ahead = max(250.0, speed * 15)
        var s = snap(p, along - 40, along + ahead)
        if (s == null || s.first > limit) {
            val g = snap(p, 0.0, total)
            if (g != null && (s == null || g.first < s.first) && g.first <= limit) s = g
        }
        if (s != null && s.first <= limit) {
            along = if (started) max(s.second, along - 40) else s.second
            started = true; offCount = 0
        } else if (accuracy <= 60) {
            if (offCount++ == 0) offSince = nowMs
        }
        val off = offCount >= 3 && nowMs - offSince >= (if (walking) 8000 else 4000)

        val remaining = max(0.0, total - along)
        val near = if (walking) 15.0 else 30.0
        val straight = Geo.distance(p, dest)
        if (!arrived && ((started && remaining < near) || straight < near)) arrived = true

        // The next manoeuvre is the first step that starts ahead of us
        var k = leg.steps.indices.firstOrNull { it > 0 && stepStart[it] > along + 3 } ?: (leg.steps.size - 1)
        if (k < 0) k = 0
        // Going straight on is not worth a screen change or a sound
        while (k < leg.steps.size - 1 && leg.steps[k].turn == Turn.STRAIGHT) k++
        val step = leg.steps.getOrNull(k)
        val toTurn = if (step == null) remaining else max(0.0, stepStart[k] - along)

        val alerts = ArrayList<Alert>()
        if (arrived) {
            if (fired.add(-1 to Alert.ARRIVED)) alerts += Alert.ARRIVED
        } else if (step != null && started && !off) {
            val fast = speed > 22
            val far = if (walking) 0.0 else if (fast) 1200.0 else 500.0
            val close = if (walking) 30.0 else if (fast) 400.0 else 150.0
            val now = if (walking) 10.0 else max(25.0, speed * 2.5)
            val a = when { toTurn <= now -> Alert.TURN; toTurn <= close -> Alert.NEAR; toTurn <= far -> Alert.FAR; else -> null }
            if (a != null && step.turn != Turn.ARRIVE && (k to a) !in fired) {
                // A later alert replaces the earlier ones that were skipped
                for (x in Alert.entries) if (x <= a) fired += k to x
                alerts += a
            }
        }

        val road = leg.steps.indices.lastOrNull { stepStart[it] <= along + 3 && leg.steps[it].street.isNotBlank() }?.let { leg.steps[it].street } ?: ""
        var secLeft = 0.0
        for (i in leg.steps.indices) {
            val b = if (i + 1 < leg.steps.size) stepStart[i + 1] else total
            val len = b - stepStart[i]
            if (b <= along) continue
            secLeft += if (len <= 0) 0.0 else stepSec[i] * ((b - max(along, stepStart[i])) / len)
        }
        return NavProgress(step?.turn ?: Turn.STRAIGHT, step?.exit ?: 0, step?.street ?: "", toTurn, remaining, secLeft, off && !arrived, arrived, alerts, road)
    }
}
