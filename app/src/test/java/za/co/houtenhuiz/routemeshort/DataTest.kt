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
            custom = listOf(CustomField("Order", "77")), photo = "a.jpg", arrivedAt = 5, departedAt = 9, skipped = true, drivenMeters = 12.5, email = "a@b.c", ticks = listOf(Tick("t", true)), parcels = listOf(Parcel("1", true)), proof = listOf("p.jpg"), signature = "s.png", signedBy = "Q", arrivedPos = p, plan = Planned(7, 1.5, 2.5), run = Run(3.0, 2.0, 88.5))
        val t = Trip(name = "T", date = 20438, mode = TravelMode.WALK, start = Place(name = "S", pos = p), endMode = EndMode.PLACE, end = Place(name = "E", pos = p), finishBy = 1000,
            stops = listOf(s, Stop(name = "B", pos = p)), legs = mapOf("a>b" to LegCost(1.5, 2.5, true)), optimised = setOf(20438), startedAt = mapOf(20438L to 99L), repeat = Repeat(Every.WEEK, setOf(1, 3)), series = "z", vehicle = "c", driver = "d", ends = mapOf(20438L to Stop(id = END, name = "S", pos = p, arrivedAt = 7, run = Run(3.0, 2.0, 88.5))))
        assertEquals(t, Json.trip(JSONObject(Json.trip(t).toString())))
        val x = Settings(orsKey = "k", voice = Voice.AFRIKAANS, fields = setOf(Field.NOTE, Field.TIME), customNames = listOf("Order"), home = t.start, theme = ThemeMode.DARK, showStreet = false, drivePrompt = Prompt.BOTH, walkPrompt = Prompt.SILENT, lang = AppLang.AFRIKAANS, mainVehicle = "c", mainDriver = "d",
            vehicles = listOf(Vehicle("c", "N", "M", "T", "2017", "R", "VIN", Fuel.DIESEL, 8.5, 23.0, Owner.LEASED, 400000.0, 5, 9, false, false, mapOf(2027 to Odometer(1.0, null))), Vehicle("e")), drivers = listOf(Driver("d", "Anna", "7", "082", "L", 20500, "T"), Driver("f")), backupFolder = "f", lastBackup = 7)
        // A phone that had the voice on in version 1.0 keeps it, next to the sounds
        assertEquals(Prompt.BOTH, Json.settings(JSONObject("""{"voice":"ENGLISH","sound":true}""")).drivePrompt); assertEquals(Prompt.SILENT, Json.settings(JSONObject("""{"voice":"OFF","sound":false}""")).walkPrompt)
        assertEquals(x, Json.settings(JSONObject(Json.settings(x).toString())))
        assertEquals(Settings(), Json.settings(JSONObject()))
    }

    @Test fun oldVehicleDetailsMoveAlong() {
        val s = Json.settings(JSONObject("""{"litres":8.5,"price":23.4,"vehicle":"Chevrolet Trailblazer","reg":"ABC 123 FS","odo":{"2027":{"o":120000}}}"""))
        val v = s.vehicles.single(); assertEquals("Chevrolet Trailblazer", v.title); assertEquals(120000.0, v.odometer[2027]!!.open!!, 0.0); assertEquals(v, s.car); assertEquals(1.989, v.cost(1000.0)!!, 1e-6)
        val e = LogEntry("x", 1, 2, "a", "b", 5.0, "t"); assertEquals(v.id, s.carOf(e)); assertEquals(e.copy(vehicle = "c", driver = "d"), Json.log(JSONObject(Json.log(e.copy(vehicle = "c", driver = "d")).toString()))); assertNull(Json.log(JSONObject(Json.log(e).toString())).vehicle)
    }
}
