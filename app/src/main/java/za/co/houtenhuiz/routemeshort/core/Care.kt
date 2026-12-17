package za.co.houtenhuiz.routemeshort.core

/** One line of a vehicle check. null = not looked at yet. */
data class CheckItem(val name: String, val ok: Boolean? = null, val note: String = "", val photos: List<String> = emptyList(), val fixed: Boolean = false)

/** A walk round the vehicle before driving. [fuel] is the tank in eighths, or -1. */
data class Check(val id: String = newId(), val vehicle: String, val driver: String? = null, val at: Long, val odometer: Double = 0.0, val fuel: Int = -1, val items: List<CheckItem> = standard.map { CheckItem(it) }, val signature: String? = null, val done: Boolean = false) {
    val problems get() = items.filter { it.ok == false && !it.fixed }
    companion object {
        val standard = listOf("Tyres and tread", "Spare wheel and jack", "Lights and indicators", "Brakes", "Oil and coolant", "Windscreen and wipers", "Mirrors", "Seat belts", "Licence disc", "Warning triangle", "Body damage")
    }
}

enum class DueKind(val label: String) { DISC("Licence disc"), SERVICE("Service"), TYRES("Tyres"), LICENCE("Driver's licence") }

/** Something that needs doing soon, by date or by kilometres. Below zero is overdue. */
data class Due(val kind: DueKind, val id: String, val who: String, val date: Long?, val daysLeft: Long?, val kmLeft: Double?) {
    val urgent get() = (daysLeft ?: 99) <= 7 || (kmLeft ?: 9999.0) <= 200
    /** Changes when the next reminder is needed, so nobody gets the same one twice. */
    val key: String get() {
        val step = listOfNotNull(daysLeft?.let { d -> listOf(0L, 1L, 7L, 30L).firstOrNull { d <= it } }?.let { "d$it" }, kmLeft?.let { k -> listOf(0, 200, 1000).firstOrNull { k <= it } }?.let { "k$it" }).joinToString("")
        return "$kind:$id:${date ?: ""}:$step"
    }
}

object Care {
    /** A reading on a day, from a slip or a check. */
    data class Reading(val day: Long, val km: Double)

    /** The newest reading plus everything driven since. */
    fun odometer(readings: List<Reading>, driven: (Long) -> Double): Double? {
        val r = readings.filter { it.km > 0 }.maxWithOrNull(compareBy({ it.day }, { it.km })) ?: return null
        return r.km + driven(r.day)
    }

    fun due(vehicles: List<Vehicle>, drivers: List<Driver>, today: Long, odometer: (Vehicle) -> Double?): List<Due> {
        val out = ArrayList<Due>()
        for (v in vehicles.filter { it.inUse(today) }) {
            v.discUntil?.let { d -> if (d - today <= 30) out += Due(DueKind.DISC, v.id, v.title, d, d - today, null) }
            val now = odometer(v)
            fun left(at: Double) = if (at > 0 && now != null) (at - now).takeIf { it <= 1000 } else null
            val byDate = v.serviceBy?.let { it - today }?.takeIf { it <= 30 }; val byKm = left(v.serviceKm)
            if (byDate != null || byKm != null) out += Due(DueKind.SERVICE, v.id, v.title, v.serviceBy.takeIf { byDate != null }, byDate, byKm)
            left(v.tyresKm)?.let { out += Due(DueKind.TYRES, v.id, v.title, null, null, it) }
        }
        for (d in drivers) d.licenceUntil?.let { u -> if (u - today <= 60) out += Due(DueKind.LICENCE, d.id, d.name, u, u - today, null) }
        return out.sortedBy { minOf(it.daysLeft ?: 999, ((it.kmLeft ?: 99_999.0) / 50).toLong()) }
    }
}
