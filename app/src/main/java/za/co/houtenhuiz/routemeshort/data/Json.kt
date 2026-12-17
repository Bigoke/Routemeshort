package za.co.houtenhuiz.routemeshort.data

import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*

/** Plain JSON so backups stay readable and older files keep loading when fields are added. */
object Json {
    private fun JSONObject.strOr(k: String, d: String = "") = if (isNull(k)) d else optString(k, d)
    private fun JSONObject.intOrNull(k: String) = if (isNull(k)) null else optInt(k)
    private fun JSONObject.longOrNull(k: String) = if (isNull(k)) null else optLong(k)
    private fun <T> JSONArray.map(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }
    private fun <T> List<T>.arr(f: (T) -> JSONObject) = JSONArray().also { a -> forEach { a.put(f(it)) } }
    private inline fun <reified E : Enum<E>> JSONObject.enum(k: String, d: E): E =
        enumValues<E>().firstOrNull { it.name == optString(k) } ?: d

    fun stop(s: Stop) = JSONObject().apply {
        put("id", s.id); put("name", s.name); put("address", s.address)
        put("lat", s.pos.lat); put("lng", s.pos.lng); put("approx", s.approx); put("visit", s.visitMin)
        putOpt("from", s.from); putOpt("to", s.to); putOpt("date", s.date)
        put("optional", s.optional); put("lock", s.lock.name); put("lockPos", s.lockPos)
        put("contact", s.contact); put("phone", s.phone); put("note", s.note); put("remind", s.remind)
        put("custom", s.custom.arr { JSONObject().put("n", it.name).put("v", it.value) })
        putOpt("photo", s.photo); put("leftOut", s.leftOut)
        putOpt("arrived", s.arrivedAt); putOpt("departed", s.departedAt); put("skipped", s.skipped); put("driven", s.drivenMeters)
    }

    fun stop(o: JSONObject) = Stop(
        id = o.getString("id"), name = o.strOr("name"), address = o.strOr("address"),
        pos = LatLng(o.getDouble("lat"), o.getDouble("lng")), approx = o.optBoolean("approx"), visitMin = o.optInt("visit", 15),
        from = o.intOrNull("from"), to = o.intOrNull("to"), date = o.longOrNull("date"),
        optional = o.optBoolean("optional"), lock = o.enum("lock", Lock.NONE), lockPos = o.optInt("lockPos", 1),
        contact = o.strOr("contact"), phone = o.strOr("phone"), note = o.strOr("note"), remind = o.optBoolean("remind"),
        custom = o.optJSONArray("custom")?.map { CustomField(it.strOr("n"), it.strOr("v")) } ?: emptyList(),
        photo = if (o.isNull("photo")) null else o.optString("photo"), leftOut = o.optBoolean("leftOut"),
        arrivedAt = o.longOrNull("arrived"), departedAt = o.longOrNull("departed"),
        skipped = o.optBoolean("skipped"), drivenMeters = o.optDouble("driven", 0.0),
    )

    fun place(p: Place) = JSONObject().put("id", p.id).put("name", p.name).put("address", p.address)
        .put("lat", p.pos.lat).put("lng", p.pos.lng).put("contact", p.contact).put("phone", p.phone).put("note", p.note).put("uses", p.uses)

    fun place(o: JSONObject) = Place(
        o.getString("id"), o.strOr("name"), o.strOr("address"), LatLng(o.getDouble("lat"), o.getDouble("lng")),
        o.strOr("contact"), o.strOr("phone"), o.strOr("note"), o.optInt("uses", 1),
    )

    fun trip(t: Trip) = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("date", t.date); put("depart", t.departMin); put("mode", t.mode.name)
        t.start?.let { put("start", place(it)) }; put("endMode", t.endMode.name); t.end?.let { put("end", place(it)) }
        putOpt("finishBy", t.finishBy); put("stops", t.stops.arr { stop(it) })
        put("legs", JSONObject().also { o ->
            t.legs.forEach { (k, v) -> o.put(k, JSONArray().put(v.seconds).put(v.meters).put(v.estimated)) }
        })
        put("optimised", JSONArray(t.optimised.toList()))
        put("started", JSONObject().also { o -> t.startedAt.forEach { (k, v) -> o.put(k.toString(), v) } })
    }

    fun trip(o: JSONObject) = Trip(
        id = o.getString("id"), name = o.strOr("name"), date = o.getLong("date"), departMin = o.optInt("depart", 480),
        mode = o.enum("mode", TravelMode.DRIVE), start = o.optJSONObject("start")?.let { place(it) },
        endMode = o.enum("endMode", EndMode.LAST_STOP), end = o.optJSONObject("end")?.let { place(it) },
        finishBy = o.intOrNull("finishBy"), stops = o.optJSONArray("stops")?.map { stop(it) } ?: emptyList(),
        legs = o.optJSONObject("legs")?.let { l ->
            l.keys().asSequence().associateWith { k -> l.getJSONArray(k).let { LegCost(it.getDouble(0), it.getDouble(1), it.optBoolean(2)) } }
        } ?: emptyMap(),
        optimised = o.optJSONArray("optimised")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() } ?: emptySet(),
        startedAt = o.optJSONObject("started")?.let { l -> l.keys().asSequence().associate { it.toLong() to l.getLong(it) } } ?: emptyMap(),
    )

    fun log(e: LogEntry) = JSONObject().put("id", e.id).put("at", e.startedAt).put("to", e.endedAt).put("from", e.from)
        .put("dest", e.to).put("m", e.meters).put("trip", e.trip).put("walk", e.walking)

    fun log(o: JSONObject) = LogEntry(
        o.getString("id"), o.getLong("at"), o.getLong("to"), o.strOr("from"), o.strOr("dest"), o.getDouble("m"), o.strOr("trip"), o.optBoolean("walk"),
    )

    fun settings(s: Settings) = JSONObject().apply {
        put("key", s.orsKey); put("base", s.basePercent); put("peak", s.peakPercent); put("visit", s.defaultVisit)
        put("voice", s.voice.name); put("sound", s.sound); put("vibrate", s.vibrate); put("theme", s.theme.name)
        put("saOnly", s.southAfricaOnly); put("phoneLookup", s.phoneLookup); put("street", s.showStreet)
        put("fields", JSONArray(s.fields.map { it.name })); put("customNames", JSONArray(s.customNames))
        s.home?.let { put("home", place(it)) }
    }

    private fun strings(a: JSONArray?) = a?.let { x -> (0 until x.length()).map { x.getString(it) } } ?: emptyList()

    fun settings(o: JSONObject): Settings {
        val d = Settings()
        return Settings(
            orsKey = o.strOr("key"), basePercent = o.optInt("base", d.basePercent), peakPercent = o.optInt("peak", d.peakPercent),
            defaultVisit = o.optInt("visit", d.defaultVisit), voice = o.enum("voice", d.voice), sound = o.optBoolean("sound", true),
            vibrate = o.optBoolean("vibrate", true), theme = o.enum("theme", d.theme), southAfricaOnly = o.optBoolean("saOnly", true),
            phoneLookup = o.optBoolean("phoneLookup", true), showStreet = o.optBoolean("street", false),
            fields = strings(o.optJSONArray("fields")).mapNotNull { n -> Field.entries.firstOrNull { it.name == n } }.toSet(),
            customNames = strings(o.optJSONArray("customNames")), home = o.optJSONObject("home")?.let { place(it) },
        )
    }

    fun route(ids: List<String>, legs: List<RouteLeg>) = JSONObject().put("ids", JSONArray(ids)).put("legs", legs.arr { l ->
        JSONObject().put("p", Geo.encode(l.points)).put("m", l.meters).put("s", l.seconds).put("steps", l.steps.arr { s ->
            JSONObject().put("t", s.turn.name).put("n", s.street).put("x", s.exit).put("i", s.startIndex).put("m", s.meters).put("s", s.seconds)
        })
    })

    fun route(o: JSONObject): SavedRoute = SavedRoute(strings(o.getJSONArray("ids")), o.getJSONArray("legs").map { l ->
        RouteLeg(Geo.decode(l.getString("p")), l.getJSONArray("steps").map { s ->
            Step(s.enum("t", Turn.STRAIGHT), s.strOr("n"), s.optInt("x"), s.getInt("i"), s.getDouble("m"), s.getDouble("s"))
        }, l.getDouble("m"), l.getDouble("s"))
    })

    fun <T> list(a: JSONArray, f: (JSONObject) -> T): List<T> = a.map(f)
    fun <T> array(l: List<T>, f: (T) -> JSONObject): JSONArray = l.arr(f)
}
