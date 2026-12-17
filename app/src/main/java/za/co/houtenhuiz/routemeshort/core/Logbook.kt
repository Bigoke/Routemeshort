package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate

/** One drive, as SARS wants it: date, where from and to, kilometres and the reason. */
data class Drive(val date: LocalDate, val from: String, val to: String, val km: Double, val business: Boolean, val reason: String)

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

    fun workbook(year: Int, drives: List<Drive>, o: Odometer, vehicle: String, reg: String): ByteArray {
        val s = summary(drives, o); val b = SheetWriter::Bold
        val rows = drives.filter { it.business }.sortedBy { it.date }
        val end = rows.size + 1
        val bookRows = listOf(listOf(b("Date"), b("Opening kilometres"), b("Closing kilometres"), b("Total kms"), b("Business kms"), b("From"), b("To"), b("Reason"), b("Fuel and oil (R)"), b("Repairs and maintenance (R)"))) +
            rows.map { listOf(it.date, null, null, Math.round(it.km * 10) / 10.0, Math.round(it.km * 10) / 10.0, it.from, it.to, it.reason) } +
            listOf(listOf(b("Total"), null, null, SheetWriter.Formula(if (rows.isEmpty()) "0" else "SUM(D2:D$end)", s.business), SheetWriter.Formula(if (rows.isEmpty()) "0" else "SUM(E2:E$end)", s.business)))
        val totalKm = s.total
        val sum = listOf(
            listOf(b("Travel logbook, tax year $year")), listOf("Period", "${dmy(first(year))} to ${dmy(last(year))}"), listOf("Vehicle", vehicle), listOf("Registration", reg), emptyList(),
            listOf("Opening odometer, 1 March", o.open), listOf("Closing odometer, end of February", o.close),
            listOf("Total kilometres for the year", if (totalKm == null) null else SheetWriter.Formula("B7-B6", totalKm)),
            listOf("Business kilometres", SheetWriter.Formula("Logbook!E${end + 1}", s.business)),
            listOf("Private kilometres", if (totalKm == null) null else SheetWriter.Formula("B8-B9", totalKm - s.business)), emptyList(),
            listOf("Made with Route Me Short by Houtenhuiz Development Studio. Check it before you submit it to SARS."),
        )
        return SheetWriter().sheet("Summary", listOf(36, 26), sum).sheet("Logbook", listOf(12, 12, 12, 11, 11, 30, 30, 30, 13, 16), bookRows).bytes()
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
