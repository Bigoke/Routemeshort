package za.co.houtenhuiz.routemeshort.core

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Reads stop lists from Excel and CSV files. */
object SheetReader {
    fun read(bytes: ByteArray): List<List<String>> =
        if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) xlsx(bytes) else csv(text(bytes))

    private fun text(b: ByteArray): String {
        val s = b.decodeToString().removePrefix("\uFEFF")
        return if ('\uFFFD' in s) String(b, Charsets.ISO_8859_1) else s
    }

    fun csv(text: String): List<List<String>> {
        val head = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        val sep = listOf(';', '\t', ',').maxBy { c -> head.count { it == c } }
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val cell = StringBuilder(); var quoted = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                quoted -> cell.append(c)
                c == sep -> { row += cell.toString().trim(); cell.clear() }
                c == '\n' -> { row += cell.toString().trim(); cell.clear(); rows += row; row = ArrayList() }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString().trim(); rows += row }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun xlsx(bytes: ByteArray): List<List<String>> {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) files[e.name] = z.readBytes()
            }
        }
        val shared = files["xl/sharedStrings.xml"]?.let { x -> all(dom(x), "si").map { si -> all(si, "t").joinToString("") { it.textContent } } } ?: emptyList()
        val sheet = files.keys.filter { "worksheets" in it }.minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: 99 } ?: return emptyList()
        return all(dom(files.getValue(sheet)), "row").map { r ->
            val out = ArrayList<String>()
            for (c in all(r, "c")) {
                val col = c.getAttribute("r").takeWhile { it.isLetter() }.fold(0) { a, ch -> a * 26 + (ch - 'A' + 1) } - 1
                while (out.size < col) out += ""
                val v = all(c, "v").firstOrNull()?.textContent.orEmpty()
                out += when (c.getAttribute("t")) { "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }; "inlineStr" -> all(c, "t").joinToString("") { it.textContent }; else -> v.removeSuffix(".0") }.trim()
            }
            out
        }.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun dom(b: ByteArray): Element {
        // A spreadsheet never needs a DOCTYPE; refusing it blocks files built to attack XML readers
        require(!b.decodeToString().contains("<!DOCTYPE")) { "Not a normal spreadsheet" }
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(b)).documentElement
    }
    private fun all(e: Element, tag: String): List<Element> = e.getElementsByTagName(tag).let { n -> (0 until n.length).map { n.item(it) as Element } }

    private val columns = listOf(
        "address" to listOf("address", "adres", "street", "straat", "location", "ligging", "place", "plek"),
        "name" to listOf("name", "naam", "client", "kliënt", "klient", "customer", "company", "maatskappy", "shop", "winkel"),
        "contact" to listOf("contact", "kontak", "person", "persoon"),
        "phone" to listOf("phone", "tel", "cell", "sel", "mobile", "foon", "number", "nommer"),
        "email" to listOf("email", "e-mail", "e-pos", "epos"),
        "visit" to listOf("visit", "minutes", "duration", "besoek", "minute"),
        "from" to listOf("from", "open", "van", "earliest"), "to" to listOf("until", "before", "close", "tot", "latest"),
        "note" to listOf("note", "nota", "comment", "instruction", "opmerking"), "town" to listOf("town", "city", "dorp", "stad", "suburb", "voorstad"),
        "lat" to listOf("lat"), "lng" to listOf("lon", "lng"),
    )

    /** Finds the columns by their headings, in English or Afrikaans. Without headings the first column is the address. */
    fun lines(rows: List<List<String>>): List<PlaceParser.Line> {
        if (rows.isEmpty()) return emptyList()
        val at = HashMap<String, Int>()
        val order = listOf("email", "lat", "lng", "address", "phone", "contact", "visit", "note", "town", "from", "to", "name")
        rows[0].forEachIndexed { i, h ->
            val t = h.lowercase()
            order.firstOrNull { k -> k !in at && columns.first { it.first == k }.second.any { w -> Regex("(^|[^\\p{L}])" + Regex.escape(w)).containsMatchIn(t) } }?.let { at[it] = i }
        }
        val headed = "address" in at || ("lat" in at && "lng" in at)
        if (!headed) return rows.mapNotNull { r -> r.firstOrNull { it.isNotBlank() }?.let { PlaceParser.Line(it, "", "") } }
        return rows.drop(1).mapNotNull { r ->
            fun c(k: String) = at[k]?.let { r.getOrNull(it) }?.trim().orEmpty()
            val spot = if (c("lat").isNotBlank() && c("lng").isNotBlank()) "${c("lat").replace(',', '.')}, ${c("lng").replace(',', '.')}" else ""
            val address = spot.ifBlank { listOf(c("address"), c("town")).filter { it.isNotBlank() }.joinToString(", ") }
            if (address.isBlank()) null
            else PlaceParser.Line(address, c("name"), c("phone"), c("contact"), c("email"), c("visit").filter { it.isDigit() }.toIntOrNull(), time(c("from")), time(c("to")), c("note"))
        }
    }

    /** "08:30", "8h30", "8" or Excel's fraction of a day, as minutes after midnight. */
    fun time(s: String): Int? {
        if (s.isBlank()) return null
        s.toDoubleOrNull()?.let { d -> if (d > 0 && d < 1) return Math.round(d * 1440).toInt(); if (d % 1 == 0.0 && d in 1.0..23.0) return d.toInt() * 60 }
        val m = Regex("""(\d{1,2})\s*[:hH.]\s*(\d{2})""").find(s) ?: return null
        return (m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()).takeIf { it < 1440 }
    }
}

/** Writes small Excel workbooks: text, numbers, dates, formulas and a bold heading style. */
class SheetWriter {
    class Formula(val text: String, val value: Double)
    class Bold(val text: String)
    private class Sheet(val name: String, val widths: List<Int>, val rows: List<List<Any?>>)
    private val sheets = ArrayList<Sheet>()

    fun sheet(name: String, widths: List<Int>, rows: List<List<Any?>>) = apply { sheets += Sheet(name, widths, rows) }

    private fun esc(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun col(i: Int): String = if (i < 26) "${'A' + i}" else col(i / 26 - 1) + ('A' + i % 26)

    fun bytes(): ByteArray {
        val x = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"; val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"; val pkg = "http://schemas.openxmlformats.org/package/2006"
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write((x + s).encodeToByteArray()); z.closeEntry() }
            put("[Content_Types].xml", "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>")
            put("_rels/.rels", "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            put("xl/workbook.xml", "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets>" + sheets.mapIndexed { i, s -> "<sheet name=\"${esc(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") + "</sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"$pkg/relationships\">" + sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } + "<Relationship Id=\"rId99\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>")
            put("xl/styles.xml", "<styleSheet xmlns=\"$main\"><numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/><numFmt numFmtId=\"165\" formatCode=\"#,##0.0\"/></numFmts><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"5\"><xf/><xf fontId=\"1\" applyFont=\"1\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf><xf numFmtId=\"164\" applyNumberFormat=\"1\"/><xf numFmtId=\"165\" applyNumberFormat=\"1\"/><xf numFmtId=\"165\" fontId=\"1\" applyFont=\"1\" applyNumberFormat=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>")
            sheets.forEachIndexed { i, s ->
                put("xl/worksheets/sheet${i + 1}.xml", "<worksheet xmlns=\"$main\"><cols>" + s.widths.mapIndexed { k, w -> "<col min=\"${k + 1}\" max=\"${k + 1}\" width=\"$w\" customWidth=\"1\"/>" }.joinToString("") + "</cols><sheetData>" +
                    s.rows.mapIndexed { r, row ->
                        "<row r=\"${r + 1}\">" + row.mapIndexed { k, v ->
                            val at = "r=\"${col(k)}${r + 1}\""
                            when (v) {
                                null, "" -> ""
                                is Bold -> "<c $at t=\"inlineStr\" s=\"1\"><is><t xml:space=\"preserve\">${esc(v.text)}</t></is></c>"
                                is Formula -> "<c $at s=\"4\"><f>${esc(v.text)}</f><v>${v.value}</v></c>"
                                is Number -> "<c $at s=\"3\"><v>$v</v></c>"
                                is LocalDate -> "<c $at s=\"2\"><v>${v.toEpochDay() + 25569}</v></c>"
                                else -> "<c $at t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>"
                            }
                        }.joinToString("") + "</row>"
                    }.joinToString("") + "</sheetData></worksheet>")
            }
        }
        return out.toByteArray()
    }
}
