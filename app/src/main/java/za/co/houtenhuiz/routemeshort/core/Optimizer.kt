package za.co.houtenhuiz.routemeshort.core

import kotlin.math.exp
import kotlin.math.max
import kotlin.random.Random

/**
 * Finds a good visiting order. Index 0 is the start, 1..n are stops, n+1 is the end (if hasEnd).
 * Objective: finish early with little driving, and treat being late for a time window as very expensive.
 */
class Optimizer(
    private val sec: Array<FloatArray>,
    private val n: Int,
    private val hasEnd: Boolean,
    private val startSec: Double,
    private val visitSec: FloatArray,
    private val fromSec: FloatArray,
    private val toSec: FloatArray,
    private val traffic: Traffic = Traffic.NONE,
    /** position (0-based) -> stop index (1-based) */
    private val fixed: Map<Int, Int> = emptyMap(),
    seed: Int = 7,
) {
    data class Result(val order: List<Int>, val cost: Double, val lateSec: Double, val finishSec: Double)

    private val rnd = Random(seed)
    private val full = IntArray(n)
    private val slots = IntArray(n - fixed.size)
    private var lastLate = 0.0
    private var lastFinish = 0.0

    init {
        var k = 0
        for (p in 0 until n) { val f = fixed[p]; if (f != null) full[p] = f else slots[k++] = p }
    }

    private fun cost(free: IntArray): Double {
        for (i in free.indices) full[slots[i]] = free[i]
        var t = startSec; var cur = 0; var drive = 0.0; var late = 0.0; var lateN = 0
        for (p in 0 until n) {
            val s = full[p]
            val d = sec[cur][s] * traffic.at(t)
            drive += d; t += d
            val f = fromSec[s]
            if (t < f) t = f.toDouble()
            val l = t - toSec[s]
            if (l > 0) { late += l; lateN++ }
            t += visitSec[s]
            cur = s
        }
        if (hasEnd) { val d = sec[cur][n + 1] * traffic.at(t); drive += d; t += d }
        lastLate = late; lastFinish = t
        return (t - startSec) + 0.25 * drive + 20 * late + 1800.0 * lateN
    }

    fun solve(budgetMs: Long): Result {
        val deadline = System.nanoTime() + budgetMs * 1_000_000
        val ids = (1..n).filter { it !in fixed.values }
        if (ids.size <= 1) return result(ids.toIntArray())

        var best = improve(nearest(ids), deadline)
        var bestC = cost(best)
        if (ids.any { toSec[it] < Float.MAX_VALUE }) {
            val alt = improve(ids.sortedBy { toSec[it] }.toIntArray(), deadline)
            val c = cost(alt)
            if (c < bestC) { best = alt; bestC = c }
        }

        // Simulated annealing, then a last clean-up
        val m = ids.size
        val begin = System.nanoTime()
        val span = max(1L, deadline - begin - budgetMs * 150_000)
        val cur = best.copyOf(); var curC = bestC
        val tmp = IntArray(m)
        val t0 = max(30.0, bestC / m * 0.5); val t1 = 0.5
        var temp = t0; var it = 0
        while (true) {
            if (it++ and 127 == 0) {
                val x = (System.nanoTime() - begin).toDouble() / span
                if (x >= 1.0) break
                temp = t0 * Math.pow(t1 / t0, x)
            }
            System.arraycopy(cur, 0, tmp, 0, m)
            val a = rnd.nextInt(m); val b = rnd.nextInt(m)
            if (a == b) continue
            when (rnd.nextInt(3)) {
                0 -> reverse(tmp, minOf(a, b), maxOf(a, b))
                1 -> { tmp[a] = cur[b]; tmp[b] = cur[a] }
                else -> move(cur, tmp, a, 1 + rnd.nextInt(3), b, rnd.nextBoolean())
            }
            val c = cost(tmp)
            if (c < curC || rnd.nextDouble() < exp((curC - c) / temp)) {
                System.arraycopy(tmp, 0, cur, 0, m); curC = c
                if (c < bestC - 1e-6) { bestC = c; best = cur.copyOf() }
            }
        }
        val polished = improve(best, System.nanoTime() + budgetMs * 500_000)
        if (cost(polished) < bestC) best = polished
        return result(best)
    }

    private fun result(free: IntArray): Result {
        val c = cost(free)
        return Result(full.toList(), c, lastLate, lastFinish)
    }

    private fun nearest(ids: List<Int>): IntArray {
        val left = ids.toMutableList(); val out = IntArray(ids.size); var cur = 0
        for (k in out.indices) {
            val p = slots[k]
            if (p > 0) cur = fixed[p - 1] ?: if (k > 0) out[k - 1] else 0
            val nx = left.minBy { sec[cur][it] }
            left.remove(nx); out[k] = nx
        }
        return out
    }

    private fun reverse(a: IntArray, i0: Int, j0: Int) {
        var i = i0; var j = j0
        while (i < j) { val t = a[i]; a[i] = a[j]; a[j] = t; i++; j-- }
    }

    /** Copies src to dst with the block [from, from+len) moved so that it starts at position 'to'. */
    private fun move(src: IntArray, dst: IntArray, from: Int, len0: Int, to: Int, flip: Boolean) {
        val m = src.size
        val len = minOf(len0, m - from)
        val at = minOf(to, m - len)
        var r = 0
        for (w in 0 until m) {
            if (w in at until at + len) {
                val k = w - at
                dst[w] = src[from + if (flip) len - 1 - k else k]
            } else {
                if (r == from) r += len
                dst[w] = src[r++]
            }
        }
    }

    private fun improve(start: IntArray, deadline: Long): IntArray {
        val cur = start.copyOf(); val m = cur.size; val tmp = IntArray(m)
        var c = cost(cur); var again = true
        while (again) {
            again = false
            for (i in 0 until m) {
                if (System.nanoTime() > deadline) return cur
                for (j in i + 1 until m) {
                    System.arraycopy(cur, 0, tmp, 0, m); reverse(tmp, i, j)
                    val x = cost(tmp)
                    if (x < c - 1e-6) { System.arraycopy(tmp, 0, cur, 0, m); c = x; again = true }
                }
                for (len in 1..3) if (i + len <= m) for (j in 0..m - len) if (j != i) for (f in 0..1) {
                    if (len == 1 && f == 1) continue
                    move(cur, tmp, i, len, j, f == 1)
                    val x = cost(tmp)
                    if (x < c - 1e-6) { System.arraycopy(tmp, 0, cur, 0, m); c = x; again = true }
                }
            }
        }
        return cur
    }
}

/** Turns a list of stops plus a travel-time table into an ordered day, leaving out optional stops that do not fit. */
object DayPlanner {
    class Plan(val order: List<Stop>, val leftOut: List<Stop>)

    /** sec is indexed: 0 = start, 1..n = stops in the given order, n+1 = end when hasEnd. */
    fun plan(
        stops: List<Stop>, sec: Array<FloatArray>, hasEnd: Boolean,
        startSec: Double, finishBy: Int?, traffic: Traffic, budgetMs: Long,
    ): Plan {
        var idx = stops.indices.toList()
        val out = ArrayList<Stop>()
        var r = run(stops, idx, sec, hasEnd, startSec, traffic, budgetMs)
        fun excess(x: Optimizer.Result) =
            x.lateSec + (finishBy?.let { max(0.0, x.finishSec - it * 60.0) } ?: 0.0)
        while (excess(r) > 1.0) {
            val options = idx.filter { stops[it].optional }
            if (options.isEmpty()) break
            val quick = if (idx.size <= 25) 60L else 150L
            val (drop, res) = options.take(40).map { o ->
                o to run(stops, idx - o, sec, hasEnd, startSec, traffic, quick)
            }.minWith(compareBy({ excess(it.second) }, { it.second.finishSec }))
            if (excess(res) >= excess(r) - 1.0) break
            out += stops[drop]; idx = idx - drop; r = res
        }
        if (out.isNotEmpty()) r = run(stops, idx, sec, hasEnd, startSec, traffic, budgetMs)
        return Plan(r.order.map { stops[idx[it - 1]] }, out)
    }

    private fun run(
        stops: List<Stop>, idx: List<Int>, sec: Array<FloatArray>, hasEnd: Boolean,
        startSec: Double, traffic: Traffic, budgetMs: Long,
    ): Optimizer.Result {
        val n = idx.size
        if (n == 0) return Optimizer.Result(emptyList(), 0.0, 0.0, startSec)
        val map = IntArray(n + 2)
        for (i in 0 until n) map[i + 1] = idx[i] + 1
        map[n + 1] = stops.size + 1
        val size = if (hasEnd) n + 2 else n + 1
        val m = Array(size) { a -> FloatArray(size) { b -> sec[map[a]][map[b]] } }
        val visit = FloatArray(n + 1); val from = FloatArray(n + 1); val to = FloatArray(n + 1)
        for (i in 1..n) {
            val s = stops[idx[i - 1]]
            visit[i] = s.visitMin * 60f
            from[i] = (s.from ?: 0) * 60f
            to[i] = s.to?.let { it * 60f } ?: Float.MAX_VALUE
        }
        return Optimizer(m, n, hasEnd, startSec, visit, from, to, traffic, locks(idx.map { stops[it] })).solve(budgetMs)
    }

    /** Resolves locks to positions; if two stops want the same place the later one gets the nearest free place. */
    fun locks(s: List<Stop>): Map<Int, Int> {
        val n = s.size
        val out = HashMap<Int, Int>()
        fun put(want: Int, stop: Int) {
            val w = want.coerceIn(0, n - 1)
            val p = (0 until n).filter { it !in out }.minByOrNull { kotlin.math.abs(it - w) } ?: return
            out[p] = stop + 1
        }
        s.forEachIndexed { i, x -> if (x.lock == Lock.FIRST) put(0, i) }
        s.forEachIndexed { i, x -> if (x.lock == Lock.LAST) put(n - 1, i) }
        s.forEachIndexed { i, x -> if (x.lock == Lock.POSITION) put(x.lockPos - 1, i) }
        return out
    }
}
