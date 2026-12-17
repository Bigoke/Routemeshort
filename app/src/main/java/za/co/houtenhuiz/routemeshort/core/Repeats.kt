package za.co.houtenhuiz.routemeshort.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class Every { WEEK, MONTH_WEEKDAY, MONTH_DAY }

/**
 * WEEK: on each of [days] (1 = Monday). MONTH_WEEKDAY: the [nth] such weekday of the month, 5 = last.
 * MONTH_DAY: on day [nth], or the last day of a shorter month.
 */
data class Repeat(val every: Every, val days: Set<Int> = emptySet(), val nth: Int = 1) {
    /** The first matching day after [after]. */
    fun next(after: LocalDate): LocalDate? {
        if (every == Every.WEEK || every == Every.MONTH_WEEKDAY) if (days.isEmpty()) return null
        var m = after.withDayOfMonth(1)
        return when (every) {
            Every.WEEK -> (1L..7L).map { after.plusDays(it) }.firstOrNull { it.dayOfWeek.value in days }
            else -> {
                repeat(14) {
                    val d = if (every == Every.MONTH_DAY) m.withDayOfMonth(minOf(nth, m.lengthOfMonth()))
                    else DayOfWeek.of(days.min()).let { w -> m.with(if (nth >= 5) TemporalAdjusters.lastInMonth(w) else TemporalAdjusters.dayOfWeekInMonth(nth, w)) }
                    if (d.isAfter(after)) return d
                    m = m.plusMonths(1)
                }
                null
            }
        }
    }
}

object Repeats {
    /** Makes the next trip of every repeating route, so there is always one for today or later. */
    fun due(trips: List<Trip>, today: LocalDate): List<Trip> {
        val out = ArrayList<Trip>()
        for (group in trips.filter { it.series != null }.groupBy { it.series }.values) {
            val last = group.maxBy { it.date }
            val r = last.repeat ?: continue
            if (last.date >= today.toEpochDay()) continue
            val d = r.next(maxOf(LocalDate.ofEpochDay(last.date), today.minusDays(1))) ?: continue
            val stops = last.stops.map { it.fresh().copy(date = null) }
            out += last.copy(id = newId(), name = last.name, date = d.toEpochDay(), stops = stops, legs = emptyMap(), optimised = emptySet(), startedAt = emptyMap(), ends = emptyMap())
        }
        return out
    }
}
