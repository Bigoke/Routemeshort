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
        val w = Logbook.workbook(2027, l, Vehicle(make = "Chevrolet", model = "Trailblazer", reg = "ABC 123 FS", value = 400_000.0, odometer = mapOf(2027 to Odometer(1000.0, 2000.0))), Driver(name = "Anna", taxRef = "0"), CostScale.Claim(5.0, 22.34, 1000.0, 292))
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

    @Test fun claimFollowsTheSarsTable() {
        val v = Vehicle(value = 400_000.0); val end = d("2027-06-01")
        // Whole year: 125393 / 20000 + 1.734 + 0.74
        val c = CostScale.claim(2027, v, 8000.0, 20000.0, end)!!
        assertEquals(365, c.days); assertEquals(8.74365, c.rate, 1e-6); assertEquals(69949.2, c.rand, 0.01)
        assertEquals(6.26965 + 1.734, CostScale.claim(2027, v.copy(paysUpkeep = false), 8000.0, 20000.0, end)!!.rate, 1e-6)
        assertEquals(184, CostScale.claim(2027, v.copy(usedFrom = d("2026-08-29").toEpochDay()), 1.0, 2.0, end)!!.days)
        assertEquals(292, CostScale.claim(2027, v, 1.0, 2.0, d("2026-12-17"))!!.days)
        assertEquals(CostScale.Missing.VALUE, CostScale.missing(2027, Vehicle(), 5.0)); assertEquals(CostScale.Missing.ODOMETER, CostScale.missing(2027, v, null))
        assertEquals(CostScale.Missing.TABLE, CostScale.missing(2028, v, 5.0)); assertEquals(CostScale.Missing.COMPANY, CostScale.missing(2027, v.copy(owner = Owner.COMPANY), 5.0))
        assertEquals(38_344.0 / 1000 + 1.82, CostScale.claim(2027, v.copy(value = 115_000.0), 1.0, 1000.0, end)!!.rate, 1e-6); assertEquals(68_487.0 / 1000 + 2.098, CostScale.claim(2027, v.copy(value = 115_001.0), 1.0, 1000.0, end)!!.rate, 1e-6)
    }

    @Test fun runMeterSeparatesStandingFromDriving() {
        val m = RunMeter(false); var lat = -29.0; var t = 0L
        fun go(v: Double, s: Int) = repeat(s) { t += 1000; lat += v / 111195; m.add(LatLng(lat, 26.0), v, 5.0, t) }
        go(0.0, 1); go(20.0, 100); go(0.0, 50); go(45.0, 1); go(20.0, 10); go(30.0, 2)
        assertEquals(163.0, m.drive, 1e-6); assertEquals(113.0, m.moving, 1e-6); assertEquals(108.0, m.top, 1e-6)
    }

    @Test fun reportComparesPlanAndDrive() {
        val h = 3600_000L; val day = 100L
        val a = Stop(id = "a", name = "A", pos = p, visitMin = 15, arrivedAt = 9 * h, departedAt = 9 * h + 30 * 60_000, plan = Planned(9 * h - 5 * 60_000, 1800.0, 20_000.0), run = Run(2400.0, 2000.0, 118.0), drivenMeters = 24_000.0)
        val b = Stop(id = "b", name = "B", pos = p, to = 600, arrivedAt = 10 * h + 60_000, departedAt = 10 * h + 11 * 60_000, plan = Planned(10 * h, 1500.0, 10_000.0), run = Run(1800.0, 1500.0, 80.0), drivenMeters = 10_000.0)
        val t = Trip(name = "T", date = day, stops = listOf(a, b, Stop(id = "c", name = "C", pos = p, skipped = true)), startedAt = mapOf(day to 8 * h), start = Place(name = "Office", pos = p), endMode = EndMode.RETURN)
        assertTrue(t.headingBack(day)); assertEquals("Office", t.target(END, day)!!.name)
        val r = Reports.build(t.copy(ends = mapOf(day to t.endStop(day)!!.copy(arrivedAt = 11 * h, departedAt = 11 * h, plan = Planned(11 * h, 1000.0, 9000.0), run = Run(1800.0, 1700.0, 90.0), drivenMeters = 11_000.0))), day, 0)
        assertEquals(3, r.legs.size); assertEquals(2, r.visited); assertEquals(45_000.0, r.meters, 1e-6); assertEquals(6000.0, r.drive, 1e-6); assertEquals(27.0, r.average!!, 1e-6); assertEquals(118.0, r.top!!, 1e-6)
        assertEquals(300.0, r.legs[0].diff!!, 1e-6); assertEquals(1, r.onTime); assertEquals(2, r.judged); assertEquals(800.0, r.standing, 1e-6); assertEquals("A", r.slowest!!.stop.name); assertEquals(3.0 * 3600, r.out!!, 1e-6); assertEquals(1, r.skipped.size)
        val w = Reports.workbook(t, day, r, Vehicle(make = "VW", litres = 8.0, price = 20.0), Driver(name = "Anna")) { "x" }
        java.io.File("/tmp/report-test.xlsx").runCatching { writeBytes(w) }
        assertEquals(listOf("Route", "T"), SheetReader.read(w)[1])
    }

    @Test fun readsFuelAndRepairSlips() {
        val a = SlipReader.read(listOf("ENGEN NELSON MANDELA", "Tel 051 444 1234", "VAT No 4123456789", "Date 17/12/2026 14:32", "Diesel 50ppm", "45.32 L @ R23.40/L", "TOTAL R 1 060.49", "VAT @ 15% 138.33", "CASH 1100.00", "CHANGE 39.51"))
        assertEquals(1060.49, a.amount!!, 1e-6); assertEquals(45.32, a.litres!!, 1e-6); assertEquals(23.40, a.price!!, 1e-6); assertEquals(d("2026-12-17"), a.date); assertEquals("Engen Nelson Mandela", a.supplier); assertTrue(a.fuel)
        val b = SlipReader.read(listOf("Shell Brandwag", "2026-12-03", "Pump 4  Unleaded 95", "Litres  38,210", "Price  22,95", "Amount  876,92", "Odo: 121 450"))
        assertEquals(876.92, b.amount!!, 1e-6); assertEquals(38.21, b.litres!!, 1e-6); assertEquals(121450.0, b.odometer!!, 1e-6); assertEquals(d("2026-12-03"), b.date)
        val c = SlipReader.read(listOf("TAX INVOICE", "Bloem Auto Service", "12 Nov 2026", "Labour 1,200.00", "Oil filter 245.50", "Subtotal 1,445.50", "VAT 216.83", "Total due 1,662.33"))
        assertEquals(1662.33, c.amount!!, 1e-6); assertNull(c.litres); assertFalse(c.fuel); assertEquals("Bloem Auto Service", c.supplier); assertEquals(d("2026-11-12"), c.date)
        // The label and its amount come back as separate columns
        val r = SlipReader.rows(listOf(SlipReader.Word("TOTAL", 10, 100, 120), SlipReader.Word("DATE 01/12/26", 10, 60, 80), SlipReader.Word("R 512.00", 200, 102, 122)))
        assertEquals(listOf("DATE 01/12/26", "TOTAL  R 512.00"), r); assertEquals(512.0, SlipReader.read(r).amount!!, 1e-6)
        assertNull(SlipReader.read(emptyList()).amount)
    }

    @Test fun actualCostsAndConsumption() {
        fun f(odo: Double, l: Double, full: Boolean = true) = Expense(date = d("2026-12-01").toEpochDay(), litres = l, odometer = odo, full = full, amount = l * 20)
        val fills = listOf(f(1000.0, 60.0), f(1300.0, 20.0, false), f(1700.0, 43.0))
        assertEquals(9.0, Costs.measured(fills)!!, 1e-9); assertNull(Costs.measured(fills.take(2)))
        val v = Vehicle(value = 1_400_000.0)
        val a = Costs.actual(2027, v, fills + Expense(date = d("2026-12-02").toEpochDay(), kind = Spend.TOLL, amount = 999.0) + Expense(date = d("2026-02-02").toEpochDay(), kind = Spend.REPAIR, amount = 999.0), 250.0, 1000.0, d("2027-04-01"))!!
        assertEquals(2460.0, a.spent, 1e-6); assertEquals(800_000.0 / 7, a.wear, 1e-6); assertEquals((2460 + 800_000.0 / 7) / 4, a.rand, 1e-6)
        assertEquals(0.0, Costs.actual(2027, v.copy(owner = Owner.LEASED), fills, 1.0, 2.0, d("2027-04-01"))!!.wear, 0.0); assertNull(Costs.actual(2027, v.copy(owner = Owner.COMPANY), fills, 1.0, 2.0, d("2027-04-01")))
        val w = Logbook.workbook(2027, listOf(Drive(d("2026-12-17"), "A", "B", 12.0, true, "x")), v.copy(odometer = mapOf(2027 to Odometer(1.0, 1001.0))), null, null, fills + Expense(date = d("2026-12-20").toEpochDay(), kind = Spend.REPAIR, amount = 500.0, supplier = "Auto"), a)
        java.io.File("/tmp/costs-test.xlsx").runCatching { writeBytes(w) }
    }

    @Test fun remindersComeOnceOnTime() {
        val t = d("2026-12-17").toEpochDay()
        val v = Vehicle("v", make = "VW", discUntil = t + 20, serviceKm = 30_000.0, serviceBy = t + 100, tyresKm = 60_000.0); val w = Vehicle("w", make = "Old", discUntil = t - 5, usedUntil = t - 1)
        assertEquals(29_500.0, Care.odometer(listOf(Care.Reading(t - 9, 29_300.0), Care.Reading(t - 30, 28_000.0))) { if (it == t - 9) 200.0 else 999.0 }!!, 1e-6)
        val l = Care.due(listOf(v, w), listOf(Driver("a", "Anna", licenceUntil = t + 45), Driver("b", "Piet", licenceUntil = t + 90)), t) { 29_500.0 }
        assertEquals(setOf(DueKind.DISC, DueKind.SERVICE, DueKind.LICENCE), l.map { it.kind }.toSet()); assertEquals(500.0, l.first { it.kind == DueKind.SERVICE }.kmLeft!!, 1e-6); assertNull(l.first { it.kind == DueKind.SERVICE }.date)
        fun key(days: Long) = Care.due(listOf(v.copy(discUntil = t + days, serviceKm = 0.0)), emptyList(), t) { null }.single().key.substringAfterLast(':')
        assertEquals(listOf("d30", "d30", "d7", "d7", "d1", "d0", "d0"), listOf(29L, 8L, 7L, 2L, 1L, 0L, -9L).map { key(it) })
    }

    @Test fun invoiceAddsUp() {
        val i = Invoice(number = 7, date = 1, due = 31, client = "Acme", vat = true, lines = listOf(InvoiceLine("Travel", 45.9, "km", 4.95), InvoiceLine("Time", 1.25, "h", 650.0)))
        assertEquals("INV-0007", i.code); assertEquals(227.21 + 812.5, i.net, 1e-9); assertEquals(155.96, i.tax, 1e-9); assertEquals(1195.67, i.total, 1e-9); assertEquals(0.0, i.copy(vat = false).tax, 0.0)
        val b = Business("Me", "Street 1", "4"); assertTrue(i.missing(b).isEmpty()); assertEquals(1, i.copy(lines = listOf(InvoiceLine("x", 1.0, "", 9000.0))).missing(b).size)
    }

    @Test fun monthPerVehicleAndDriver() {
        val z = java.time.ZoneId.of("UTC"); fun ms(s: String) = d(s).atStartOfDay(z).toInstant().toEpochMilli()
        fun day(x: Long) = java.time.Instant.ofEpochMilli(x).atZone(z).toLocalDate()
        val m = listOf(Moved("a", "x", ms("2026-12-01"), ms("2026-12-01") + 3600_000, 60_000.0, true), Moved("b", "x", ms("2026-12-02"), ms("2026-12-02") + 1800_000, 20_000.0, false), Moved("a", "x", ms("2026-11-30"), ms("2026-11-30") + 1, 9.0, true))
        val s = listOf(Expense(vehicle = "a", date = d("2026-12-05").toEpochDay(), amount = 900.0, litres = 40.0), Expense(vehicle = "a", date = d("2026-12-05").toEpochDay(), kind = Spend.TOLL, amount = 60.0))
        val v = Monthly.build(java.time.YearMonth.of(2026, 12), false, m, s, emptyList(), ::day); assertEquals(listOf("a", "b"), v.map { it.id }); assertEquals(960.0, v[0].spent, 0.0); assertEquals(900.0, v[0].fuel, 0.0); assertEquals(60.0, v[0].average!!, 1e-6); assertEquals(0.0, v[1].business, 0.0)
        val x = Monthly.build(java.time.YearMonth.of(2026, 12), true, m, s, emptyList(), ::day).single(); assertEquals(80_000.0, x.meters, 0.0); assertEquals(2, x.drives)
        java.io.File("/tmp/month-test.xlsx").runCatching { writeBytes(Monthly.workbook("December 2026", v.map { "Car" to it }, listOf("Anna" to x))) }
    }

    /** Two groups of stops on opposite sides of the start must go to different vehicles. */
    @Test fun splitsFairlyWithinTheLoad() {
        val xs = doubleArrayOf(0.0, 100.0, 110.0, 120.0, -100.0, -110.0, -120.0)
        val sec = Array(7) { a -> FloatArray(7) { b -> Math.abs(xs[a] - xs[b]).toFloat() } }; val order = listOf(1, 2, 3, 6, 5, 4)
        val r = Splitter.split(order, sec, 0, { 10.0 }, { 100.0 }, { 1 }, listOf(Room(), Room()))!!
        assertEquals(setOf(setOf(1, 2, 3), setOf(4, 5, 6)), r.map { it.toSet() }.toSet())
        // One small bakkie and one big one: the small one gets two stops at most
        val s = Splitter.split(order, sec, 0, { 10.0 }, { 100.0 }, { 1 }, listOf(Room(kg = 200.0), Room(parcels = 5)))!!
        assertTrue(s[0].size <= 2); assertEquals(6, s.sumOf { it.size }); assertEquals(order, (if (s[0].firstOrNull() == 1) s[0] + s[1] else s[1] + s[0]))
        assertNull(Splitter.split(order, sec, 0, { 10.0 }, { 100.0 }, { 1 }, listOf(Room(kg = 200.0), Room(kg = 300.0))))
        val big = (1..300).toList(); val m = Array(302) { FloatArray(302) { 60f } }; val t0 = System.currentTimeMillis()
        val b = Splitter.split(big, m, 301, { 300.0 }, { 1.0 }, { 0 }, List(6) { Room() })!!; assertTrue(b.all { it.size == 50 }); println("split 300 in ${System.currentTimeMillis() - t0} ms")
    }

    @Test fun speedLimitsSitInTheRightPlace() {
        val l = Limits.along(listOf(500.0 to 60, 490.0 to 60, 1000.0 to null, 2010.0 to 120, 10.0 to 255), 4000.0)
        assertEquals(listOf(60, 120), l.map { it.kmh }); assertEquals(60, Limits.at(l, 900.0)); assertNull(Limits.at(l, 1500.0)); assertEquals(120, Limits.at(l, 2500.0))
        assertTrue(Limits.along(listOf(500.0 to 60), 4000.0).isEmpty())
        val m = RunMeter(false); for (i in 0..10) m.add(p, 20.0, 5.0, i * 1000L, 60); assertEquals(10.0, m.over, 1e-6); for (i in 11..15) m.add(p, 17.5, 5.0, i * 1000L, 60); assertEquals(10.0, m.over, 1e-6)
    }

    @Test fun noticedDriveEndsByItself() {
        val s = TripSense(0); var t = 0L; var lat = -29.0
        fun go(v: Double, sec: Int) = repeat(sec / 6) { t += 6000; lat += v * 6 / 111195; s.add(LatLng(lat, 26.0), 10.0, t) }
        go(15.0, 600); assertFalse(s.over(t)); go(0.0, 240); assertFalse(s.over(t)); go(15.0, 300); val end = t; s.exit(t); go(1.0, 60); assertFalse(s.over(t + 60_000)); assertTrue(s.over(t + 125_000)); assertTrue(s.real); assertEquals(13_450.0, s.meters, 150.0); assertEquals(end.toDouble(), s.moved.toDouble(), 61_000.0)
        val w = TripSense(0); w.add(p, 10.0, 1); w.add(LatLng(p.lat + .001, p.lng), 10.0, 60_000); assertFalse(w.real)
    }

    @Test fun readsTicketsAndBookings() {
        val f = TicketReader.read(listOf("FlySafair", "BOARDING PASS", "Passenger BOTHA/ANNA MS", "Flight FA 212", "JNB → CPT", "Date 22 DEC 2026", "Departure 09:40   Boarding 09:00", "Gate A12  Seat 14C", "Booking ref: K7XQ2P", "Total fare R 1 249.00"))
        assertEquals(Booking.FLIGHT, f.kind); assertEquals("JNB", f.from); assertEquals("CPT", f.to); assertEquals(9 * 60 + 40, f.time); assertEquals(d("2026-12-22"), f.date); assertEquals("K7XQ2P", f.ref); assertEquals(1249.0, f.amount!!, 1e-6); assertEquals("FlySafair", f.company); assertEquals(120, f.kind.early)
        val t = TicketReader.read(listOf("Deutsche Bahn", "Online-Ticket", "Von  München Hbf", "Nach  Salzburg Hbf", "Fahrt am 14.07.2027", "Abfahrt 08:28  Ankunft 10:01", "Gleis 12", "Preis 39,90 €", "Auftragsnummer 834512776"))
        assertEquals(Booking.TRAIN, t.kind); assertEquals("München Hbf", t.from); assertEquals("Salzburg Hbf", t.to); assertEquals(8 * 60 + 28, t.time); assertEquals(d("2027-07-14"), t.date); assertEquals(39.9, t.amount!!, 1e-6); assertEquals("EUR", t.currency)
        val b = TicketReader.read(listOf("Intercape Mainliner", "Bloemfontein -> Cape Town", "Date: 2026-12-28", "Departs 19:30", "Ticket no 55821934", "Amount paid R650.00"))
        assertEquals(Booking.BUS, b.kind); assertEquals("Bloemfontein", b.from); assertEquals("Cape Town", b.to); assertEquals(19 * 60 + 30, b.time); assertEquals(650.0, b.amount!!, 1e-6)
        val h = TicketReader.read(listOf("Booking confirmation", "Hotel Sacher Wien", "Check-in: Fri 16 Jul 2027 from 15:00", "Check-out: Sun 18 Jul 2027", "2 nights", "Total price € 812.00", "Confirmation number 4421987"))
        assertEquals(Booking.STAY, h.kind); assertEquals("Hotel Sacher Wien", h.from); assertEquals(15 * 60, h.time); assertEquals(d("2027-07-16"), h.date); assertEquals(812.0, h.amount!!, 1e-6)
        val a = TicketReader.read(listOf("Appointment reminder", "Dr. J. van Wyk", "Medi-Clinic Bloemfontein", "Thursday 07/01/2027 at 09:00"))
        assertEquals(Booking.APPOINTMENT, a.kind); assertEquals(9 * 60, a.time); assertEquals(d("2027-01-07"), a.date); assertEquals(10, a.kind.early)
    }

    /** Android reads "[:" as the start of a named character class, so such a pattern crashes on a phone but not here. */
    @Test fun noPatternStartsASetWithAColon() {
        val bad = java.io.File("app/src/main/java").walk().plus(java.io.File("../app/src/main/java").walk()).plus(java.io.File("/home/claude/routemeshort/app/src/main/java").walk())
            .filter { it.extension == "kt" }.filter { f -> f.readLines().any { "Regex(" in it && "[:" in it } }.map { it.name }.toSet()
        assertTrue("Patterns with [: in $bad", bad.isEmpty())
    }
}

class ScenicTest {
    private fun s(name: String, lat: Double, lng: Double, night: Boolean = false) = za.co.houtenhuiz.routemeshort.core.ScenicStop(name, za.co.houtenhuiz.routemeshort.core.LatLng(lat, lng), night = night)
    private val coast = listOf(
        s("A", -34.0, 22.0, true), s("B", -34.0, 22.2), s("C", -34.0, 22.4, true), s("D", -34.0, 22.6, true),
        s("E", -34.0, 22.8), s("F", -34.0, 23.0, true), s("G", -34.0, 23.2), s("H", -34.0, 23.4, true),
    )

    @org.junit.Test fun oneDayHasNoNights() {
        org.junit.Assert.assertEquals(emptyList<Int>(), za.co.houtenhuiz.routemeshort.core.ScenicPlanner.nights(coast, 1))
        org.junit.Assert.assertEquals(List(8) { 0 }, za.co.houtenhuiz.routemeshort.core.ScenicPlanner.split(coast, 1))
    }

    @org.junit.Test fun nightsAreSpreadOverPlacesToSleep() {
        val p = za.co.houtenhuiz.routemeshort.core.ScenicPlanner
        // Two days: halfway is between D and E, and D is a place to sleep
        org.junit.Assert.assertEquals(listOf(3), p.nights(coast, 2))
        org.junit.Assert.assertEquals(listOf(0, 0, 0, 0, 1, 1, 1, 1), p.split(coast, 2))
        // Three days: thirds fall near C and F, both places to sleep
        org.junit.Assert.assertEquals(listOf(2, 5), p.nights(coast, 3))
        // Never the first or last stop, always in order, never twice
        for (d in 2..8) { val n = p.nights(coast, d); org.junit.Assert.assertEquals(n.sorted().distinct(), n); org.junit.Assert.assertTrue(n.all { it in 1..6 }) }
    }

    @org.junit.Test fun tooFewPlacesToSleepUsesAnyStop() {
        val p = za.co.houtenhuiz.routemeshort.core.ScenicPlanner
        val n = p.nights(coast, 6)
        org.junit.Assert.assertEquals(5, n.size)
        org.junit.Assert.assertEquals(5, p.split(coast, 6).last())
        // More days than there are stops between the ends: one night at each of them
        org.junit.Assert.assertEquals(6, p.split(coast, 20).last())
    }
}
