package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Fuel(val label: String) { PETROL("Petrol"), DIESEL("Diesel"), HYBRID("Hybrid"), ELECTRIC("Electric") }
enum class Owner(val label: String) { OWNED("Paid off"), FINANCED("Financed"), LEASED("Leased"), COMPANY("Company") }

/** A car or bakkie, with what SARS asks about it. Dates are epoch days; 0 means a number was not filled in. */
data class Vehicle(
    val id: String = newId(),
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val year: String = "",
    val reg: String = "",
    val vin: String = "",
    val fuel: Fuel = Fuel.PETROL,
    /** Litres (or kWh for an electric car) per 100 km, and the price of one. */
    val litres: Double = 0.0,
    val price: Double = 0.0,
    val owner: Owner = Owner.OWNED,
    /** Cost or cash value including VAT, without finance charges. */
    val value: Double = 0.0,
    val usedFrom: Long? = null,
    val usedUntil: Long? = null,
    val paysFuel: Boolean = true,
    val paysUpkeep: Boolean = true,
    val odometer: Map<Int, Odometer> = emptyMap(),
    val room: Room = Room(),
    val discUntil: Long? = null,
    /** Next service: at this odometer reading, or on this day, whichever comes first. */
    val serviceKm: Double = 0.0,
    val serviceBy: Long? = null,
    val tyresKm: Double = 0.0,
) {
    val full get() = listOf(make, model, year).filter { it.isNotBlank() }.joinToString(" ")
    val title get() = name.ifBlank { listOf(make, model).filter { it.isNotBlank() }.joinToString(" ") }.ifBlank { reg }
    val blank get() = title.isBlank()
    fun used(meters: Double): Double? = if (litres > 0) meters / 100_000 * litres else null
    fun cost(meters: Double): Double? = if (price > 0) used(meters)?.times(price) else null
    fun inUse(day: Long) = usedUntil == null || usedUntil >= day
}

data class Driver(
    val id: String = newId(), val name: String = "", val staff: String = "", val phone: String = "",
    val licence: String = "", val licenceUntil: Long? = null, val taxRef: String = "",
)

/**
 * The yearly cost table SARS publishes for claims without receipts.
 * Rate per km = fixed cost / all km of the year + fuel + maintenance; the fixed cost is cut by days out of 365.
 */
object CostScale {
    private class Band(val upTo: Double, val fixed: Double, val fuel: Double, val upkeep: Double)

    /** Schedule PAYE-GEN-01-G03-A01 for years starting on or after 1 March 2026. */
    private val tables = mapOf(
        2027 to listOf(
            Band(115_000.0, 38_344.0, 132.9, 49.1), Band(230_000.0, 68_487.0, 148.4, 61.4), Band(345_000.0, 98_689.0, 161.2, 67.8),
            Band(460_000.0, 125_393.0, 173.4, 74.0), Band(575_000.0, 152_097.0, 185.5, 86.9), Band(690_000.0, 180_078.0, 212.8, 102.0),
            Band(805_000.0, 208_106.0, 216.5, 114.5), Band(Double.MAX_VALUE, 237_679.0, 220.1, 126.9),
        ),
    )

    enum class Missing { TABLE, COMPANY, VALUE, ODOMETER }
    data class Claim(val rate: Double, val business: Double, val total: Double, val days: Int) { val rand get() = rate * business }

    fun missing(year: Int, v: Vehicle, total: Double?): Missing? = when {
        v.owner == Owner.COMPANY -> Missing.COMPANY
        year !in tables -> Missing.TABLE
        v.value <= 0 -> Missing.VALUE
        total == null || total <= 0 -> Missing.ODOMETER
        else -> null
    }

    /** Days of the tax year the vehicle was used, up to [today]. */
    fun days(year: Int, v: Vehicle, today: LocalDate): Int {
        val from = maxOf(Logbook.first(year), v.usedFrom?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.MIN)
        val to = minOf(Logbook.last(year), today, v.usedUntil?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.MAX)
        return (ChronoUnit.DAYS.between(from, to) + 1).toInt().coerceIn(0, 365)
    }

    /** What the table gives up to [today]; after the tax year has ended, for the whole year. */
    fun claim(year: Int, v: Vehicle, business: Double, total: Double?, today: LocalDate): Claim? {
        if (missing(year, v, total) != null) return null
        val b = tables.getValue(year).first { v.value <= it.upTo }
        val days = days(year, v, today)
        val rate = b.fixed * days / 365 / total!! + (if (v.paysFuel) b.fuel / 100 else 0.0) + (if (v.paysUpkeep) b.upkeep / 100 else 0.0)
        return Claim(rate, minOf(business, total), total, days)
    }
}
