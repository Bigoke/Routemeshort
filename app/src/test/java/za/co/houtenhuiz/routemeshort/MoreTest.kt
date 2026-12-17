package za.co.houtenhuiz.routemeshort

import org.junit.Assert.*
import org.junit.Test
import za.co.houtenhuiz.routemeshort.core.*
import java.time.LocalDate

class MoreTest {
    private val p = LatLng(-29.117, 26.223)
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun repeatsFallOnTheRightDay() {
        assertEquals(d("2026-12-21"), Repeat(Every.WEEK, setOf(1)).next(d("2026-12-17")))
        assertEquals(d("2026-12-18"), Repeat(Every.WEEK, setOf(1, 5)).next(d("2026-12-17")))
        assertEquals(d("2027-01-04"), Repeat(Every.MONTH_WEEKDAY, setOf(1), 1).next(d("2026-12-17")))
        assertEquals(d("2026-12-25"), Repeat(Every.MONTH_WEEKDAY, setOf(5), 5).next(d("2026-12-17")))
        assertEquals(d("2027-02-28"), Repeat(Every.MONTH_DAY, nth = 31).next(d("2027-01-31")))
        assertNull(Repeat(Every.WEEK).next(d("2026-12-17")))
    }

    @Test fun repeatingRouteIsMadeOnceAndClean() {
        val s = Stop(name = "A", pos = p, arrivedAt = 5, departedAt = 6, signature = "x.png", ticks = listOf(Tick("t", true)), parcels = listOf(Parcel("1")))
        val t = Trip(name = "Monday", date = d("2026-12-14").toEpochDay(), stops = listOf(s), repeat = Repeat(Every.WEEK, setOf(1)), series = "q", optimised = setOf(1))
        val n = Repeats.due(listOf(t), d("2026-12-17")).single()
        assertEquals(d("2026-12-21").toEpochDay(), n.date); assertNull(n.stops[0].arrivedAt); assertNull(n.stops[0].signature); assertFalse(n.stops[0].ticks[0].done); assertTrue(n.stops[0].parcels.isEmpty())
        assertTrue(Repeats.due(listOf(t, n), d("2026-12-17")).isEmpty())
        assertEquals(d("2026-12-21").toEpochDay(), Repeats.due(listOf(t), d("2026-12-21")).single().date)
    }

    private fun h(code: Int = 0, temp: Double = 20.0, rain: Double = 0.0, gust: Double = 10.0, vis: Double? = 20000.0, at: Long = 0) = Hour(at, temp, rain, 0, code, gust, vis)

    @Test fun weatherDangers() {
        assertTrue(Weather.dangers(h()).isEmpty()); assertTrue(Weather.dangers(h(61, rain = 2.0)).isEmpty())
        assertEquals(listOf(Danger.STORM), Weather.dangers(h(95))); assertEquals(listOf(Danger.HAIL, Danger.GALE), Weather.dangers(h(96, gust = 95.0)))
        assertEquals(listOf(Danger.FOG), Weather.dangers(h(3, vis = 400.0))); assertEquals(listOf(Danger.HEAT), Weather.dangers(h(temp = 39.0)))
        val a = Weather.alarms(listOf(Weather.Spot("A", p, 10) to h(45), Weather.Spot("B", p, 20) to h(95), Weather.Spot("C", p, 30) to h(95), Weather.Spot("D", p, 40) to null))
        assertEquals(listOf("B", "A"), a.map { it.where })
        val f = Forecast(p, (0..5).map { h(it, at = it * 3600L) })
        assertEquals(2, f.at(2 * 3600L + 600)!!.code); assertNull(f.at(90000))
    }

    @Test fun readsCsvWithHeadings() {
        val l = SheetReader.lines(SheetReader.csv("Kliënt;Adres;Dorp;Kontakpersoon;Selnommer;E-pos;Besoek (minute);Van;Tot;Nota\n\"Pep; Sentraal\";12 Kerkstraat;Brandfort;Anna;0821234567;a@b.co.za;20;08:30;9h15;\"Hek \"\"B\"\"\"\n;;;;;;;;;\n"))
        assertEquals(1, l.size)
        assertEquals(PlaceParser.Line("12 Kerkstraat, Brandfort", "Pep; Sentraal", "0821234567", "Anna", "a@b.co.za", 20, 510, 555, "Hek \"B\""), l[0])
        assertEquals(listOf("1 A St", "2 B St"), SheetReader.lines(SheetReader.csv("1 A St\n2 B St")).map { it.address })
        val c = SheetReader.lines(SheetReader.csv("Name,Address,Contact number,Latitude,Longitude\nX,1 A St,051,-29.1,26.2"))[0]
        assertEquals("-29.1, 26.2", c.address); assertEquals("051", c.phone); assertEquals("X", c.name)
        assertEquals(540, SheetReader.time("0.375"))
    }

    @Test fun excelRoundTrip() {
        val b = SheetWriter().sheet("S", listOf(10, 10), listOf(listOf(SheetWriter.Bold("Address"), SheetWriter.Bold("Name"), SheetWriter.Bold("From")), listOf("12 Kerk & Co <x>", "Ünï", 0.375), listOf(null, "only name"))).bytes()
        val r = SheetReader.read(b)
        assertEquals(listOf("12 Kerk & Co <x>", "Ünï", "0.375"), r[1]); assertEquals(listOf("", "only name"), r[2])
        assertEquals(540, SheetReader.lines(r).single().from)
    }

    @Test fun logbookFollowsTheTaxYear() {
        assertEquals(2027, Logbook.year(d("2026-03-01"))); assertEquals(2026, Logbook.year(d("2026-02-28"))); assertEquals(d("2028-02-29"), Logbook.last(2028))
        val l = listOf(Drive(d("2026-12-17"), "Office", "A", 12.34, true, "Audit"), Drive(d("2026-12-18"), "A", "B", 10.0, true, ""), Drive(d("2026-12-19"), "Home", "Shop", 5.0, false, ""))
        val s = Logbook.summary(l, Odometer(1000.0, 2000.0))
        assertEquals(22.34, s.business, 1e-6); assertEquals(1000.0, s.total!!, 1e-6); assertEquals(1, s.noReason); assertFalse(s.problem)
        assertTrue(Logbook.summary(l, Odometer(1000.0, 1010.0)).problem)
        val w = Logbook.workbook(2027, l, Odometer(1000.0, 2000.0), "Bakkie", "ABC 123 FS")
        java.io.File("/tmp/logbook-test.xlsx").runCatching { writeBytes(w) }
        assertTrue(SheetReader.read(w).any { "Business kilometres" in it })
    }

    @Test fun historySuggestsAVisitTime() {
        fun v(m: Int, at: Long) = Visit(name = "A", pos = p, arrived = at, left = at + m * 60000L, trip = "")
        val l = listOf(v(18, 1), v(22, 2), v(24, 3), v(900, 4))
        assertEquals(20, History.usual(l)); assertNull(History.usual(l.take(1)))
        assertEquals(4, History.at(l, "zzz", p).size); assertEquals(0, History.at(l, "A", LatLng(-29.2, 26.2)).size)
    }

    /** Four small wiggles across a street corner must become one right turn. */
    @Test fun walkingTurnsAreJoined() {
        val k = 1 / 111195.0; val c = Math.cos(Math.toRadians(29.0))
        fun at(x: Double, y: Double) = LatLng(-29.0 + y * k, 26.0 + x * k / c)
        val pts = listOf(at(0.0, 0.0), at(0.0, 100.0), at(8.0, 100.0), at(8.0, 108.0), at(16.0, 108.0), at(116.0, 108.0))
        val leg = RouteLeg(pts, listOf(Step(Turn.DEPART, "A", 0, 0, 100.0, 70.0), Step(Turn.RIGHT, "", 0, 1, 8.0, 6.0), Step(Turn.LEFT, "", 0, 2, 8.0, 6.0), Step(Turn.RIGHT, "B", 0, 3, 108.0, 80.0), Step(Turn.ARRIVE, "", 0, 5, 0.0, 0.0)), 224.0, 162.0)
        val o = Walk.calm(leg)
        assertEquals(listOf(Turn.DEPART, Turn.RIGHT, Turn.ARRIVE), o.steps.map { it.turn }); assertEquals("B", o.steps[1].street)
        assertEquals(224.0, o.steps.sumOf { it.meters }, 1e-6); assertEquals(162.0, o.steps.sumOf { it.seconds }, 1e-6)
        val e = NavEngine(o, true); assertEquals("A", e.update(at(0.0, 50.0), 5.0, 1.3, 0).road)
    }
}
