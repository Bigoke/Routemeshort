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

    fun logbook(c: Context, year: Int, drives: List<Drive>, o: Odometer, vehicle: String, reg: String) {
        val f = out(c, "Logbook $year.xlsx"); f.writeBytes(Logbook.workbook(year, drives, o, vehicle, reg))
        send(c, f, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    }

    fun logbookPdf(c: Context, year: Int, drives: List<Drive>, o: Odometer, vehicle: String, reg: String) = send(c, buildLogbook(c, year, drives, o, vehicle, reg), "application/pdf")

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

    fun buildLogbook(c: Context, year: Int, drives: List<Drive>, o: Odometer, vehicle: String, reg: String): File = Sheet(c).run {
        val s = Logbook.summary(drives, o); val cols = listOf(m to 58f, m + 62 to 132f, m + 198 to 132f, m + 334 to 130f)
        fun d(x: LocalDate) = date(x.toEpochDay())
        fun km(v: Double?) = v?.let { "%,.1f km".format(Locale.US, it) } ?: tr("not filled in")
        fun heads() { listOf("Date", "From", "To", "Reason").forEachIndexed { i, t -> text(tr(t), cols[i].first, bold, cols[i].second) }; val t = "km"; k.drawText(t, w - m - bold.measureText(t), y, bold); y += 8; line(); y += 15 }
        next(); text(tr("Travel logbook, tax year {0}", year), m, head, w - 2 * m); y += 20
        text("${d(Logbook.first(year))} - ${d(Logbook.last(year))}   ${listOf(vehicle, reg).filter { it.isNotBlank() }.joinToString(", ")}", m, body, w - 2 * m); y += 24
        listOf("Opening odometer, 1 March" to km(o.open), "Closing odometer, end of February" to km(o.close), "Total kilometres for the year" to km(s.total), "Business kilometres" to km(s.business)).forEach { (a, b) -> text(tr(a), m, body, 240f); text(b, m + 250, bold, 200f); y += 16 }
        y += 16; heads()
        drives.filter { it.business }.sortedBy { it.date }.forEach { e ->
            if (room(18f)) heads()
            listOf(d(e.date), e.from, e.to, e.reason).forEachIndexed { i, t -> text(t, cols[i].first, soft, cols[i].second) }
            val t = "%.1f".format(Locale.US, e.km); k.drawText(t, w - m - body.measureText(t), y, body); y += 15
        }
        save("Logbook $year.pdf")
    }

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
