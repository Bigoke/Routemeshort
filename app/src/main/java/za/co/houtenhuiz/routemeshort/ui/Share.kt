package za.co.houtenhuiz.routemeshort.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Share {
    private fun open(c: Context, i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun call(c: Context, phone: String) = open(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))

    private fun message(s: Stop, arrive: String?, day: Long): String {
        val hi = tr("Hi") + if (s.contact.isBlank()) "" else " " + s.contact.trim().substringBefore(' ')
        val on = if (day == LocalDate.now().toEpochDay()) tr("today") else tr("on {0}", date(day))
        return if (arrive == null) tr("{0}, I have arrived.", hi) else tr("{0}, I expect to be with you at about {1} {2}.", hi, arrive, on)
    }

    fun email(c: Context, s: Stop, arrive: String, day: Long) =
        open(c, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(s.email) + "?subject=" + Uri.encode(tr("My visit on {0}", date(day))) + "&body=" + Uri.encode(message(s, arrive, day)))))

    /** Opens WhatsApp with the message typed in. The user still presses send. */
    fun whatsapp(c: Context, s: Stop, arrive: String?, day: Long): Boolean {
        val n = PlaceParser.whatsappNumber(s.phone) ?: return false
        val text = message(s, arrive, day)
        return open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n?text=" + Uri.encode(text))))
    }

    fun googleMaps(c: Context, p: LatLng, walking: Boolean) {
        val at = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lng)
        if (!open(c, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$at&mode=${if (walking) "w" else "d"}"))))
            open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$at&travelmode=${if (walking) "walking" else "driving"}")))
    }

    private fun send(c: Context, f: File, type: String, to: String = "") {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (to.isNotBlank()) i.putExtra(Intent.EXTRA_EMAIL, arrayOf(to)).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
        i.clipData = ClipData.newRawUri(f.name, uri)
        open(c, Intent.createChooser(i, null))
    }

    private fun out(c: Context, name: String) = File(File(c.cacheDir, "share").apply { mkdirs() }, name)

    private fun clean(s: String) = s.map { if (it.isLetterOrDigit() || it in " ._-") it else ' ' }.joinToString("").replace(Regex(" +"), " ").trim().take(60)

    private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun logbook(c: Context, year: Int, drives: List<Drive>, v: Vehicle, payer: Driver?, claim: CostScale.Claim?) {
        val f = out(c, "Logbook $year ${clean(v.title)}.xlsx"); f.writeBytes(Logbook.workbook(year, drives, v, payer, claim)); send(c, f, XLSX)
    }

    fun logbookPdf(c: Context, year: Int, drives: List<Drive>, v: Vehicle, payer: Driver?, claim: CostScale.Claim?) = send(c, buildLogbook(c, year, drives, v, payer, claim), "application/pdf")

    private fun reportName(t: Trip, day: Long) = "Travel report ${clean(t.name)} ${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))}"
    fun reportSheet(c: Context, t: Trip, day: Long, r: TravelReport, v: Vehicle?, d: Driver?) { val f = out(c, reportName(t, day) + ".xlsx"); f.writeBytes(Reports.workbook(t, day, r, v, d, ::clockAt)); send(c, f, XLSX) }
    fun report(c: Context, t: Trip, day: Long, r: TravelReport, v: Vehicle?, d: Driver?) = send(c, buildReport(c, t, day, r, v, d), "application/pdf")

    private class Sheet(val c: Context) {
        val doc = PdfDocument(); val w = 595; val h = 842; val m = 40f; var n = 0; var y = 0f; private var page: PdfDocument.Page? = null
        fun paint(size: Float, bold: Boolean = false, color: Int = Color.rgb(17, 22, 20)) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = runCatching { androidx.core.content.res.ResourcesCompat.getFont(c, if (bold) R.font.overpass_bold else R.font.overpass_regular) }.getOrNull() ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        val body = paint(10.5f); val soft = paint(9f, color = Color.rgb(90, 100, 95)); val bold = paint(11.5f, true); val head = paint(20f, true)
        val rule = Paint().apply { color = Color.rgb(210, 218, 214); strokeWidth = 0.7f }
        val k get() = page!!.canvas
        fun foot() {
            ContextCompat.getDrawable(c, R.drawable.studio_logo)?.apply { setBounds(m.toInt(), h - 46, m.toInt() + 20, h - 26); draw(k) }
            k.drawText("Route Me Short by Houtenhuiz Development Studio", m + 28, h - 32f, soft)
            val pn = tr("Page {0}", n); k.drawText(pn, w - m - soft.measureText(pn), h - 32f, soft); doc.finishPage(page); page = null
        }
        fun next() { if (page != null) foot(); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()); y = 56f }
        fun room(need: Float): Boolean = if (y + need > h - 64) { next(); true } else false
        fun text(s: String, x: Float, p: TextPaint, width: Float) = k.drawText(TextUtils.ellipsize(s, p, width, TextUtils.TruncateAt.END).toString(), x, y, p)
        fun line() = k.drawLine(m, y, w - m, y, rule)
        fun save(name: String): File { foot(); val f = out(c, name); f.outputStream().use { doc.writeTo(it) }; doc.close(); return f }
    }

    fun buildLogbook(c: Context, year: Int, drives: List<Drive>, v: Vehicle, payer: Driver?, claim: CostScale.Claim?): File = Sheet(c).run {
        val o = v.odometer[year] ?: Odometer(); val s = Logbook.summary(drives, o); val cols = listOf(m to 58f, m + 62 to 132f, m + 198 to 132f, m + 334 to 130f)
        fun d(x: LocalDate) = date(x.toEpochDay())
        fun km(v: Double?) = v?.let { "%,.1f km".format(Locale.US, it) } ?: tr("not filled in")
        fun rand(x: Double) = "R " + "%,.2f".format(Locale.US, x)
        fun heads() { listOf("Date", "From", "To", "Reason").forEachIndexed { i, t -> text(tr(t), cols[i].first, bold, cols[i].second) }; val t = "km"; k.drawText(t, w - m - bold.measureText(t), y, bold); y += 8; line(); y += 15 }
        fun pairs(l: List<Pair<String, String?>>) = l.filter { !it.second.isNullOrBlank() }.chunked(2).forEach { two -> two.forEachIndexed { i, (a, b) -> val x = m + i * 262; text(tr(a), x, soft, 118f); text(b!!, x + 122, body, 134f) }; y += 16 }
        fun title(t: String) { y += 10; text(tr(t), m, bold, 400f); y += 17 }
        next(); text(tr("Travel logbook, tax year {0}", year), m, head, w - 2 * m); y += 20
        text("${d(Logbook.first(year))} - ${d(Logbook.last(year))}", m, body, w - 2 * m); y += 14
        if (payer != null && (payer.name + payer.taxRef).isNotBlank()) { title("Taxpayer"); pairs(listOf("Name" to payer.name, "Income tax reference" to payer.taxRef)) }
        title("Vehicle")
        pairs(listOf("Make and model" to listOf(v.make, v.model).filter { it.isNotBlank() }.joinToString(" "), "Registration" to v.reg, "Year" to v.year, "VIN" to v.vin, "Fuel" to tr(v.fuel.label), "Ownership" to tr(v.owner.label),
            "Value with VAT" to v.value.takeIf { it > 0 }?.let { rand(it) }, "Used from" to v.usedFrom?.let { date(it) }, "Used until" to v.usedUntil?.let { date(it) }, "Pays for all fuel" to tr(if (v.paysFuel) "Yes" else "No"), "Pays maintenance" to tr(if (v.paysUpkeep) "Yes" else "No")))
        title("Kilometres")
        (listOf("Opening odometer, 1 March" to km(o.open), "Closing odometer, end of February" to km(o.close), "Total kilometres for the year" to km(s.total), "Business kilometres" to km(s.business)) +
            (claim?.let { listOf(tr("Estimate from the SARS table, at R{0} per km", "%.2f".format(Locale.US, it.rate)) to rand(it.rand)) } ?: emptyList())).forEach { (a, b) -> text(tr(a), m, body, 260f); text(b, m + 270, bold, 200f); y += 16 }
        if (claim != null) { text(tr("An estimate only. SARS works out the final amount, limited to the travel allowance."), m, soft, w - 2 * m); y += 14 }
        y += 16; room(60f); heads()
        val many = drives.filter { it.business }.map { it.driver }.distinct().size > 1
        drives.filter { it.business }.sortedBy { it.date }.forEach { e ->
            if (room(18f)) heads()
            listOf(d(e.date), e.from, e.to, if (many && e.driver.isNotBlank()) "${e.reason} (${e.driver})" else e.reason).forEachIndexed { i, t -> text(t, cols[i].first, soft, cols[i].second) }
            val t = "%.1f".format(Locale.US, e.km); k.drawText(t, w - m - body.measureText(t), y, body); y += 15
        }
        save("Logbook $year ${clean(v.title)}.pdf")
    }

    /** A4 report of one day on the road. */
    fun buildReport(c: Context, t: Trip, day: Long, r: TravelReport, v: Vehicle?, d: Driver?): File = Sheet(c).run {
        val big = paint(17f, true); val wide = w - 2 * m; val late = paint(9f, true, Color.rgb(176, 42, 30)); val green = Paint().apply { color = Color.rgb(0, 105, 75) }; val grey = Paint().apply { color = Color.rgb(170, 180, 175) }
        fun title(s: String) { room(60f); y += 14; text(tr(s), m, bold, wide); y += 16 }
        fun pairs(l: List<Pair<String, String?>>) = l.filter { !it.second.isNullOrBlank() }.chunked(2).forEach { two -> room(18f); two.forEachIndexed { i, (a, b) -> val x = m + i * 262; text(tr(a), x, soft, 118f); text(b!!, x + 122, body, 134f) }; y += 16 }
        next(); text(tr("Travel report"), m, head, wide); y += 20
        text(listOf(t.name, date(day)).joinToString("   "), m, body, wide); y += 30
        val gap = wide / 4
        listOf(Fmt.km(r.meters) to "distance", (r.out?.let { Fmt.duration(it) } ?: "-") to "time out", kmh(r.average) to "average speed", kmh(r.top) to "top speed").forEachIndexed { i, (a, b) -> text(a, m + i * gap, big, gap - 6); y += 13; text(tr(b), m + i * gap, soft, gap - 6); y -= 13 }
        y += 22; line(); y += 4
        title("Driver and vehicle")
        pairs(listOf("Driver" to d?.name, "Vehicle" to v?.full?.ifBlank { v.title }, "Employee number" to d?.staff, "Registration" to v?.reg, "Phone" to d?.phone))
        if (d == null && v == null) { text(tr("not filled in"), m, soft, wide); y += 14 }
        title("Planned and actual")
        for ((name, plan, real, f) in listOf(Four("Driving time", r.planDrive, r.drive, Fmt::duration), Four("Time at stops", r.planVisit, r.visit, Fmt::duration), Four("Distance", r.planMeters, r.meters, Fmt::km))) {
            room(34f); val most = maxOf(plan, real, 1.0); text(tr(name), m, body, 110f)
            for ((x, p, l) in listOf(Triple(plan, grey, "planned"), Triple(real, green, "actual"))) { k.drawRoundRect(m + 120, y - 7, m + 120 + (250 * x / most).toFloat().coerceAtLeast(2f), y, 2f, 2f, p); text(f(x) + " " + tr(l), m + 380, soft, 130f); y += 12 }
            y += 8
        }
        title("The day")
        pairs(listOf("Started" to r.started?.let { clockAt(it) + " (" + tr("plan {0}", Fmt.clockMin(t.departMin)) + ")" }, "Finished" to r.finished?.let { clockAt(it) }, "Stops visited" to tr("{0} of {1}", r.visited, r.planStops), "On time" to if (r.judged > 0) tr("{0} of {1}", r.onTime, r.judged) else null,
            "Average while moving" to r.movingAverage?.let { kmh(it) }, "Standing in traffic" to if (r.moving > 0) Fmt.duration(r.standing) else null, "Fuel, estimated" to v?.used(r.meters)?.let { "%.1f %s".format(Locale.US, it, if (v.fuel == Fuel.ELECTRIC) "kWh" else "l") }, "Fuel cost, estimated" to v?.cost(r.meters)?.let { "R %.2f".format(Locale.US, it) },
            "Skipped" to r.skipped.joinToString { it.name }, "Not visited" to r.open.joinToString { it.name }))
        val col = listOf(m, m + 178, m + 222, m + 266, m + 326, m + 366, m + 410, m + 458)
        fun heads() { listOf("Stop", "Planned", "Arrived", "Difference", "km", "Driving", "Average", "At stop").forEachIndexed { i, x -> text(tr(x), col[i], paint(8.5f, true), (col.getOrNull(i + 1) ?: (w - m)) - col[i] - 3) }; y += 7; line(); y += 14 }
        title("Stop by stop"); heads(); val zero = Instant.from(LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault())).toEpochMilli()
        r.legs.forEach { l ->
            if (room(30f)) heads()
            fun cell(i: Int, s: String, p: TextPaint = soft) = text(s, col[i], p, (col.getOrNull(i + 1) ?: (w - m + 4)) - col[i] - 3)
            cell(0, if (l.end) tr("Back at {0}", l.stop.name) else "${l.number}. ${l.stop.name}", body); cell(1, l.planArrive?.let { clockAt(it) } ?: "-"); cell(2, l.arrived?.let { clockAt(it) } ?: "-")
            cell(3, l.diff?.let { x -> if (Math.abs(x) < 60) "0 min" else (if (x > 0) "+" else "-") + Fmt.duration(Math.abs(x)) } ?: "-", if (l.onTime(zero) == false) late else soft)
            cell(4, l.meters?.let { "%.1f".format(Locale.US, it / 1000) } ?: "-"); cell(5, l.drive?.let { Fmt.duration(it) } ?: "-"); cell(6, kmh(l.average)); cell(7, l.visit?.let { Fmt.duration(it) } ?: "-"); y += 11
            text(listOfNotNull(l.planDrive?.let { tr("plan {0}", Fmt.km(l.planMeters ?: 0.0) + ", " + Fmt.duration(it)) }, l.run?.top?.takeIf { it > 0 }?.let { tr("top {0}", kmh(it)) }, if (l.end) null else tr("planned stop {0}", Fmt.duration(l.planVisit))).joinToString("   "), m + 12, paint(8f, color = Color.rgb(110, 120, 115)), wide - 12); y += 15
        }
        y += 4; room(20f); text(tr("Speeds and distances come from the phone's GPS. On time: within the arrival window, or at most 10 minutes after the plan."), m, paint(8f, color = Color.rgb(110, 120, 115)), wide)
        save(reportName(t, day) + ".pdf")
    }

    private data class Four(val a: String, val b: Double, val c: Double, val d: (Double) -> String)

    fun proof(c: Context, store: za.co.houtenhuiz.routemeshort.data.Store, t: Trip, s: Stop) = send(c, buildProof(c, store, t, s), "application/pdf", s.email)

    /** Proof of visit: who, where, when, what was delivered, photos and the signature. */
    fun buildProof(c: Context, store: za.co.houtenhuiz.routemeshort.data.Store, t: Trip, s: Stop): File = Sheet(c).run {
        fun at(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) }
        fun row(a: String, b: String?) { if (!b.isNullOrBlank()) { room(20f); text(tr(a), m, soft, 130f); text(b, m + 140, body, w - 2 * m - 140); y += 17 } }
        fun picture(name: String, maxH: Float, maxW: Float = w - 2 * m) {
            val f = File(store.photos, name); val q = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, q)
            var z = 1; while (q.outWidth / z > 1600 || q.outHeight / z > 1600) z *= 2
            val b = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = z }) ?: return
            val g = minOf(maxW / b.width, maxH / b.height); val hh = b.height * g; room(hh + 14)
            k.drawBitmap(b, null, android.graphics.RectF(m, y, m + b.width * g, y + hh), Paint(Paint.FILTER_BITMAP_FLAG)); y += hh + 18
        }
        next(); text(tr("Proof of visit"), m, head, w - 2 * m); y += 28
        text(s.name, m, paint(15f, true), w - 2 * m); y += 22
        row("Address", s.address); row("Route", t.name); row("Arrived", at(s.arrivedAt)); row("Left", at(s.departedAt)); row("Contact person", s.contact); row("Phone", s.phone)
        s.arrivedPos?.let { p -> row("Position of the phone", String.format(Locale.US, "%.5f, %.5f", p.lat, p.lng) + "  (" + tr("{0} from the pin", Fmt.km(Geo.distance(p, s.pos))) + ")") }
        s.custom.forEach { row(it.name, it.value) }; row("Note", s.note.replace('\n', ' '))
        fun marks(title: String, l: List<Pair<String, Boolean>>) { if (l.isEmpty()) return; room(40f); y += 10; text(tr(title), m, bold, 300f); y += 16; l.forEach { (a, b) -> room(16f); k.drawRect(m + 1, y - 8, m + 9, y, Paint(rule).apply { style = Paint.Style.STROKE; color = Color.DKGRAY }); if (b) { val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0, 105, 75); strokeWidth = 1.8f }; k.drawLine(m + 2.5f, y - 4, m + 4.5f, y - 2, p); k.drawLine(m + 4.5f, y - 2, m + 8.5f, y - 7.5f, p) }; text(a, m + 18, body, w - 2 * m - 18); y += 15 } }
        marks("Parcels delivered", s.parcels.map { it.code to it.done }); marks("Tick list", s.ticks.map { it.text to it.done })
        s.signature?.let { room(170f); y += 12; text(tr("Signature"), m, bold, 300f); y += 8; picture(it, 130f, 240f); line(); y += 14; text(s.signedBy.ifBlank { tr("Name not given") }, m, body, 300f); y += 18 }
        if (s.proof.isNotEmpty()) { room(250f); y += 10; text(tr("Photos"), m, bold, 300f); y += 10; s.proof.forEach { picture(it, 300f) } }
        save("Proof of visit ${clean(s.name)} ${LocalDate.ofEpochDay(t.dayOf(s)).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))}.pdf")
    }

    fun pdf(c: Context, t: Trip, day: Long, plan: DayTimeline) = send(c, buildPdf(c, t, day, plan), "application/pdf")

    /** A4 trip sheet, one entry per stop. */
    fun buildPdf(c: Context, t: Trip, day: Long, plan: DayTimeline): File {
        val doc = PdfDocument(); val w = 595; val h = 842; val m = 40f
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = Color.rgb(20, 24, 22) }
        val soft = TextPaint(body).apply { textSize = 9f; color = Color.rgb(90, 100, 95) }
        val bold = TextPaint(body).apply { textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD }
        val time = TextPaint(bold).apply { textSize = 13f }
        val head = TextPaint(bold).apply { textSize = 20f }
        val rule = Paint().apply { color = Color.rgb(210, 218, 214); strokeWidth = 0.7f }
        var n = 0; var page: PdfDocument.Page? = null; var y = 0f
        fun foot() {
            val k = page!!.canvas
            ContextCompat.getDrawable(c, R.drawable.studio_logo)?.apply { setBounds(m.toInt(), h - 46, m.toInt() + 20, h - 26); draw(k) }
            k.drawText("Route Me Short by Houtenhuiz Development Studio", m + 28, h - 32f, soft)
            val pn = tr("Page {0}", n); k.drawText(pn, w - m - soft.measureText(pn), h - 32f, soft)
            doc.finishPage(page)
        }
        fun next() { if (page != null) foot(); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()); y = 56f }
        fun cut(s: String, p: TextPaint, width: Float) = TextUtils.ellipsize(s, p, width, TextUtils.TruncateAt.END).toString()
        val wide = w - 2 * m - 60
        next()
        page!!.canvas.drawText(cut(t.name, head, w - 2 * m), m, y, head); y += 18
        page!!.canvas.drawText("${date(day)}   ${stops(plan.rows.size)}   ${Fmt.km(plan.totalMeters)}   ${Fmt.duration(plan.totalDrive)} ${tr(if (t.mode == TravelMode.WALK) "walking" else "driving")}   ${tr("finish")} ${Fmt.clock(plan.finish)}", m, y, body); y += 26
        page!!.canvas.drawText(Fmt.clock(plan.start), m, y, time); page!!.canvas.drawText(cut(tr("Start") + ": " + (t.start?.name ?: tr("My location")), body, wide), m + 60, y, body); y += 14
        plan.rows.forEachIndexed { i, r ->
            val s = r.stop
            val extra = listOfNotNull(
                s.address.ifBlank { null }, listOf(s.contact, s.phone).filter { it.isNotBlank() }.joinToString("  ").ifBlank { null },
                s.note.replace('\n', ' ').ifBlank { null }, s.custom.filter { it.value.isNotBlank() }.joinToString("   ") { "${it.name}: ${it.value}" }.ifBlank { null },
            )
            if (y + 34f + extra.size * 12 > h - 64) next()
            val k = page!!.canvas
            k.drawLine(m, y, w - m, y, rule); y += 17
            k.drawText(Fmt.clock(r.arrive), m, y, time)
            k.drawText(cut("${i + 1}. ${s.name}", bold, 290f), m + 60, y, bold)
            val right = "${Fmt.km(r.meters)}, ${Fmt.duration(r.driveSec)}   ${tr("leave")} ${Fmt.clock(r.depart)}"
            k.drawText(right, w - m - soft.measureText(right), y, soft)
            for (e in extra) { y += 12; k.drawText(cut(e, soft, wide), m + 60, y, soft) }
            y += 9
        }
        plan.endArrive?.let { e ->
            if (y + 30 > h - 64) next()
            page!!.canvas.drawLine(m, y, w - m, y, rule); y += 17
            page!!.canvas.drawText(Fmt.clock(e), m, y, time)
            page!!.canvas.drawText(cut(tr("End point") + ": " + (if (t.endMode == EndMode.RETURN) t.start?.name else t.end?.name).orEmpty(), body, wide), m + 60, y, body)
        }
        foot()
        val f = out(c, "Trip sheet ${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))}.pdf")
        f.outputStream().use { doc.writeTo(it) }; doc.close()
        return f
    }
}
