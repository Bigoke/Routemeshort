package za.co.houtenhuiz.routemeshort

import org.junit.Assert.*
import org.junit.Test
import za.co.houtenhuiz.routemeshort.core.*
import kotlin.random.Random

class CoreTest {
    private val bfn = LatLng(-29.1170, 26.2230)
    private fun stop(i: Int, p: LatLng, visit: Int = 10) = Stop(id = "s$i", name = "S$i", pos = p, visitMin = visit)
    private fun random(n: Int, seed: Int): List<LatLng> { val r = Random(seed); return List(n) { LatLng(bfn.lat + r.nextDouble(-.1, .1), bfn.lng + r.nextDouble(-.1, .1)) } }
    private fun table(p: List<LatLng>) = Array(p.size) { a -> FloatArray(p.size) { b -> (Geo.distance(p[a], p[b]) / 10).toFloat() } }
    private fun drive(order: List<Int>, m: Array<FloatArray>, end: Int?): Double {
        var c = 0; var t = 0.0
        for (s in order) { t += m[c][s]; c = s }
        return t + (end?.let { m[c][it].toDouble() } ?: 0.0)
    }
    private fun perms(a: List<Int>): Sequence<List<Int>> = if (a.size <= 1) sequenceOf(a) else a.asSequence().flatMap { x -> perms(a - x).map { listOf(x) + it } }

    @Test fun findsTheBestOrderForSmallTrips() {
        for (seed in 1..6) for (back in listOf(false, true)) {
            val n = 8
            val pts = listOf(bfn) + random(n, seed) + if (back) listOf(bfn) else emptyList()
            val m = table(pts)
            val stops = (1..n).map { stop(it, pts[it]) }
            val plan = DayPlanner.plan(stops, m, back, 8 * 3600.0, null, Traffic.NONE, 150)
            val got = drive(plan.order.map { it.id.drop(1).toInt() }, m, if (back) n + 1 else null)
            val best = perms((1..n).toList()).minOf { drive(it, m, if (back) n + 1 else null) }
            assertEquals("seed $seed", best, got, best * 0.0001)
        }
    }

    @Test fun solvesACircleExactly() {
        // The best round trip of points on a circle is the circle itself
        for (n in listOf(20, 60, 120)) {
            val ring = (0..n).map { val a = 2 * Math.PI * it / (n + 1); LatLng(0.05 * Math.cos(a), 0.05 * Math.sin(a)) }
            val order = (1..n).shuffled(Random(3))
            val pts = listOf(ring[0]) + order.map { ring[it] } + ring[0]
            val m = table(pts)
            val t0 = System.currentTimeMillis()
            val plan = DayPlanner.plan((1..n).map { stop(it, pts[it]) }, m, true, 0.0, null, Traffic.NONE, 1200)
            val got = drive(plan.order.map { it.id.drop(1).toInt() }, m, n + 1)
            val best = (0..n).sumOf { Geo.distance(ring[it], ring[(it + 1) % (n + 1)]) / 10 }
            println("circle $n: ${got / best} in ${System.currentTimeMillis() - t0} ms")
            assertTrue("n=$n ratio ${got / best}", got <= best * 1.02)
            assertEquals(n, plan.order.map { it.id }.toSet().size)
        }
    }

    @Test fun keepsEveryStopOnBigTrips() {
        val n = 300
        val pts = listOf(bfn) + random(n, 9)
        val t0 = System.currentTimeMillis()
        val plan = DayPlanner.plan((1..n).map { stop(it, pts[it], 0) }, table(pts), false, 0.0, null, Traffic.NONE, 4000)
        println("300 stops in ${System.currentTimeMillis() - t0} ms")
        assertEquals(n, plan.order.map { it.id }.toSet().size)
    }

    @Test fun respectsLocks() {
        val pts = listOf(bfn) + random(10, 4)
        val s = (1..10).map { stop(it, pts[it]) }.toMutableList()
        s[2] = s[2].copy(lock = Lock.FIRST); s[5] = s[5].copy(lock = Lock.LAST); s[7] = s[7].copy(lock = Lock.POSITION, lockPos = 4)
        val o = DayPlanner.plan(s, table(pts), false, 0.0, null, Traffic.NONE, 150).order.map { it.id }
        assertEquals("s3", o.first()); assertEquals("s6", o.last()); assertEquals("s8", o[3])
        val both = s.map { it.copy(lock = Lock.FIRST) }
        assertEquals(10, DayPlanner.plan(both, table(pts), false, 0.0, null, Traffic.NONE, 50).order.distinct().size)
    }

    @Test fun meetsAppointments() {
        // The furthest stop must be reached by 08:30, so it cannot be left for last
        val pts = listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.01), LatLng(0.0, 0.02), LatLng(0.0, 0.1))
        val s = listOf(stop(1, pts[1], 30), stop(2, pts[2], 30), stop(3, pts[3], 10).copy(from = 8 * 60, to = 8 * 60 + 30))
        val o = DayPlanner.plan(s, table(pts), false, 8 * 3600.0, null, Traffic.NONE, 100).order.map { it.id }
        assertEquals("s3", o.first())
    }

    @Test fun leavesOutOptionalStopsThatDoNotFit() {
        val pts = listOf(bfn) + random(5, 8)
        val s = (1..5).map { stop(it, pts[it], 60).copy(optional = it == 2) }
        val p = DayPlanner.plan(s, table(pts), false, 8 * 3600.0, 12 * 60 + 59, Traffic.NONE, 80)
        assertEquals(listOf("s2"), p.leftOut.map { it.id }); assertEquals(4, p.order.size)
    }

    private fun trip(): Trip {
        val s = listOf(stop(1, bfn, 30), stop(2, bfn, 15), stop(3, bfn, 20))
        return Trip(name = "t", date = 100, start = Place(name = "a", pos = bfn), stops = s,
            legs = mapOf(legKey(START, "s1") to LegCost(720.0, 9000.0), legKey("s1", "s2") to LegCost(540.0, 7000.0), legKey("s2", "s3") to LegCost(1020.0, 15000.0)))
    }

    @Test fun arrivalTimesFollowVisitTimes() {
        var d = Timeline.build(trip(), 100, Traffic.NONE)
        assertEquals(listOf("08:12", "08:51", "09:23"), d.rows.map { Fmt.clock(it.arrive) })
        assertEquals(31000.0, d.totalMeters, 0.1)
        val longer = trip().let { t -> t.copy(stops = t.stops.map { if (it.id == "s1") it.copy(visitMin = 45) else it }) }
        d = Timeline.build(longer, 100, Traffic.NONE)
        assertEquals(listOf("08:12", "09:06", "09:38"), d.rows.map { Fmt.clock(it.arrive) })
    }

    @Test fun waitsForOpeningTimeAndReportsLateness() {
        val t = trip().let { t -> t.copy(stops = t.stops.map { when (it.id) { "s1" -> it.copy(from = 8 * 60 + 30); "s3" -> it.copy(to = 9 * 60 + 30); else -> it } }) }
        val d = Timeline.build(t, 100, Traffic.NONE)
        assertEquals(18 * 60.0, d.rows[0].wait, 0.1)
        assertEquals("09:09", Fmt.clock(d.rows[1].arrive))
        assertEquals(11 * 60.0, d.rows[2].late, 0.1)
    }

    @Test fun actualTimesMoveTheRestOfTheDay() {
        val h = 3600_000L
        val t = trip().let { t -> t.copy(startedAt = mapOf(100L to 8 * h), stops = t.stops.map { if (it.id == "s1") it.copy(arrivedAt = 8 * h + 20 * 60000, departedAt = 9 * h) else it }) }
        val d = Timeline.build(t, 100, Traffic.NONE, 0, 9 * 3600.0)
        assertEquals(listOf("08:20", "09:09", "09:41"), d.rows.map { Fmt.clock(it.arrive) })
    }

    @Test fun peakHoursAddTime() {
        val tr = Traffic(10, 50, true)
        assertEquals(1.5f, tr.at(7 * 3600.0), 1e-4f); assertEquals(1.1f, tr.at(11 * 3600.0), 1e-4f)
        assertEquals(1.1f, Traffic(10, 50, false).at(7 * 3600.0), 1e-4f)
    }

    /** 1 km east, right turn, 500 m south. */
    private fun leg(): RouteLeg {
        val a = LatLng(-29.0, 26.0); val k = 1 / 111195.0; val c = Math.cos(Math.toRadians(29.0))
        val p = (0..10).map { LatLng(a.lat, a.lng + it * 100 * k / c) } + (1..5).map { LatLng(a.lat - it * 100 * k, a.lng + 1000 * k / c) }
        return RouteLeg(p, listOf(Step(Turn.DEPART, "A", 0, 0, 1000.0, 72.0), Step(Turn.RIGHT, "B", 0, 10, 500.0, 36.0), Step(Turn.ARRIVE, "", 0, 15, 0.0, 0.0)), 1500.0, 108.0)
    }
    private fun along(l: RouteLeg, m: Double): LatLng {
        var left = m
        for (i in 1 until l.points.size) { val d = Geo.distance(l.points[i - 1], l.points[i]); if (left <= d) { val t = left / d; val a = l.points[i - 1]; val b = l.points[i]; return LatLng(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t) }; left -= d }
        return l.points.last()
    }

    @Test fun navigatesALegWithEachAlertOnce() {
        val l = leg(); val e = NavEngine(l, false); val got = ArrayList<Pair<Alert, Int>>(); var m = 0.0; var t = 0L
        var last: NavProgress? = null
        while (m <= 1500) {
            last = e.update(along(l, m), 8.0, 13.9, t)
            last.alerts.forEach { got += it to m.toInt() }
            assertFalse(last.offRoute)
            if (m < 980) { assertEquals(Turn.RIGHT, last.turn); assertEquals(1000 - m, last.toTurn, 8.0) }
            m += 13.9; t += 1000
        }
        assertEquals(listOf(Alert.FAR, Alert.NEAR, Alert.TURN, Alert.ARRIVED), got.map { it.first })
        assertTrue(got[0].second in 490..520 && got[1].second in 845..870 && got[2].second in 960..985)
        assertTrue(last!!.arrived)
    }

    @Test fun noticesAWrongTurnButNotOneBadFix() {
        val l = leg(); val e = NavEngine(l, false)
        e.update(along(l, 500.0), 8.0, 14.0, 0)
        val away = LatLng(along(l, 600.0).lat + 0.002, along(l, 600.0).lng)
        assertFalse(e.update(away, 8.0, 14.0, 1000).offRoute)
        assertFalse(e.update(along(l, 610.0), 8.0, 14.0, 2000).offRoute)
        var off = false
        for (i in 0..7) off = e.update(away, 8.0, 14.0, 3000L + i * 1000).offRoute
        assertTrue(off)
    }

    @Test fun remainingTimeShrinks() {
        val l = leg(); val e = NavEngine(l, false)
        assertEquals(108.0, e.update(along(l, 0.0), 5.0, 0.0, 0).remainingSec, 1.0)
        assertEquals(72.0, e.update(along(l, 250.0).let { e.update(it, 5.0, 14.0, 1); along(l, 500.0) }, 5.0, 14.0, 2).remainingSec, 1.5)
    }

    @Test fun readsCoordinatesAndLinks() {
        fun ok(s: String, la: Double, ln: Double) { val p = PlaceParser.coordinates(s); assertNotNull(s, p); assertEquals(s, la, p!!.lat, 1e-4); assertEquals(s, ln, p.lng, 1e-4) }
        ok("-29.1170, 26.2230", -29.117, 26.223)
        ok("(-29.1170 26.2230)", -29.117, 26.223)
        ok("29.117° S, 26.223° E", -29.117, 26.223)
        ok("29°07'01.2\"S 26°13'22.8\"E", -29.117, 26.223)
        ok("https://www.google.com/maps/place/Loch+Logan/@-29.1100,26.2000,17z/data=!3m1!4b1!4m6!3m5!1s0x0!8m2!3d-29.1170!4d26.2230", -29.117, 26.223)
        ok("https://www.google.com/maps/search/?api=1&query=-29.1170%2C26.2230", -29.117, 26.223)
        ok("https://www.google.com/maps/search/-29.1170,+26.2230?entry=tts", -29.117, 26.223)
        ok("https://www.google.com/maps/@-29.1170,26.2230,15z", -29.117, 26.223)
        ok("geo:0,0?q=-29.1170,26.2230(Shop)", -29.117, 26.223)
        assertNull(PlaceParser.coordinates("12 Nelson Mandela Drive, Bloemfontein"))
        assertNull(PlaceParser.coordinates("12, 14 Church Street"))
        assertEquals("Loch Logan", PlaceParser.nameFromLink("https://www.google.com/maps/place/Loch+Logan/@-29.1,26.2"))
        assertTrue(PlaceParser.isMapsLink("https://maps.app.goo.gl/AbC123"))
    }

    @Test fun readsLists() {
        val l = PlaceParser.lines("1. 12 Church St, Bloemfontein | Anna | 082 123 4567\n\n- Loch Logan\n14 Elizabeth St")
        assertEquals(3, l.size); assertEquals("12 Church St, Bloemfontein", l[0].address); assertEquals("Anna", l[0].name); assertEquals("14 Elizabeth St", l[2].address)
        assertEquals("12A", PlaceParser.houseNumber("12A Church Street")); assertNull(PlaceParser.houseNumber("1st Avenue")); assertNull(PlaceParser.houseNumber("Loch Logan"))
        assertEquals("27821234567", PlaceParser.whatsappNumber("082 123 4567")); assertEquals("27821234567", PlaceParser.whatsappNumber("+27 82 123 4567")); assertNull(PlaceParser.whatsappNumber("123"))
    }

    @Test fun polylineRoundTrip() {
        assertEquals(LatLng(38.5, -120.2), Geo.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")[0])
        val p = random(50, 2); Geo.decode(Geo.encode(p)).zip(p).forEach { (a, b) -> assertTrue(Geo.distance(a, b) < 1.0) }
    }
}
