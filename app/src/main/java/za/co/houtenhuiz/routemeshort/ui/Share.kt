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
import za.co.houtenhuiz.routemeshort.data.LogEntry
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Share {
    private fun open(c: Context, i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun call(c: Context, phone: String) = open(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })))

    /** Opens WhatsApp with the message typed in. The user still presses send. */
    fun whatsapp(c: Context, s: Stop, arrive: String?, day: Long): Boolean {
        val n = PlaceParser.whatsappNumber(s.phone) ?: return false
        val hi = if (s.contact.isBlank()) "Hi" else "Hi ${s.contact.trim().substringBefore(' ')}"
        val on = if (day == LocalDate.now().toEpochDay()) "today" else "on ${date(day)}"
        val text = if (arrive == null) "$hi, I have arrived." else "$hi, I expect to be with you at about $arrive $on."
        return open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n?text=" + Uri.encode(text))))
    }

    fun googleMaps(c: Context, p: LatLng, walking: Boolean) {
        val at = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lng)
        if (!open(c, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$at&mode=${if (walking) "w" else "d"}"))))
            open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$at&travelmode=${if (walking) "walking" else "driving"}")))
    }

    private fun send(c: Context, f: File, type: String) {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri(f.name, uri)
        open(c, Intent.createChooser(i, null))
    }

    private fun out(c: Context, name: String) = File(File(c.cacheDir, "share").apply { mkdirs() }, name)

    fun csv(c: Context, log: List<LogEntry>) {
        fun q(s: String): String { val safe = if (s.firstOrNull() in listOf('=', '+', '-', '@')) "'$s" else s; return "\"" + safe.replace("\"", "\"\"") + "\"" }
        val z = ZoneId.systemDefault(); val d = DateTimeFormatter.ofPattern("dd/MM/yyyy"); val h = DateTimeFormatter.ofPattern("HH:mm")
        val f = out(c, "Km log.csv")
        f.writeText("\uFEFFDate,Left,Arrived,From,To,Km,Route,Mode\r\n" + log.sortedBy { it.startedAt }.joinToString("") { e ->
            val a = Instant.ofEpochMilli(e.startedAt).atZone(z); val b = Instant.ofEpochMilli(e.endedAt).atZone(z)
            listOf(a.format(d), a.format(h), b.format(h), q(e.from), q(e.to), "%.1f".format(Locale.US, e.meters / 1000), q(e.trip), if (e.walking) "Walking" else "Driving").joinToString(",") + "\r\n"
        })
        send(c, f, "text/csv")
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
            val pn = "Page $n"; k.drawText(pn, w - m - soft.measureText(pn), h - 32f, soft)
            doc.finishPage(page)
        }
        fun next() { if (page != null) foot(); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n).create()); y = 56f }
        fun cut(s: String, p: TextPaint, width: Float) = TextUtils.ellipsize(s, p, width, TextUtils.TruncateAt.END).toString()
        val wide = w - 2 * m - 60
        next()
        page!!.canvas.drawText(cut(t.name, head, w - 2 * m), m, y, head); y += 18
        page!!.canvas.drawText("${date(day)}   ${plural(plan.rows.size, "stop")}   ${Fmt.km(plan.totalMeters)}   ${Fmt.duration(plan.totalDrive)} ${if (t.mode == TravelMode.WALK) "walking" else "driving"}   finish ${Fmt.clock(plan.finish)}", m, y, body); y += 26
        page!!.canvas.drawText(Fmt.clock(plan.start), m, y, time); page!!.canvas.drawText(cut("Start: ${t.start?.name ?: "My location"}", body, wide), m + 60, y, body); y += 14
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
            val right = "${Fmt.km(r.meters)}, ${Fmt.duration(r.driveSec)}   leave ${Fmt.clock(r.depart)}"
            k.drawText(right, w - m - soft.measureText(right), y, soft)
            for (e in extra) { y += 12; k.drawText(cut(e, soft, wide), m + 60, y, soft) }
            y += 9
        }
        plan.endArrive?.let { e ->
            if (y + 30 > h - 64) next()
            page!!.canvas.drawLine(m, y, w - m, y, rule); y += 17
            page!!.canvas.drawText(Fmt.clock(e), m, y, time)
            page!!.canvas.drawText(cut("End: " + (if (t.endMode == EndMode.RETURN) t.start?.name else t.end?.name).orEmpty(), body, wide), m + 60, y, body)
        }
        foot()
        val f = out(c, "Trip sheet ${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))}.pdf")
        f.outputStream().use { doc.writeTo(it) }; doc.close()
        return f
    }
}
