package za.co.houtenhuiz.routemeshort

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*

class DataTest {
    @Test fun tripSurvivesSaving() {
        val p = LatLng(-29.1, 26.2)
        val s = Stop(name = "A \"quoted\"", pos = p, from = 540, to = 600, date = 20439, optional = true, lock = Lock.POSITION, lockPos = 3, contact = "Anna", phone = "082", note = "x\ny", remind = true,
            custom = listOf(CustomField("Order", "77")), photo = "a.jpg", arrivedAt = 5, departedAt = 9, skipped = true, drivenMeters = 12.5, email = "a@b.c", ticks = listOf(Tick("t", true)), parcels = listOf(Parcel("1", true)), proof = listOf("p.jpg"), signature = "s.png", signedBy = "Q", arrivedPos = p, plan = Planned(7, 1.5, 2.5), run = Run(3.0, 2.0, 88.5, 4.0), load = 12.5)
        val t = Trip(name = "T", date = 20438, mode = TravelMode.WALK, start = Place(name = "S", pos = p), endMode = EndMode.PLACE, end = Place(name = "E", pos = p), finishBy = 1000,
            stops = listOf(s, Stop(name = "B", pos = p)), legs = mapOf("a>b" to LegCost(1.5, 2.5, true)), optimised = setOf(20438), startedAt = mapOf(20438L to 99L), repeat = Repeat(Every.WEEK, setOf(1, 3)), series = "z", vehicle = "c", driver = "d", ends = mapOf(20438L to Stop(id = END, name = "S", pos = p, arrivedAt = 7, run = Run(3.0, 2.0, 88.5))))
        assertEquals(t, Json.trip(JSONObject(Json.trip(t).toString())))
        val x = Settings(orsKey = "k", voice = Voice.AFRIKAANS, fields = setOf(Field.NOTE, Field.TIME), customNames = listOf("Order"), home = t.start, theme = ThemeMode.DARK, showStreet = false, drivePrompt = Prompt.BOTH, walkPrompt = Prompt.SILENT, lang = AppLang.AFRIKAANS, business = Business("B", "A", "V", "P", "E", "K\n1", 4.95, 650.0, 100.0, 14, 8), tell = Tell.SMS, limits = false, checkFirst = true, detect = true, reminded = setOf("k"), mainVehicle = "c", mainDriver = "d",
            vehicles = listOf(Vehicle("c", "N", "M", "T", "2017", "R", "VIN", Fuel.DIESEL, 8.5, 23.0, Owner.LEASED, 400000.0, 5, 9, false, false, mapOf(2027 to Odometer(1.0, null)), Room(900.0, 40), 20600, 123.0, 20601, 124.0), Vehicle("e")), drivers = listOf(Driver("d", "Anna", "7", "082", "L", 20500, "T"), Driver("f")), backupFolder = "f", lastBackup = 7)
        // A phone that had the voice on in version 1.0 keeps it, next to the sounds
        assertEquals(Prompt.BOTH, Json.settings(JSONObject("""{"voice":"ENGLISH","sound":true}""")).drivePrompt); assertEquals(Prompt.SILENT, Json.settings(JSONObject("""{"voice":"OFF","sound":false}""")).walkPrompt)
        assertEquals(x, Json.settings(JSONObject(Json.settings(x).toString())))
        // A settings file from before the welcome screen means the app is already in use
        assertEquals(Settings(welcomed = true), Json.settings(JSONObject())); assertFalse(Json.settings(Json.settings(Settings())).welcomed)
    }

    @Test fun oldVehicleDetailsMoveAlong() {
        val s = Json.settings(JSONObject("""{"litres":8.5,"price":23.4,"vehicle":"Chevrolet Trailblazer","reg":"ABC 123 FS","odo":{"2027":{"o":120000}}}"""))
        val v = s.vehicles.single(); assertEquals("Chevrolet Trailblazer", v.title); assertEquals(120000.0, v.odometer[2027]!!.open!!, 0.0); assertEquals(v, s.car); assertEquals(1.989, v.cost(1000.0)!!, 1e-6)
        val e = LogEntry("x", 1, 2, "a", "b", 5.0, "t"); assertEquals(v.id, s.carOf(e)); assertEquals(e.copy(vehicle = "c", driver = "d"), Json.log(JSONObject(Json.log(e.copy(vehicle = "c", driver = "d")).toString()))); assertNull(Json.log(JSONObject(Json.log(e).toString())).vehicle)
    }

    @Test fun slipsChecksAndInvoicesSurviveSaving() {
        val e = Expense("1", "c", 20500, Spend.REPAIR, 12.5, 3.0, 1000.0, false, "S", "n", "p.jpg"); assertEquals(e, Json.expense(JSONObject(Json.expense(e).toString())))
        val c = Check("1", "c", "d", 5, 1000.0, 4, listOf(CheckItem("Brakes", false, "soft", listOf("a.jpg"), true), CheckItem("Mirrors")), "s.png", true); assertEquals(c, Json.check(JSONObject(Json.check(c).toString())))
        val i = Invoice("1", 7, 20500, 20530, "C", "A", "V", "E", listOf(InvoiceLine("t", 1.5, "km", 4.95)), true, "n", true); assertEquals(i, Json.invoice(JSONObject(Json.invoice(i).toString())))
        val l = LogEntry("x", 1, 2, "a", "b", 5.0, "t", auto = true); assertEquals(l, Json.log(JSONObject(Json.log(l).toString())))
        assertEquals(listOf(510.0 to 60, 20.0 to null), SpeedLimits.parse("""{"edges":[{"length":0.51,"speed_limit":60},{"length":0.02}]}"""))
    }
}
