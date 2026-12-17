package za.co.houtenhuiz.routemeshort

import android.Manifest
import android.location.Location
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Tasks
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Hit
import za.co.houtenhuiz.routemeshort.data.ThemeMode
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.ui.Share
import za.co.houtenhuiz.routemeshort.ui.scanned
import java.time.LocalDate

/** Uses the app like a person would: search, optimise, drive, arrive. Saves a picture of every screen. */
@RunWith(AndroidJUnit4::class)
class WalkThroughTest {
    @get:Rule(order = 0) val permit: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private var n = 0

    private fun sh(cmd: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }
    private fun shot(name: String, wait: Long = 1200) { val end = System.currentTimeMillis() + wait; while (System.currentTimeMillis() < end) { rule.mainClock.advanceTimeBy(200); rule.waitForIdle(); Thread.sleep(200) }; Thread.sleep(700); sh("screencap -p /data/local/tmp/shots/%02d-$name.png".format(++n)) }
    private fun until(ms: Long = 40_000, f: () -> Boolean) { try { rule.waitUntil(ms) { f() } } catch (e: Throwable) { shot("FAILED", 300); throw e } }
    private fun seen(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(ins.targetContext) }
    private fun at(p: LatLng, speed: Float = 13f) {
        val l = Location("gps").apply { latitude = p.lat; longitude = p.lng; accuracy = 5f; this.speed = speed; bearing = 0f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }
        Tasks.await(fused.setMockLocation(l))
    }

    @Test fun planAndDrive() {
        sh("mkdir -p /data/local/tmp/shots")
        sh("appops set ${ins.targetContext.packageName} android:mock_location allow")
        Tasks.await(fused.setMockMode(true))
        val home = LatLng(-29.1170, 26.2230); at(home, 0f)
        val vm = rule.activity.vm
        rule.runOnUiThread { vm.locate() }
        shot("home", 3000)

        rule.onNodeWithText("New route").performClick(); until { seen("Name, such as") }
        rule.onNodeWithText("Name, such as Monday clients").performTextInput("Thursday clients"); shot("new-route")
        rule.onNodeWithText("Add stops").performClick()
        until { seen("Paste a list") }; shot("add")
        rule.onNodeWithTag("search").performTextInput("Loch Logan")
        until { seen("Willows") }; shot("search")
        rule.onAllNodesWithText("Willows", substring = true)[0].performClick()
        until { seen("1 stop") }; shot("added")

        rule.onNodeWithText("Paste a list").performClick()
        rule.onNodeWithTag("paste").performTextInput("1. 20 Nelson Mandela Drive, Bloemfontein | Anna | 082 123 4567\nMimosa Mall Bloemfontein\n-29.1391, 26.1930")
        rule.onNodeWithText("Find 3 addresses").performClick()
        until { seen("Found ") }; shot("paste")
        rule.onNodeWithText("Add 3 stops").performClick(); until { seen("4 stops") }
        println("PASTED " + vm.store.trips.value.single().stops.joinToString(" / ") { "${it.name} (${it.address}) approx=${it.approx} ${it.phone}" })
        shot("pasted"); for (k in 3 downTo 1) { rule.onNodeWithText("Undo").performClick(); until { vm.store.trips.value.single().stops.size == k } }
        val id = vm.store.trips.value.single().id
        rule.runOnUiThread {
            val places = listOf("Universitas Hospital" to LatLng(-29.1186, 26.1845), "Preller Square" to LatLng(-29.1391, 26.1930), "Bram Fischer Airport" to LatLng(-29.0964, 26.2980), "Northridge Mall" to LatLng(-29.0717, 26.2148), "Free State Stadium" to LatLng(-29.1172, 26.2087), "Langenhoven Park" to LatLng(-29.0869, 26.1590))
            places.forEachIndexed { i, (name, p) -> vm.pick(id, Purpose.STOP, Hit(name, "Bloemfontein", p, approx = i == 5)) }
            vm.editTrip(id) { it.copy(start = Place(name = "Office", pos = home), endMode = EndMode.RETURN, departMin = 480, date = LocalDate.now().toEpochDay()) }
            val s = vm.store.trip(id)!!.stops.first { it.name == "Preller Square" }
            vm.saveStop(id, s.copy(from = 540, to = 600, contact = "Reception", phone = "051 000 0000", email = "reception@example.com", ticks = listOf(Tick("Collect signed form"), Tick("Read the meter")), parcels = listOf(Parcel("6001234567890"), Parcel("6009876543210")), note = "Use the back gate", remind = true, custom = listOf(CustomField("Order number", "1042"))))
            vm.store.editSettings { it.copy(
                vehicles = listOf(Vehicle("car", make = "Chevrolet", model = "Trailblazer", year = "2017", reg = "ABC 123 FS", fuel = Fuel.DIESEL, litres = 8.5, price = 23.4, value = 420000.0, odometer = mapOf(2027 to Odometer(120000.0, 121000.0))), Vehicle("van", name = "Delivery bakkie", make = "Isuzu", model = "D-Max", reg = "XYZ 456 FS")),
                drivers = listOf(Driver("anna", "Anna Botha", "E12", "082 000 0000"), Driver("piet", "Piet Nel"))) }
            vm.store.addVisit(Visit(name = "Preller Square", pos = LatLng(-29.1391, 26.1930), arrived = 1764500000000, left = 1764501300000, trip = "Old")); vm.store.addVisit(Visit(name = "Preller Square", pos = LatLng(-29.1391, 26.1930), arrived = 1765500000000, left = 1765501200000, trip = "Old"))
            vm.back()
        }
        until { seen("Optimise") }; shot("unplanned", 5000)
        rule.onNodeWithText("Optimise").performClick()
        until(90_000) { vm.busy == null && id in vm.store.trips.value.filter { it.optimised.isNotEmpty() }.map { it.id } }
        println("MESSAGE ${vm.message}")
        shot("planned", 9000)
        val trip = vm.store.trip(id)!!
        val plan = vm.timeline(trip, trip.date)
        println("PLAN " + plan.rows.joinToString { "${Fmt.clock(it.arrive)} ${it.stop.name}" } + " km=${Fmt.km(plan.totalMeters)} est=${plan.estimated}")
        assertFalse(plan.estimated); assertEquals(7, plan.rows.size)
        assertEquals(0.0, plan.rows.sumOf { it.late }, 1.0)
        val pdf = Share.buildPdf(ins.targetContext, trip, trip.date, plan)
        sh("rm -f /data/local/tmp/shots/sheet.pdf"); toShell(pdf.readBytes(), "sheet.pdf")

        rule.runOnUiThread { vm.open(Screen.StopView(id, trip.stops.first { it.name == "Preller Square" }.id)) }
        shot("stop"); rule.runOnUiThread { vm.back() }
        rule.onNodeWithContentDescription("Route settings").performClick(); shot("setup", 2000)
        sh("input keyevent 4"); Thread.sleep(800)
        rule.runOnUiThread { while (vm.stack.size > 1) vm.back(); vm.tab(Screen.SettingsView) }
        shot("settings", 2000)
        rule.runOnUiThread { vm.open(Screen.About) }; shot("about")
        rule.runOnUiThread { vm.back(); vm.tab(Screen.NearbyView(za.co.houtenhuiz.routemeshort.data.Kind.FUEL)) }
        until(90_000) { seen("km") || seen("Nothing found") || seen("Couldn't reach") }; shot("nearby", 6000)
        rule.onNodeWithText("Sleep").performClick(); until(90_000) { seen("otel") || seen("ouse") || seen("Couldn't reach") }; shot("sleep", 5000); rule.runOnUiThread { }
        rule.runOnUiThread { vm.tab(Screen.Home) }; shot("home-route", 4000)
        println("WEATHER ${vm.local?.hour} ${vm.town}")
        rule.runOnUiThread { vm.back(); vm.store.editSettings { it.copy(theme = ThemeMode.DARK) }; vm.open(Screen.TripView(id)) }; shot("dark", 9000)
        rule.runOnUiThread { vm.back(); vm.open(Screen.Pin(id, null, Purpose.STOP, home)) }; shot("pin", 9000)
        rule.runOnUiThread { vm.back(); vm.open(Screen.TripView(id)) }

        // Drive the first leg
        rule.onNode(hasText("Start") and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button)).performClick()
        until { NavSession.state.value != null }
        at(home, 0f); shot("nav-start", 500)
        until { at(home, 5f); Thread.sleep(700); NavSession.state.value?.progress != null }
        val leg = NavSession.state.value!!.leg!!
        println("LEG " + leg.steps.joinToString { "${it.turn} ${it.street} ${it.meters.toInt()}" })
        val path = ArrayList<LatLng>()
        for (i in 1 until leg.points.size) { val a = leg.points[i - 1]; val b = leg.points[i]; val k = (Geo.distance(a, b) / 30).toInt() + 1; for (j in 0 until k) path += LatLng(a.lat + (b.lat - a.lat) * j / k, a.lng + (b.lng - a.lng) * j / k) }
        path += leg.points.last()
        val shown = HashSet<Turn>()
        for (p in path) {
            at(p); Thread.sleep(850); rule.waitForIdle()
            val st = NavSession.state.value ?: break
            if (st.progress?.road?.isNotBlank() == true && shown.size == 1 && st.progress.toTurn > 60 && st.progress.street.isNotBlank() && n < 60) { n += 40; shot("nav-street", 300) }
            if (st.arrived) break
            assertFalse("off route", st.progress!!.offRoute)
            if (st.progress.toTurn in 30.0..400.0 && shown.add(st.progress.turn)) shot("nav-" + st.progress.turn.name.lowercase(), 200)
            if (shown.size == 2 && n < 100) { n += 100; rule.onNodeWithContentDescription(st.progress.turn.name.lowercase().replace('_', ' '), substring = true).performClick(); shot("nav-panel", 7000); rule.onNodeWithText("Back to the arrow").performClick() }
        }
        until { NavSession.state.value?.arrived == true }
        shot("arrived")
        rule.onNodeWithText("Sign").performScrollTo().performClick(); until { seen("Sign here") }
        rule.onNodeWithText("Name of the person signing").performTextInput("Anna Botha"); shot("sign-name")
        rule.onNodeWithTag("sign").performTouchInput { down(percentOffset(.2f, .6f)); for (k in 1..24) moveTo(percentOffset(.2f + k * .025f, .55f + .12f * kotlin.math.sin(k * .9f))); up() }
        shot("sign"); rule.onNodeWithTag("sign").assertIsFocused()
        rule.onNodeWithText("Save").performClick(); until { vm.store.trip(id)!!.stops[0].signature != null }
        rule.runOnUiThread { val sid = NavSession.state.value!!.stopId; vm.editStop(id, sid) { it.copy(ticks = listOf(Tick("Collect signed form", true), Tick("Read the meter"))).scanned("6001234567890", true).first } }
        shot("arrived-signed")
        val pr = Share.buildProof(ins.targetContext, vm.store, vm.store.trip(id)!!, vm.store.trip(id)!!.stops[0]); toShell(pr.readBytes(), "proof.pdf")
        rule.onNodeWithText("Done, next stop").performClick()
        until { NavSession.state.value?.number == 2 && NavSession.state.value?.progress != null }
        shot("next")
        sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); shot("landscape", 2500); sh("settings put system user_rotation 0"); Thread.sleep(1500)
        val log = vm.store.log.value.single()
        println("LOG ${log.from} -> ${log.to} ${log.meters} of ${leg.meters}")
        assertEquals(leg.meters, log.meters, leg.meters * 0.08 + 60)
        // Leave the road: a new route must follow
        val here = path.last(); val away = LatLng(here.lat + 0.006, here.lng + 0.006); val before = NavSession.state.value!!.leg
        for (i in 0..14) { at(away); Thread.sleep(900) }
        until { NavSession.state.value!!.leg !== before }
        println("REROUTED ok")
        // Pretend Android closed the app halfway: the drive must come back by itself
        val where = NavSession.state.value!!.stopId
        rule.runOnUiThread { NavSession.stop(); vm.store.driving = id to trip.date; assertTrue(NavSession.resume(ins.targetContext)) }
        until { NavSession.state.value?.stopId == where }; println("RESUMED ok")
        rule.runOnUiThread { NavSession.stop() }
        shot("underway", 2500)
        // Finish the other stops by hand, then drive back to the office and read the report
        rule.runOnUiThread {
            vm.store.editTrip(id) { t -> var at = System.currentTimeMillis(); t.copy(stops = t.stops.mapIndexed { i, s -> if (s.closed) s else if (i == 4) s.copy(skipped = true) else { val a = at + 600_000; at = a + (s.visitMin + i * 3) * 60_000L; s.copy(arrivedAt = a, departedAt = at, run = Run(600.0, 480.0, 60.0 + i * 8), drivenMeters = 5200.0 + i * 900) } }) }
            NavSession.start(ins.targetContext, id, trip.date)
        }
        until { at(away, 5f); Thread.sleep(700); NavSession.state.value?.progress != null }
        assertTrue(NavSession.state.value!!.home); shot("way-back", 500)
        val home2 = NavSession.state.value!!.leg!!.points; var prev = home2.first()
        for (p in home2.drop(1)) { val k = (Geo.distance(prev, p) / 35).toInt() + 1; for (q in 1..k) { at(LatLng(prev.lat + (p.lat - prev.lat) * q / k, prev.lng + (p.lng - prev.lng) * q / k), 15f); Thread.sleep(700); if (NavSession.state.value?.arrived == true) break }; prev = p }
        until { NavSession.state.value?.arrived == true }; shot("back")
        rule.onNodeWithText("See the report").performClick(); until { seen("Travel report") }; shot("report", 2000)
        rule.onNodeWithText("Longest delay at a stop").performScrollTo(); shot("report-2"); rule.onNodeWithText("Back at Office").performScrollTo(); shot("report-3")
        val done = vm.store.trip(id)!!; val rep = Reports.build(done, trip.date, NavSession.dayStart(trip.date))
        println("REPORT km=${rep.meters} plan=${rep.planMeters} drive=${rep.drive} plan=${rep.planDrive} avg=${rep.average} top=${rep.top} standing=${rep.standing} first=${rep.legs[0].run} ${rep.legs[0].plan()} back=${rep.legs.last().run} ${rep.legs.last().plan()}")
        assertEquals("Office", vm.store.log.value.last().to); assertEquals("car", vm.store.log.value.last().vehicle); assertEquals("anna", done.driver); assertEquals(13.0 * 3.6, rep.legs[0].run!!.top, 1.0)
        assertNull(vm.store.driving)
        toShell(Share.buildReport(ins.targetContext, done, trip.date, rep, vm.store.settings.value.car(done), vm.store.settings.value.driver(done)).readBytes(), "report.pdf")
        // Copy the route without two of its stops
        rule.runOnUiThread { vm.back() }; shot("finished")
        rule.onNodeWithContentDescription("More").performClick(); rule.onNodeWithText("Copy route").performClick(); until { seen("Stops to take along") }
        rule.onAllNodesWithText("Northridge Mall").onLast().performScrollTo().performClick(); shot("copy")
        rule.onNodeWithText("Copy and edit").performClick(); until { vm.store.trips.value.size == 2 }; shot("copied", 4000)
        val copy = vm.store.trips.value.last(); assertEquals(6, copy.stops.size); assertTrue(copy.stops.none { it.closed || it.plan != null }); assertTrue(copy.startedAt.isEmpty() && copy.ends.isEmpty())
        rule.runOnUiThread { vm.tab(Screen.Home) }; shot("home-two"); rule.runOnUiThread { vm.store.removeTrip(copy.id); vm.tab(Screen.SettingsView) }; shot("settings-2")
        rule.onNodeWithText("Vehicles").performScrollTo().performClick(); until { seen("Add a vehicle") }; shot("vehicles"); rule.onNodeWithText("Delivery bakkie").assertIsDisplayed()
        rule.runOnUiThread { vm.open(Screen.VehicleView("car")) }; shot("vehicle"); rule.onNodeWithText("Tax year 2026").performScrollTo(); shot("vehicle-2")
        rule.runOnUiThread { vm.back(); vm.back(); vm.open(Screen.DriverView("anna")) }; shot("driver")
        rule.runOnUiThread { vm.tab(Screen.LogView) }; shot("log"); rule.onNodeWithText("Estimate from the SARS table").performClick(); shot("claim"); rule.onNodeWithText("Got it").performClick()
        val set = vm.store.settings.value; val dr = List(3) { Drive(LocalDate.now(), "Office", "Free State Stadium", 2.7, true, "Thursday clients", "Anna Botha") }
        toShell(Share.buildLogbook(ins.targetContext, 2027, dr, set.vehicles[0], set.drivers[0], CostScale.claim(2027, set.vehicles[0], 8.1, 1000.0, LocalDate.now())).readBytes(), "logbook.pdf")
        // Afrikaans, and a list of anything that was not translated
        rule.runOnUiThread { vm.store.editSettings { it.copy(lang = za.co.houtenhuiz.routemeshort.data.AppLang.AFRIKAANS, theme = ThemeMode.LIGHT) }; vm.tab(Screen.Home) }; shot("af-home", 3000)
        rule.runOnUiThread { vm.open(Screen.TripView(id)) }; shot("af-route", 7000)
        rule.runOnUiThread { vm.open(Screen.StopView(id, vm.store.trip(id)!!.stops.first { it.name == "Preller Square" }.id)) }; shot("af-stop")
        rule.runOnUiThread { vm.tab(Screen.SettingsView) }; shot("af-settings")
        rule.runOnUiThread { vm.tab(Screen.LogView) }; shot("af-log"); rule.runOnUiThread { vm.open(Screen.ReportView(id, trip.date)) }; shot("af-report"); rule.runOnUiThread { vm.back(); vm.open(Screen.VehicleView("car")) }; shot("af-vehicle"); rule.runOnUiThread { vm.back() }; rule.runOnUiThread { vm.open(Screen.Add(id, Purpose.STOP)) }; shot("af-add")
        println("UNTRANSLATED " + za.co.houtenhuiz.routemeshort.ui.Lang.missed.joinToString(" | "))
        rule.runOnUiThread { vm.tab(Screen.Home); rule.activity.onBackPressedDispatcher.onBackPressed() }; shot("af-exit")
        rule.onNodeWithText("Kanselleer").performClick()
        // Backup and restore
        val zip = java.io.ByteArrayOutputStream(); vm.store.backupZip(zip); rule.runOnUiThread { vm.store.removeTrip(id); assertEquals(1, vm.store.restoreAny(zip.toByteArray().inputStream())) }
        assertEquals(7, vm.store.trip(id)!!.stops.size)
        Tasks.await(fused.setMockMode(false))
    }

    private fun ReportLeg.plan() = "plan(${planMeters?.toInt()} m, ${planDrive?.toInt()} s) real(${meters?.toInt()} m, ${drive?.toInt()} s)"

    private fun toShell(bytes: ByteArray, name: String) {
        val (_, input) = ins.uiAutomation.executeShellCommandRw("dd of=/data/local/tmp/shots/$name").let { it[0] to it[1] }
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(bytes) }; Thread.sleep(500)
    }
}
