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
            custom = listOf(CustomField("Order", "77")), photo = "a.jpg", arrivedAt = 5, departedAt = 9, skipped = true, drivenMeters = 12.5, email = "a@b.c", ticks = listOf(Tick("t", true)), parcels = listOf(Parcel("1", true)), proof = listOf("p.jpg"), signature = "s.png", signedBy = "Q", arrivedPos = p)
        val t = Trip(name = "T", date = 20438, mode = TravelMode.WALK, start = Place(name = "S", pos = p), endMode = EndMode.PLACE, end = Place(name = "E", pos = p), finishBy = 1000,
            stops = listOf(s, Stop(name = "B", pos = p)), legs = mapOf("a>b" to LegCost(1.5, 2.5, true)), optimised = setOf(20438), startedAt = mapOf(20438L to 99L), repeat = Repeat(Every.WEEK, setOf(1, 3)), series = "z")
        assertEquals(t, Json.trip(JSONObject(Json.trip(t).toString())))
        val x = Settings(orsKey = "k", voice = Voice.AFRIKAANS, fields = setOf(Field.NOTE, Field.TIME), customNames = listOf("Order"), home = t.start, theme = ThemeMode.DARK, showStreet = false, drivePrompt = Prompt.BOTH, walkPrompt = Prompt.SILENT, lang = AppLang.AFRIKAANS, litres = 8.5, price = 23.0, vehicle = "V", reg = "R", odometer = mapOf(2027 to Odometer(1.0, null)), backupFolder = "f", lastBackup = 7)
        // A phone that had the voice on in version 1.0 keeps it, next to the sounds
        assertEquals(Prompt.BOTH, Json.settings(JSONObject("""{"voice":"ENGLISH","sound":true}""")).drivePrompt); assertEquals(Prompt.SILENT, Json.settings(JSONObject("""{"voice":"OFF","sound":false}""")).walkPrompt)
        assertEquals(x, Json.settings(JSONObject(Json.settings(x).toString())))
        assertEquals(Settings(), Json.settings(JSONObject()))
    }
}
