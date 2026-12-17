package za.co.houtenhuiz.routemeshort.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos

/** Footpaths produce many tiny turns. This joins turns that follow each other within a few steps into one instruction. */
object Walk {
    private const val SHORT = 16.0
    private const val MOST = 45.0

    fun calm(leg: RouteLeg): RouteLeg {
        val s = leg.steps
        if (s.size < 4) return leg
        val out = ArrayList<Step>(); out += s[0]
        var i = 1
        while (i < s.size) {
            if (s[i].turn == Turn.ARRIVE) { out += s[i++]; continue }
            var k = i; var len = 0.0
            while (k + 1 < s.size && s[k + 1].turn != Turn.ARRIVE && s[k].meters <= SHORT && len + s[k].meters <= MOST) { len += s[k].meters; k++ }
            if (k == i) { out += s[i++]; continue }
            val a = bearing(leg.points, s[i].startIndex, -1); val b = bearing(leg.points, s[k].startIndex, 1)
            val turn = if (a == null || b == null) s[k].turn else turn(((b - a + 540) % 360) - 180)
            val part = s.subList(i, k + 1)
            out += Step(turn, s[k].street.ifBlank { part.lastOrNull { it.street.isNotBlank() }?.street ?: "" }, 0, s[i].startIndex, part.sumOf { it.meters }, part.sumOf { it.seconds })
            i = k + 1
        }
        return leg.copy(steps = out)
    }

    /** Direction of travel over about 12 m before (dir -1) or after (dir 1) a point. */
    private fun bearing(p: List<LatLng>, at: Int, dir: Int): Double? {
        var j = at; var d = 0.0
        while (j + dir in p.indices && d < 12) { d += Geo.distance(p[j], p[j + dir]); j += dir }
        if (j == at) return null
        val (a, b) = if (dir > 0) p[at] to p[j] else p[j] to p[at]
        return (Math.toDegrees(atan2((b.lng - a.lng) * cos(Math.toRadians(a.lat)), b.lat - a.lat)) + 360) % 360
    }

    private fun turn(a: Double): Turn {
        val m = abs(a); val right = a > 0
        return when {
            m < 30 -> Turn.STRAIGHT
            m < 60 -> if (right) Turn.SLIGHT_RIGHT else Turn.SLIGHT_LEFT
            m < 130 -> if (right) Turn.RIGHT else Turn.LEFT
            m < 165 -> if (right) Turn.SHARP_RIGHT else Turn.SHARP_LEFT
            else -> Turn.UTURN
        }
    }
}
