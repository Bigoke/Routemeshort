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
            custom = listOf(CustomField("Order", "77")), photo = "a.jpg", arrivedAt = 5, departedAt = 9, skipped = true, drivenMeters = 12.5)
        val t = Trip(name = "T", date = 20438, mode = TravelMode.WALK, start = Place(name = "S", pos = p), endMode = EndMode.PLACE, end = Place(name = "E", pos = p), finishBy = 1000,
            stops = listOf(s, Stop(name = "B", pos = p)), legs = mapOf("a>b" to LegCost(1.5, 2.5, true)), optimised = setOf(20438), startedAt = mapOf(20438L to 99L))
        assertEquals(t, Json.trip(JSONObject(Json.trip(t).toString())))
        val x = Settings(orsKey = "k", voice = Voice.AFRIKAANS, fields = setOf(Field.NOTE, Field.TIME), customNames = listOf("Order"), home = t.start, theme = ThemeMode.DARK, showStreet = true)
        assertEquals(x, Json.settings(JSONObject(Json.settings(x).toString())))
        assertEquals(Settings(), Json.settings(JSONObject()))
    }
}
