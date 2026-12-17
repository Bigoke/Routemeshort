package za.co.houtenhuiz.routemeshort.core

/** Adds time to every leg: a normal percentage, and a higher one in weekday peak hours. */
class Traffic(basePercent: Int, peakPercent: Int, weekday: Boolean) {
    private val slot = FloatArray(96) {
        val h = it / 4f
        val peak = weekday && ((h >= 6.5f && h < 8.5f) || (h >= 16f && h < 18f))
        1f + (if (peak) maxOf(basePercent, peakPercent) else basePercent) / 100f
    }

    fun at(secondsOfDay: Double): Float {
        var q = (secondsOfDay / 900.0).toInt() % 96
        if (q < 0) q += 96
        return slot[q]
    }

    companion object { val NONE = Traffic(0, 0, false) }
}
