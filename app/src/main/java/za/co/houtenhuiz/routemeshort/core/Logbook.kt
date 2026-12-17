package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate

/** One drive, as SARS wants it: date, where from and to, kilometres and the reason. */
data class Drive(val date: LocalDate, val from: String, val to: String, val km: Double, val business: Boolean, val reason: String, val driver: String = "")

/** Opening and closing odometer readings of a tax year. */
data class Odometer(val open: Double? = null, val close: Double? = null)

/** A South African tax year runs from 1 March to the last day of February and is named after the year it ends in. */
object Logbook {
    fun year(d: LocalDate) = if (d.monthValue >= 3) d.year + 1 else d.year
    fun first(year: Int): LocalDate = LocalDate.of(year - 1, 3, 1)
    fun last(year: Int): LocalDate = LocalDate.of(year, 3, 1).minusDays(1)

    data class Summary(val business: Double, val private: Double, val total: Double?, val share: Double?, val noReason: Int, val problem: Boolean)

    fun summary(drives: List<Drive>, o: Odometer): Summary {
        val b = drives.filter { it.business }.sumOf { it.km }; val p = drives.filter { !it.business }.sumOf { it.km }
        val total = if (o.open != null && o.close != null && o.close > o.open) o.close - o.open else null
        return Summary(b, p, total, total?.let { b / it }, drives.count { it.business && it.reason.isBlank() }, total != null && b + p > total + 1)
    }

    /** One logbook per vehicle, as SARS asks. [taxpayer] is whoever claims. */
    fun workbook(year: Int, drives: List<Drive>, v: Vehicle, taxpayer: Driver?, claim: CostScale.Claim? = null, slips: List<Expense> = emptyList(), actual: Costs.Actual? = null): ByteArray {
        val o = v.odometer[year] ?: Odometer(); val s = summary(drives, o); val b = SheetWriter::Bold
        val rows = drives.filter { it.business }.sortedBy { it.date }; val many = rows.map { it.driver }.distinct().size > 1
        // Slips stand on their own lines between the trips, in the two cost columns of the SARS form
        val costs = slips.filter { it.kind.running && year(LocalDate.ofEpochDay(it.date)) == year }
        val lines = (rows.map { it.date to (listOf(it.date, null, null, Math.round(it.km * 10) / 10.0, Math.round(it.km * 10) / 10.0, it.from, it.to, it.reason, null, null) + if (many) listOf(it.driver) else emptyList()) } +
            costs.filter { it.kind in listOf(Spend.FUEL, Spend.REPAIR, Spend.TYRES) }.map { x -> val d = LocalDate.ofEpochDay(x.date); d to listOf<Any?>(d, null, null, null, null, null, null, listOf(x.kind.label, x.supplier).filter { it.isNotBlank() }.joinToString(", "), if (x.kind == Spend.FUEL) x.amount else null, if (x.kind != Spend.FUEL) x.amount else null) }).sortedBy { it.first }.map { it.second }
        val end = lines.size + 1
        fun total(c: String, v: Double) = SheetWriter.Formula(if (lines.isEmpty()) "0" else "SUM(${c}2:$c$end)", v)
        val bookRows = listOf(listOf("Date", "Opening kilometres", "Closing kilometres", "Total kms", "Business kms", "From", "To", "Reason", "Fuel and oil (R)", "Repairs and maintenance (R)").map { b(it) } + if (many) listOf(b("Driver")) else emptyList()) +
            lines + listOf(listOf(b("Total"), null, null, total("D", s.business), total("E", s.business), null, null, null, total("I", costs.filter { it.kind == Spend.FUEL }.sumOf { it.amount }), total("J", costs.filter { it.kind == Spend.REPAIR || it.kind == Spend.TYRES }.sumOf { it.amount })))
        val totalKm = s.total; val sum = ArrayList<List<Any?>>()
        fun add(vararg x: Any?): Int { sum += x.toList(); return sum.size }
        add(b("Travel logbook, tax year $year")); add("Period", "${dmy(first(year))} to ${dmy(last(year))}")
        add("Taxpayer", taxpayer?.name); add("Income tax reference", taxpayer?.taxRef); add()
        add(b("Vehicle")); add("Make", v.make); add("Model", v.model); add("Year", v.year); add("Registration", v.reg); add("VIN", v.vin); add("Fuel", v.fuel.label); add("Ownership", v.owner.label)
        add("Cost or cash value including VAT (R)", v.value.takeIf { it > 0 }); add("Used for business from", v.usedFrom?.let { LocalDate.ofEpochDay(it) }); add("Used for business until", v.usedUntil?.let { LocalDate.ofEpochDay(it) })
        add("Pays for all fuel", if (v.paysFuel) "Yes" else "No"); add("Pays for all maintenance", if (v.paysUpkeep) "Yes" else "No"); add()
        add(b("Kilometres")); val a = add("Opening odometer, 1 March", o.open); val z = add("Closing odometer, end of February", o.close)
        val t = add("Total kilometres for the year", if (totalKm == null) null else SheetWriter.Formula("B$z-B$a", totalKm))
        val k = add("Business kilometres", SheetWriter.Formula("Logbook!E${end + 1}", s.business))
        add("Private kilometres", if (totalKm == null) null else SheetWriter.Formula("B$t-B$k", totalKm - s.business)); add()
        if (claim != null) { add(b("Estimate from the SARS cost table")); add("Days counted", claim.days.toDouble()); add("Rate per kilometre (R)", Math.round(claim.rate * 100) / 100.0); add("Estimated cost of business travel (R)", Math.round(claim.rand * 100) / 100.0); add("An estimate only. SARS works out the final amount, and it can't be more than the travel allowance you received."); add() }
        if (actual != null) {
            add(b("Estimate from actual costs")); actual.byKind.forEach { (k, v) -> add(k.label + " (R)", cents(v)) }; add("Wear and tear, value over seven years (R)", cents(actual.wear))
            add("Business part (%)", Math.round(actual.share * 1000) / 10.0); add("Estimated cost of business travel (R)", cents(actual.rand)); add("Only slips saved in the app are counted. Keep the slips themselves."); add()
        }
        add("Made with Route Me Short by Houtenhuiz Development Studio. Check it before you submit it to SARS.")
        return SheetWriter().sheet("Summary", listOf(38, 26), sum).sheet("Logbook", listOf(12, 12, 12, 11, 11, 30, 30, 30, 13, 16) + if (many) listOf(22) else emptyList(), bookRows).let { w ->
            if (costs.isEmpty()) w else w.sheet("Slips", listOf(12, 24, 28, 12, 10, 12, 30), listOf(listOf("Date", "Kind", "Supplier", "Amount (R)", "Litres", "Odometer", "Note").map { b(it) }) + costs.sortedBy { it.date }.map { listOf(LocalDate.ofEpochDay(it.date), it.kind.label, it.supplier, it.amount, it.litres.takeIf { x -> x > 0 }, it.odometer.takeIf { x -> x > 0 }, it.note) })
        }.bytes()
    }

    private fun dmy(d: LocalDate) = "%02d/%02d/%d".format(d.dayOfMonth, d.monthValue, d.year)
}

/** One finished visit, kept after the route itself is deleted. */
data class Visit(val id: String = newId(), val name: String, val pos: LatLng, val arrived: Long, val left: Long, val trip: String, val note: String = "") {
    val minutes get() = (left - arrived) / 60_000.0
}

object History {
    fun at(all: List<Visit>, name: String, pos: LatLng) =
        all.filter { Geo.distance(it.pos, pos) < 60 || (it.name.equals(name, true) && Geo.distance(it.pos, pos) < 400) }.sortedByDescending { it.arrived }

    /** Typical length of the last ten visits, rounded to five minutes. Very short and very long ones don't count. */
    fun usual(v: List<Visit>): Int? {
        val m = v.take(10).map { it.minutes }.filter { it in 2.0..480.0 }.sorted()
        if (m.size < 2) return null
        val mid = if (m.size % 2 == 1) m[m.size / 2] else (m[m.size / 2 - 1] + m[m.size / 2]) / 2
        return (Math.round(mid / 5) * 5).toInt().coerceAtLeast(5)
    }
}
