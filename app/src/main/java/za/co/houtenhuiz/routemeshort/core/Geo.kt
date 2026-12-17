package za.co.houtenhuiz.routemeshort.core

import kotlin.math.*

data class LatLng(val lat: Double, val lng: Double)

object Geo {
    private const val R = 6371008.8

    fun distance(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(h)))
    }

    /** Distance from p to segment a-b in metres, and how far along the segment (0..1) the closest point is. */
    fun toSegment(p: LatLng, a: LatLng, b: LatLng): Pair<Double, Double> {
        val k = cos(Math.toRadians(p.lat))
        val m = Math.toRadians(1.0) * R
        val ax = (a.lng - p.lng) * k * m; val ay = (a.lat - p.lat) * m
        val bx = (b.lng - p.lng) * k * m; val by = (b.lat - p.lat) * m
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy) to t
    }

    /** Decodes a Google/OSRM encoded polyline (5 decimals). */
    fun decode(s: String): List<LatLng> {
        val out = ArrayList<LatLng>()
        var i = 0; var lat = 0; var lng = 0
        fun next(): Int {
            var shift = 0; var r = 0
            while (true) {
                val c = s[i++].code - 63
                r = r or ((c and 0x1f) shl shift)
                shift += 5
                if (c < 0x20) break
            }
            return if (r and 1 != 0) (r shr 1).inv() else r shr 1
        }
        while (i < s.length) {
            lat += next(); lng += next()
            out += LatLng(lat / 1e5, lng / 1e5)
        }
        return out
    }

    fun encode(points: List<LatLng>): String {
        val sb = StringBuilder()
        var pLat = 0; var pLng = 0
        fun put(v: Int) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) { sb.append(((0x20 or (x and 0x1f)) + 63).toChar()); x = x shr 5 }
            sb.append((x + 63).toChar())
        }
        for (p in points) {
            val la = Math.round(p.lat * 1e5).toInt(); val ln = Math.round(p.lng * 1e5).toInt()
            put(la - pLat); put(ln - pLng); pLat = la; pLng = ln
        }
        return sb.toString()
    }

    /** Rough travel time when no road data is available. */
    fun estimateSeconds(a: LatLng, b: LatLng, walking: Boolean): Double {
        val m = estimateMeters(a, b)
        if (walking) return m / 1.35
        val speed = when { m < 5_000 -> 9.5; m < 30_000 -> 16.0; else -> 25.0 }
        return m / speed
    }

    fun estimateMeters(a: LatLng, b: LatLng) = distance(a, b) * 1.35
}
