package za.co.houtenhuiz.routemeshort.data

import org.json.JSONArray
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*

/** Plain JSON so backups stay readable and older files keep loading when fields are added. */
object Json {
    private fun JSONObject.strOr(k: String, d: String = "") = if (isNull(k)) d else optString(k, d)
    private fun JSONObject.textOrNull(k: String) = if (isNull(k)) null else optString(k)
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
        put("email", s.email); put("ticks", s.ticks.arr { JSONObject().put("t", it.text).put("d", it.done) })
        put("parcels", s.parcels.arr { JSONObject().put("c", it.code).put("d", it.done) })
        put("proof", JSONArray(s.proof)); putOpt("sign", s.signature); put("signedBy", s.signedBy)
        s.plan?.let { put("plan", JSONArray().put(it.arrive).put(it.drive).put(it.meters)) }; s.run?.let { put("run", JSONArray().put(it.drive).put(it.moving).put(it.top).put(it.over)) }; if (s.load > 0) put("load", s.load); s.booked?.let { put("booked", it); put("early", s.early) }
        s.arrivedPos?.let { put("aLat", it.lat); put("aLng", it.lng) }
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
        email = o.strOr("email"), ticks = o.optJSONArray("ticks")?.map { Tick(it.strOr("t"), it.optBoolean("d")) } ?: emptyList(),
        parcels = o.optJSONArray("parcels")?.map { Parcel(it.strOr("c"), it.optBoolean("d")) } ?: emptyList(),
        proof = strings(o.optJSONArray("proof")), signature = if (o.isNull("sign")) null else o.optString("sign"), signedBy = o.strOr("signedBy"),
        plan = o.optJSONArray("plan")?.let { Planned(it.getLong(0), it.getDouble(1), it.getDouble(2)) }, run = o.optJSONArray("run")?.let { Run(it.getDouble(0), it.getDouble(1), it.getDouble(2), it.optDouble(3, 0.0)) }, load = o.optDouble("load", 0.0), booked = o.intOrNull("booked"), early = o.optInt("early", 10),
        arrivedPos = if (o.has("aLat")) LatLng(o.getDouble("aLat"), o.getDouble("aLng")) else null,
    )

    fun place(p: Place) = JSONObject().put("id", p.id).put("name", p.name).put("address", p.address)
        .put("lat", p.pos.lat).put("lng", p.pos.lng).put("contact", p.contact).put("phone", p.phone).put("note", p.note).put("uses", p.uses).put("email", p.email)

    fun place(o: JSONObject) = Place(
        o.getString("id"), o.strOr("name"), o.strOr("address"), LatLng(o.getDouble("lat"), o.getDouble("lng")),
        o.strOr("contact"), o.strOr("phone"), o.strOr("note"), o.optInt("uses", 1), o.strOr("email"),
    )

    fun trip(t: Trip) = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("date", t.date); put("depart", t.departMin); put("mode", t.mode.name)
        t.start?.let { put("start", place(it)) }; put("endMode", t.endMode.name); t.end?.let { put("end", place(it)) }
        putOpt("finishBy", t.finishBy); put("stops", t.stops.arr { stop(it) })
        put("legs", JSONObject().also { o ->
            t.legs.forEach { (k, v) -> o.put(k, JSONArray().put(v.seconds).put(v.meters).put(v.estimated)) }
        })
        put("optimised", JSONArray(t.optimised.toList()))
        t.repeat?.let { r -> put("repeat", JSONObject().put("e", r.every.name).put("d", JSONArray(r.days.toList())).put("n", r.nth)) }; putOpt("series", t.series)
        putOpt("vehicle", t.vehicle); putOpt("driver", t.driver); if (t.chain) put("chain", true); putOpt("scenic", t.scenic); if (t.paused.isNotEmpty()) put("paused", JSONArray(t.paused.toList())); if (t.ends.isNotEmpty()) put("ends", JSONObject().also { o -> t.ends.forEach { (k, v) -> o.put("$k", stop(v)) } })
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
        repeat = o.optJSONObject("repeat")?.let { r -> Repeat(r.enum("e", Every.WEEK), r.getJSONArray("d").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }, r.optInt("n", 1)) },
        series = o.textOrNull("series"), vehicle = o.textOrNull("vehicle"), driver = o.textOrNull("driver"), chain = o.optBoolean("chain"), scenic = o.textOrNull("scenic"), paused = o.optJSONArray("paused")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() } ?: emptySet(),
        ends = o.optJSONObject("ends")?.let { l -> l.keys().asSequence().associate { it.toLong() to stop(l.getJSONObject(it)) } } ?: emptyMap(),
    )

    fun log(e: LogEntry) = JSONObject().put("id", e.id).put("at", e.startedAt).put("to", e.endedAt).put("from", e.from)
        .put("dest", e.to).put("m", e.meters).put("trip", e.trip).put("walk", e.walking).put("biz", e.business).put("why", e.reason).putOpt("car", e.vehicle).putOpt("who", e.driver).put("auto", e.auto)

    fun log(o: JSONObject) = LogEntry(
        o.getString("id"), o.getLong("at"), o.getLong("to"), o.strOr("from"), o.strOr("dest"), o.getDouble("m"), o.strOr("trip"), o.optBoolean("walk"),
        o.optBoolean("biz", true), o.strOr("why"), o.textOrNull("car"), o.textOrNull("who"), o.optBoolean("auto"),
    )

    fun visit(v: Visit) = JSONObject().put("id", v.id).put("n", v.name).put("lat", v.pos.lat).put("lng", v.pos.lng).put("a", v.arrived).put("l", v.left).put("t", v.trip).put("note", v.note)
    fun visit(o: JSONObject) = Visit(o.getString("id"), o.strOr("n"), LatLng(o.getDouble("lat"), o.getDouble("lng")), o.getLong("a"), o.getLong("l"), o.strOr("t"), o.strOr("note"))

    fun settings(s: Settings) = JSONObject().apply {
        put("key", s.orsKey); put("base", s.basePercent); put("peak", s.peakPercent); put("visit", s.defaultVisit)
        put("voice", s.voice.name); put("vibrate", s.vibrate); put("theme", s.theme.name)
        put("saOnly", s.southAfricaOnly); put("phoneLookup", s.phoneLookup); put("streetNames", s.showStreet)
        put("drivePrompt", s.drivePrompt.name); put("walkPrompt", s.walkPrompt.name); put("lang", s.lang.name); put("weather", s.weather)
        put("vehicles", s.vehicles.arr { vehicle(it) }); put("drivers", s.drivers.arr { driver(it) }); putOpt("mainVehicle", s.mainVehicle); putOpt("mainDriver", s.mainDriver); put("business", business(s.business)); put("tell", s.tell.name); put("limits", s.limits); put("checkFirst", s.checkFirst); put("detect", s.detect); put("welcomed", s.welcomed); put("askedBattery", s.askedBattery); put("reminded", JSONArray(s.reminded.toList())); putOpt("folder", s.backupFolder); put("backedUp", s.lastBackup)
        put("fields", JSONArray(s.fields.map { it.name })); put("customNames", JSONArray(s.customNames))
        s.home?.let { put("home", place(it)) }
    }

    fun vehicle(v: Vehicle) = JSONObject().put("id", v.id).put("name", v.name).put("make", v.make).put("model", v.model).put("year", v.year).put("reg", v.reg).put("vin", v.vin)
        .put("fuel", v.fuel.name).put("litres", v.litres).put("price", v.price).put("owner", v.owner.name).put("value", v.value).putOpt("from", v.usedFrom).putOpt("until", v.usedUntil)
        .put("paysFuel", v.paysFuel).put("paysUpkeep", v.paysUpkeep)
        .put("maxKg", v.room.kg).put("maxParcels", v.room.parcels).putOpt("disc", v.discUntil).put("serviceKm", v.serviceKm).putOpt("serviceBy", v.serviceBy).put("tyresKm", v.tyresKm)
        .put("odo", JSONObject().also { o -> v.odometer.forEach { (y, x) -> o.put("$y", JSONObject().putOpt("o", x.open).putOpt("c", x.close)) } })

    fun vehicle(o: JSONObject) = Vehicle(
        o.getString("id"), o.strOr("name"), o.strOr("make"), o.strOr("model"), o.strOr("year"), o.strOr("reg"), o.strOr("vin"), o.enum("fuel", Fuel.PETROL),
        o.optDouble("litres", 0.0), o.optDouble("price", 0.0), o.enum("owner", Owner.OWNED), o.optDouble("value", 0.0), o.longOrNull("from"), o.longOrNull("until"),
        o.optBoolean("paysFuel", true), o.optBoolean("paysUpkeep", true), readings(o),
        Room(o.optDouble("maxKg", 0.0), o.optInt("maxParcels")), o.longOrNull("disc"), o.optDouble("serviceKm", 0.0), o.longOrNull("serviceBy"), o.optDouble("tyresKm", 0.0),
    )

    private fun readings(o: JSONObject) = o.optJSONObject("odo")?.let { x -> x.keys().asSequence().associate { y -> y.toInt() to x.getJSONObject(y).let { v -> Odometer(if (v.has("o")) v.getDouble("o") else null, if (v.has("c")) v.getDouble("c") else null) } } } ?: emptyMap()

    /** Up to version 1.1 there was one vehicle, kept between the settings. */
    private fun oldVehicle(o: JSONObject): List<Vehicle> {
        val v = Vehicle("v1", make = o.strOr("vehicle"), reg = o.strOr("reg"), litres = o.optDouble("litres", 0.0), price = o.optDouble("price", 0.0), odometer = readings(o))
        return if (v == Vehicle("v1")) emptyList() else listOf(v)
    }

    fun driver(d: Driver) = JSONObject().put("id", d.id).put("name", d.name).put("staff", d.staff).put("phone", d.phone).put("licence", d.licence).putOpt("until", d.licenceUntil).put("tax", d.taxRef)
    fun driver(o: JSONObject) = Driver(o.getString("id"), o.strOr("name"), o.strOr("staff"), o.strOr("phone"), o.strOr("licence"), o.longOrNull("until"), o.strOr("tax"))

    fun expense(e: Expense) = JSONObject().put("id", e.id).putOpt("car", e.vehicle).put("date", e.date).put("kind", e.kind.name).put("amount", e.amount).put("litres", e.litres).put("odo", e.odometer).put("full", e.full).put("supplier", e.supplier).put("note", e.note).putOpt("photo", e.photo).put("cur", e.currency)
    fun expense(o: JSONObject) = Expense(o.getString("id"), o.textOrNull("car"), o.getLong("date"), o.enum("kind", Spend.OTHER), o.optDouble("amount", 0.0), o.optDouble("litres", 0.0), o.optDouble("odo", 0.0), o.optBoolean("full", true), o.strOr("supplier"), o.strOr("note"), o.textOrNull("photo"), o.strOr("cur"))

    fun check(c: Check) = JSONObject().put("id", c.id).put("car", c.vehicle).putOpt("who", c.driver).put("at", c.at).put("odo", c.odometer).put("fuel", c.fuel).putOpt("sign", c.signature).put("done", c.done)
        .put("items", c.items.arr { JSONObject().put("n", it.name).putOpt("ok", it.ok).put("note", it.note).put("photos", JSONArray(it.photos)).put("fixed", it.fixed) })
    fun check(o: JSONObject) = Check(o.getString("id"), o.strOr("car"), o.textOrNull("who"), o.getLong("at"), o.optDouble("odo", 0.0), o.optInt("fuel", -1),
        o.getJSONArray("items").map { CheckItem(it.strOr("n"), if (it.has("ok")) it.getBoolean("ok") else null, it.strOr("note"), strings(it.optJSONArray("photos")), it.optBoolean("fixed")) }, o.textOrNull("sign"), o.optBoolean("done"))

    fun invoice(i: Invoice) = JSONObject().put("id", i.id).put("no", i.number).put("date", i.date).put("due", i.due).put("client", i.client).put("address", i.address).put("vatNo", i.vatNo).put("email", i.email).put("vat", i.vat).put("note", i.note).put("paid", i.paid)
        .put("lines", i.lines.arr { JSONObject().put("t", it.text).put("q", it.qty).put("u", it.unit).put("p", it.price) })
    fun invoice(o: JSONObject) = Invoice(o.getString("id"), o.getInt("no"), o.getLong("date"), o.getLong("due"), o.strOr("client"), o.strOr("address"), o.strOr("vatNo"), o.strOr("email"), o.getJSONArray("lines").map { InvoiceLine(it.strOr("t"), it.optDouble("q", 0.0), it.strOr("u"), it.optDouble("p", 0.0)) }, o.optBoolean("vat"), o.strOr("note"), o.optBoolean("paid"))

    fun business(b: Business) = JSONObject().put("name", b.name).put("address", b.address).put("vatNo", b.vatNo).put("phone", b.phone).put("email", b.email).put("bank", b.bank).put("km", b.perKm).put("hour", b.perHour).put("call", b.callOut).put("days", b.termDays).put("next", b.next)
    fun business(o: JSONObject) = Business(o.strOr("name"), o.strOr("address"), o.strOr("vatNo"), o.strOr("phone"), o.strOr("email"), o.strOr("bank"), o.optDouble("km", 0.0), o.optDouble("hour", 0.0), o.optDouble("call", 0.0), o.optInt("days", 30), o.optInt("next", 1))

    private fun strings(a: JSONArray?) = a?.let { x -> (0 until x.length()).map { x.getString(it) } } ?: emptyList()

    private fun old(o: JSONObject): Prompt {
        val v = o.optString("voice").let { it == "ENGLISH" || it == "AFRIKAANS" } && !o.has("drivePrompt")
        return if (!o.optBoolean("sound", true)) Prompt.SILENT else if (v) Prompt.BOTH else Prompt.SOUND
    }

    fun settings(o: JSONObject): Settings {
        val d = Settings()
        return Settings(
            orsKey = o.strOr("key"), basePercent = o.optInt("base", d.basePercent), peakPercent = o.optInt("peak", d.peakPercent),
            defaultVisit = o.optInt("visit", d.defaultVisit), voice = o.enum("voice", d.voice),
            vibrate = o.optBoolean("vibrate", true), theme = o.enum("theme", d.theme), southAfricaOnly = o.optBoolean("saOnly", true),
            phoneLookup = o.optBoolean("phoneLookup", true), showStreet = o.optBoolean("streetNames", true),
            // Version 1.0 had one sound switch and a voice that could be off
            drivePrompt = o.enum("drivePrompt", old(o)), walkPrompt = o.enum("walkPrompt", old(o)), lang = o.enum("lang", d.lang), weather = o.optBoolean("weather", true),
            vehicles = o.optJSONArray("vehicles")?.map { vehicle(it) } ?: oldVehicle(o), drivers = o.optJSONArray("drivers")?.map { driver(it) } ?: emptyList(),
            mainVehicle = o.textOrNull("mainVehicle"), mainDriver = o.textOrNull("mainDriver"),
            business = o.optJSONObject("business")?.let { business(it) } ?: Business(), tell = o.enum("tell", d.tell), limits = o.optBoolean("limits", true), checkFirst = o.optBoolean("checkFirst"), detect = o.optBoolean("detect"), welcomed = o.optBoolean("welcomed", true), askedBattery = o.optBoolean("askedBattery"), reminded = strings(o.optJSONArray("reminded")).toSet(),
            backupFolder = if (o.isNull("folder")) null else o.optString("folder"), lastBackup = o.optLong("backedUp"),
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
