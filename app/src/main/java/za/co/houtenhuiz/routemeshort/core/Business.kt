package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate
import java.time.YearMonth

/** The user's own company, as shown on invoices. Rates are without VAT. */
data class Business(val name: String = "", val address: String = "", val vatNo: String = "", val phone: String = "", val email: String = "", val bank: String = "", val perKm: Double = 0.0, val perHour: Double = 0.0, val callOut: Double = 0.0, val termDays: Int = 30, val next: Int = 1)

data class InvoiceLine(val text: String, val qty: Double, val unit: String, val price: Double) { val amount get() = cents(qty * price) }

data class Invoice(
    val id: String = newId(), val number: Int, val date: Long, val due: Long, val client: String, val address: String = "", val vatNo: String = "", val email: String = "",
    val lines: List<InvoiceLine> = emptyList(), val vat: Boolean = false, val note: String = "", val paid: Boolean = false,
) {
    val code get() = "INV-%04d".format(number)
    val net get() = cents(lines.sumOf { it.amount })
    val tax get() = if (vat) cents(net * VAT) else 0.0
    val total get() = cents(net + tax)
    /** SARS wants the client's details on a full tax invoice, for more than R5 000. */
    fun missing(b: Business): List<String> = listOfNotNull(
        "Your business name".takeIf { b.name.isBlank() }, "Your business address".takeIf { vat && b.address.isBlank() }, "The client's name".takeIf { client.isBlank() },
        "The client's address".takeIf { vat && total > 5000 && address.isBlank() },
    )
    companion object { const val VAT = 0.15 }
}

fun cents(x: Double) = Math.round(x * 100) / 100.0

/** One drive, without knowing where it is stored. */
data class Moved(val vehicle: String?, val driver: String?, val start: Long, val end: Long, val meters: Double, val business: Boolean)

data class MonthRow(val id: String?, val drives: Int, val meters: Double, val business: Double, val seconds: Double, val spent: Double, val fuel: Double, val litres: Double, val visits: Int, val onTime: Int, val judged: Int) {
    val average get() = speed(meters, seconds)
}

object Monthly {
    /** @param byDriver group by driver instead of by vehicle */
    fun build(month: YearMonth, byDriver: Boolean, moves: List<Moved>, slips: List<Expense>, reports: List<Triple<String?, String?, TravelReport>>, day: (Long) -> LocalDate): List<MonthRow> {
        val m = moves.filter { YearMonth.from(day(it.start)) == month }; val s = if (byDriver) emptyList() else slips.filter { YearMonth.from(LocalDate.ofEpochDay(it.date)) == month }
        val r = reports.filter { it.third.started != null && YearMonth.from(day(it.third.started!!)) == month }
        fun key(v: String?, d: String?) = if (byDriver) d else v
        val ids = (m.map { key(it.vehicle, it.driver) } + s.map { it.vehicle } + r.map { key(it.first, it.second) }).distinct()
        return ids.map { id ->
            val a = m.filter { key(it.vehicle, it.driver) == id }; val e = s.filter { it.vehicle == id }; val t = r.filter { key(it.first, it.second) == id }.map { it.third }
            MonthRow(id, a.size, a.sumOf { it.meters }, a.filter { it.business }.sumOf { it.meters }, a.sumOf { (it.end - it.start) / 1000.0 }, e.sumOf { it.amount }, e.filter { it.kind == Spend.FUEL }.sumOf { it.amount }, e.sumOf { it.litres }, t.sumOf { it.visited }, t.sumOf { it.onTime }, t.sumOf { it.judged })
        }.sortedByDescending { it.meters }
    }

    fun workbook(title: String, vehicles: List<Pair<String, MonthRow>>, drivers: List<Pair<String, MonthRow>>): ByteArray {
        val b = SheetWriter::Bold
        fun sheet(first: String, l: List<Pair<String, MonthRow>>, cost: Boolean): List<List<Any?>> = listOf(listOf(b(title)), emptyList(),
            (listOf(first, "Drives", "Kilometres", "Business km", "Hours on the road", "Average km/h", "Visits", "On time", "Judged") + if (cost) listOf("Litres", "Fuel (R)", "All slips (R)") else emptyList()).map { b(it) }) +
            l.map { (n, r) -> listOf(n, r.drives.toDouble(), one(r.meters / 1000), one(r.business / 1000), one(r.seconds / 3600), r.average?.let { one(it) }, r.visits.toDouble(), r.onTime.toDouble(), r.judged.toDouble()) + if (cost) listOf(one(r.litres), cents(r.fuel), cents(r.spent)) else emptyList() }
        return SheetWriter().sheet("Vehicles", listOf(30, 9, 12, 12, 17, 13, 9, 9, 9, 9, 12, 13), sheet("Vehicle", vehicles, true)).sheet("Drivers", listOf(30, 9, 12, 12, 17, 13, 9, 9, 9), sheet("Driver", drivers, false)).bytes()
    }
    private fun one(x: Double) = Math.round(x * 10) / 10.0
}

/** How much fits in a vehicle; 0 = no limit. */
data class Room(val kg: Double = 0.0, val parcels: Int = 0) {
    fun fits(k: Double, p: Int) = (kg <= 0 || k <= kg + 1e-6) && (parcels <= 0 || p <= parcels)
}

object Splitter {
    /**
     * Cuts one good round trip into a part per vehicle, so the last vehicle is done as early as possible.
     * @param order stop numbers 1..n in driving order; 0 is the start, [end] the end point or null
     * @return per vehicle its stops, or null when they don't all fit
     */
    fun split(order: List<Int>, sec: Array<FloatArray>, end: Int?, visit: (Int) -> Double, kg: (Int) -> Double, parcels: (Int) -> Int, rooms: List<Room>): List<List<Int>>? {
        val n = order.size; val k = rooms.size; val full = (1 shl k) - 1; val big = Double.MAX_VALUE
        // best[mask][i]: the first i stops are covered by the vehicles in mask
        val best = Array(full + 1) { DoubleArray(n + 1) { big } }; val cut = Array(full + 1) { IntArray(n + 1) }; val who = Array(full + 1) { IntArray(n + 1) { -1 } }
        best[0][0] = 0.0
        for (mask in 1..full) for (v in 0 until k) if (mask and (1 shl v) != 0) {
            val before = best[mask xor (1 shl v)]
            for (j in 0..n) {
                if (before[j] == big) continue
                if (before[j] < best[mask][j]) { best[mask][j] = before[j]; cut[mask][j] = j; who[mask][j] = v }
                var t = 0.0; var load = 0.0; var count = 0; var at = 0
                for (i in j until n) {
                    val s = order[i]; load += kg(s); count += parcels(s)
                    if (!rooms[v].fits(load, count)) break
                    t += sec[at][s] + visit(s); at = s
                    val whole = t + if (end != null) sec[s][end].toDouble() else 0.0
                    // The longest day decides; a tiny weight on the rest avoids needless detours
                    val c = maxOf(before[j], whole) + 1e-4 * whole
                    if (c < best[mask][i + 1]) { best[mask][i + 1] = c; cut[mask][i + 1] = j; who[mask][i + 1] = v }
                }
            }
        }
        if (best[full][n] == big) return null
        val out = MutableList(k) { emptyList<Int>() }; var mask = full; var i = n
        while (mask != 0) { val v = who[mask][i]; val j = cut[mask][i]; out[v] = order.subList(j, i); mask = mask xor (1 shl v); i = j }
        return out
    }
}

/** Speed limits along a leg, in metres from its start. Only limits that are on the map; unknown stretches are left out. */
data class Limit(val from: Double, val to: Double, val kmh: Int)
object Limits {
    /** Edges as (length in metres, limit or null); refused when they don't add up to the leg, because then they'd sit in the wrong place. */
    fun along(edges: List<Pair<Double, Int?>>, meters: Double): List<Limit> {
        val sum = edges.sumOf { it.first }
        if (sum <= 0 || Math.abs(sum - meters) > 0.08 * meters + 60) return emptyList()
        val k = meters / sum; var at = 0.0; val out = ArrayList<Limit>()
        for ((m, v) in edges) {
            val to = at + m * k
            if (v != null && v in 10..130) { val l = out.lastOrNull(); if (l != null && l.kmh == v && Math.abs(l.to - at) < 1) out[out.size - 1] = l.copy(to = to) else out += Limit(at, to, v) }
            at = to
        }
        return out
    }
    fun at(l: List<Limit>, meters: Double): Int? = l.firstOrNull { meters >= it.from && meters < it.to }?.kmh
}
