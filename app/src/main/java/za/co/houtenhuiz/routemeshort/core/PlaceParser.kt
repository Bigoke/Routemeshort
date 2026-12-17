package za.co.houtenhuiz.routemeshort.core

/** Reads coordinates and Google Maps links that people paste instead of an address. */
object PlaceParser {
    private const val N = """(-?\d{1,3}\.\d+)"""
    private val plain = Regex("""^\s*\(?\s*$N\s*°?\s*[,; ]\s*$N\s*°?\s*\)?\s*$""")
    private val hemi = Regex("""^\s*(\d{1,3}(?:\.\d+)?)\s*°?\s*([NS])\s*[,; ]?\s*(\d{1,3}(?:\.\d+)?)\s*°?\s*([EW])\s*$""", RegexOption.IGNORE_CASE)
    private val dms = Regex("""(\d{1,3})\s*°\s*(\d{1,2})\s*['′’]\s*([\d.]+)\s*(?:["″”]|'')\s*([NS])\s*[,; ]?\s*(\d{1,3})\s*°\s*(\d{1,2})\s*['′’]\s*([\d.]+)\s*(?:["″”]|'')\s*([EW])""", RegexOption.IGNORE_CASE)
    private val pin = Regex("""!3d$N!4d$N""")
    private val param = Regex("""[?&](?:q|query|destination|daddr|ll)=(?:loc:)?$N(?:,|%2C)\+?$N""", RegexOption.IGNORE_CASE)
    private val at = Regex("""/@$N,$N""")
    private val path = Regex("""/(?:search|place|dir)/(?:[^?]*/)?$N,(?:\+|%20)?$N""")
    private val geo = Regex("""^geo:$N,$N""")
    private val geoQ = Regex("""^geo:.*[?&]q=$N,$N""")
    private val link = Regex("""https?://\S+""")

    fun coordinates(text: String): LatLng? {
        val s = text.trim()
        plain.find(s)?.let { return ok(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }
        hemi.find(s)?.let { m ->
            val g = m.groupValues
            return ok(g[1].toDouble() * sign(g[2]), g[3].toDouble() * sign(g[4]))
        }
        dms.find(s)?.let { m ->
            val g = m.groupValues
            return ok(
                (g[1].toDouble() + g[2].toDouble() / 60 + g[3].toDouble() / 3600) * sign(g[4]),
                (g[5].toDouble() + g[6].toDouble() / 60 + g[7].toDouble() / 3600) * sign(g[8]),
            )
        }
        for (r in listOf(geoQ, geo, pin, param, path, at)) r.find(s)?.let {
            val p = ok(it.groupValues[1].toDouble(), it.groupValues[2].toDouble())
            if (p != null && (p.lat != 0.0 || p.lng != 0.0)) return p
        }
        return null
    }

    private fun sign(h: String) = if (h.uppercase() in listOf("S", "W")) -1 else 1
    private fun ok(lat: Double, lng: Double) = if (lat in -90.0..90.0 && lng in -180.0..180.0) LatLng(lat, lng) else null

    fun link(text: String): String? = link.find(text)?.value?.trimEnd('.', ',', ')')

    fun isMapsLink(url: String) = Regex("""^https?://(maps\.app\.goo\.gl|goo\.gl/maps|maps\.google\.|(www\.)?google\.[a-z.]+/maps)""").containsMatchIn(url)

    /** The place name in a full Google Maps link, if it has one. */
    fun nameFromLink(url: String): String? = Regex("""/place/([^/@?]+)""").find(url)?.groupValues?.get(1)
        ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        ?.takeIf { it.isNotBlank() && coordinates(it) == null }

    /** A leading house number, such as "12" or "12A" in "12A Church Street". */
    fun houseNumber(q: String): String? = Regex("""^\s*(\d{1,5}[A-Za-z]?)\b(?!\s*(?:st|nd|rd|th|de|ste)\b)(?=\s+\p{L})""").find(q)?.groupValues?.get(1)

    data class Line(
        val address: String, val name: String, val phone: String, val contact: String = "", val email: String = "",
        val visit: Int? = null, val from: Int? = null, val to: Int? = null, val note: String = "",
    )

    /** One stop per line. Optional extra columns split by | or tab: address | name | phone */
    fun lines(text: String): List<Line> = text.lines().mapNotNull { raw ->
        val c = raw.split('|', '\t').map { it.trim() }
        val a = c[0].replace(Regex("""^(?:\d{1,3}[.)]|[-•*])\s+"""), "")
        if (a.isBlank()) null else Line(a, c.getOrElse(1) { "" }, c.getOrElse(2) { "" })
    }

    /** South African numbers to the international form WhatsApp needs. */
    fun whatsappNumber(phone: String): String? {
        val d = phone.filter { it.isDigit() }
        return when {
            phone.trim().startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.startsWith("0") && d.length == 10 -> "27" + d.drop(1)
            d.length >= 11 -> d
            else -> null
        }?.takeIf { it.length in 9..15 }
    }
}
