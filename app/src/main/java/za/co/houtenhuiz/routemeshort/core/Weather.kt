package za.co.houtenhuiz.routemeshort.core

import kotlin.math.abs

data class Hour(val at: Long, val temp: Double, val rain: Double, val chance: Int, val code: Int, val gust: Double, val visibility: Double?)

enum class Sky { CLEAR, CLOUD, FOG, DRIZZLE, RAIN, SNOW, STORM }
enum class Danger(val severe: Boolean) {
    HAIL(true), STORM(true), SNOW(true), ICE(true), HEAVY_RAIN(true), GALE(true), WIND(false), FOG(false), HEAT(false), COLD(false)
}

data class Forecast(val pos: LatLng, val hours: List<Hour>) {
    /** The hour that covers this time (epoch seconds), or null when it is outside the forecast. */
    fun at(sec: Long): Hour? = hours.minByOrNull { abs(it.at + 1800 - sec) }?.takeIf { abs(it.at + 1800 - sec) <= 5400 }
}

/** Something to look out for: what, where and when. */
data class Alarm(val danger: Danger, val where: String, val at: Long, val hour: Hour)

object Weather {
    fun sky(code: Int) = when (code) {
        0, 1 -> Sky.CLEAR
        2, 3 -> Sky.CLOUD
        45, 48 -> Sky.FOG
        in 51..57 -> Sky.DRIZZLE
        in 61..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUD
    }

    /** Limits chosen for driving and walking. They are our own reading of the forecast, not official warnings. */
    fun dangers(h: Hour): List<Danger> = buildList {
        if (h.code == 96 || h.code == 99) add(Danger.HAIL) else if (h.code == 95) add(Danger.STORM)
        if (sky(h.code) == Sky.SNOW) add(Danger.SNOW)
        if (h.code in listOf(56, 57, 66, 67) || (h.temp <= 1 && h.rain > 0.1)) add(Danger.ICE)
        if (h.rain >= 7.5 || h.code == 65 || h.code == 82) add(Danger.HEAVY_RAIN)
        if (h.gust >= 90) add(Danger.GALE) else if (h.gust >= 60) add(Danger.WIND)
        if (sky(h.code) == Sky.FOG || (h.visibility != null && h.visibility < 1000)) add(Danger.FOG)
        if (h.temp >= 38) add(Danger.HEAT)
        if (h.temp <= 0) add(Danger.COLD)
    }

    data class Spot(val where: String, val pos: LatLng, val at: Long)

    /** Each kind of danger once, at the first place it is met. The serious ones come first. */
    fun alarms(spots: List<Pair<Spot, Hour?>>): List<Alarm> {
        val seen = LinkedHashMap<Danger, Alarm>()
        for ((s, h) in spots) if (h != null) for (d in dangers(h)) seen.getOrPut(d) { Alarm(d, s.where, s.at, h) }
        return seen.values.sortedBy { it.danger.ordinal }
    }

    /** The stops themselves, plus points on the way where a leg is long. Arrival times are epoch seconds. */
    fun spots(plan: DayTimeline, dayStart: Long, legs: Map<String, List<LatLng>>): List<Spot> = buildList {
        var t = plan.start
        for (r in plan.rows) {
            val line = legs[r.stop.id]
            if (line != null && r.meters > 40_000) {
                val parts = (r.meters / 40_000).toInt().coerceAtMost(8)
                for (k in 1..parts) { val f = k / (parts + 1.0); add(Spot(r.stop.name, line[(line.size * f).toInt().coerceIn(0, line.size - 1)], dayStart + (t + (r.arrive - t) * f).toLong())) }
            }
            if (!r.stop.closed) add(Spot(r.stop.name, r.stop.pos, dayStart + r.arrive.toLong()))
            t = r.depart
        }
    }
}
