package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate
import java.util.Locale

/** [running] costs count towards an actual-cost claim; tolls and parking don't belong to the running cost of a vehicle. */
enum class Spend(val label: String, val running: Boolean) {
    FUEL("Fuel", true), REPAIR("Service and repairs", true), TYRES("Tyres", true), LICENCE("Licence", true), INSURANCE("Insurance", true),
    FINANCE("Finance charges or lease", true), TOLL("Toll", false), PARKING("Parking", false), OTHER("Other", false)
}

/** A slip. Date is an epoch day; 0 means a number was not filled in. */
data class Expense(
    val id: String = newId(), val vehicle: String? = null, val date: Long, val kind: Spend = Spend.FUEL, val amount: Double = 0.0,
    val litres: Double = 0.0, val odometer: Double = 0.0, val full: Boolean = true, val supplier: String = "", val note: String = "", val photo: String? = null,
)

object Costs {
    /** BDO Tax Guide 2026: for wear and tear the value of the vehicle is limited, and spread over seven years. */
    const val WEAR_LIMIT = 800_000.0
    const val WEAR_YEARS = 7

    /** Litres per 100 km, measured from one full tank to the next. */
    fun measured(slips: List<Expense>): Double? {
        val s = slips.filter { it.kind == Spend.FUEL && it.litres > 0 && it.odometer > 0 }.sortedBy { it.odometer }
        val a = s.indexOfFirst { it.full }; val b = s.indexOfLast { it.full }
        if (a < 0 || b <= a) return null
        val km = s[b].odometer - s[a].odometer
        return if (km < 50) null else (s.subList(a + 1, b + 1).sumOf { it.litres } / km * 100).takeIf { it in 1.0..80.0 }
    }

    data class Actual(val byKind: Map<Spend, Double>, val wear: Double, val share: Double) {
        val spent get() = byKind.values.sum()
        val rand get() = (spent + wear) * share
    }

    /** What the year really cost, times the business part of the kilometres. */
    fun actual(year: Int, v: Vehicle, slips: List<Expense>, business: Double, total: Double?, today: LocalDate): Actual? {
        if (v.owner == Owner.COMPANY || total == null || total <= 0) return null
        val mine = slips.filter { it.kind.running && Logbook.year(LocalDate.ofEpochDay(it.date)) == year }
        val wear = if (v.owner == Owner.LEASED) 0.0 else minOf(v.value, WEAR_LIMIT) / WEAR_YEARS * CostScale.days(year, v, today) / 365
        if (mine.isEmpty()) return null
        return Actual(mine.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.amount } }, wear, (business / total).coerceIn(0.0, 1.0))
    }
}

/** Reads the useful numbers from the text on a fuel or repair slip. */
object SlipReader {
    data class Word(val text: String, val left: Int, val top: Int, val bottom: Int)
    data class Slip(val amount: Double?, val litres: Double?, val price: Double?, val date: LocalDate?, val odometer: Double?, val supplier: String, val fuel: Boolean)

    /** Text readers return columns separately; this puts what stands on one line back together. */
    fun rows(words: List<Word>): List<String> {
        val rows = ArrayList<MutableList<Word>>()
        for (w in words.sortedBy { (it.top + it.bottom) / 2 }) {
            val mid = (w.top + w.bottom) / 2
            val r = rows.lastOrNull()?.takeIf { l -> val h = l.last(); mid in h.top..h.bottom }
            if (r != null) r += w else rows += mutableListOf(w)
        }
        return rows.map { l -> l.sortedBy { it.left }.joinToString("  ") { it.text } }
    }

    private val money = Regex("""(?<![\d.,/])(\d{1,3}(?:[ ,]\d{3})+|\d+)[.,](\d{2,3})(?![\d/])""")
    private fun numbers(s: String) = money.findAll(s).mapNotNull { m -> (m.groupValues[1].filter(Char::isDigit) + "." + m.groupValues[2]).toDoubleOrNull() }.toList()

    fun read(lines: List<String>): Slip {
        val low = lines.map { it.lowercase(Locale.ROOT) }
        val litreLine = Regex("""(\d{1,3}[.,]\d{1,3})\s*(?:l|lt|ltr|ltrs|litres?|liters?|liter)\b""")
        val perLitre = Regex("""(?:r|@|c)?\s*(\d{1,2}[.,]\d{2,3})\s*(?:/|per)\s*(?:l|lt|ltr|litre|liter)\b""")
        var price = low.firstNotNullOfOrNull { perLitre.find(it)?.groupValues?.get(1)?.num() } ?: low.firstOrNull { Regex("""price|unit|r/l|prys""").containsMatchIn(it) && !Regex("total|totaal").containsMatchIn(it) }?.let { l -> numbers(l).firstOrNull { it in 10.0..60.0 } }
        var litres = low.firstNotNullOfOrNull { litreLine.find(it.replace(perLitre, " "))?.groupValues?.get(1)?.num() } ?: low.firstOrNull { Regex("""litre|liter|volume|qty|quantity""").containsMatchIn(it) }?.let { l -> numbers(l.replace(perLitre, " ")).firstOrNull { it in 1.0..500.0 && it != price } }
        val all = low.flatMapIndexed { i, l -> if (Regex("""vat|btw|tax|change|tendered|subtotal|sub total|sub-total|excl|points|saved|discount""").containsMatchIn(l)) emptyList() else numbers(l).map { i to it } }
        val totals = low.indices.filter { Regex("""total|totaal|amount|bedrag|to pay|due|sale""").containsMatchIn(low[it]) && !Regex("""vat|btw|sub|excl|items|litre|liter""").containsMatchIn(low[it]) }
            .mapNotNull { i -> numbers(lines[i]).maxOrNull() ?: lines.getOrNull(i + 1)?.let { numbers(it).maxOrNull() } }
        // Litres times price is the best witness for the total
        val sum = if (litres != null && price != null) litres * price else null
        val amount = all.map { it.second }.firstOrNull { sum != null && Math.abs(it - sum) < 0.02 * sum && it != litres && it != price } ?: totals.maxOrNull() ?: all.map { it.second }.filter { it != litres && it != price }.maxOrNull()
        if (litres == null && price != null && amount != null) litres = all.map { it.second }.firstOrNull { Math.abs(it * price!! - amount) < 0.02 * amount }
        if (price == null && litres != null && amount != null) price = (amount / litres).takeIf { it in 10.0..60.0 }
        val odo = low.indices.firstNotNullOfOrNull { i -> if (Regex("""\bodo|kilomet|km reading|km lesing|mileage""").containsMatchIn(low[i])) Regex("""\d{1,3}(?:[ ,]\d{3})+|\d{4,7}""").find(lines[i])?.value?.filter(Char::isDigit)?.toDoubleOrNull() else null }
        val fuel = litres != null || low.any { Regex("""diesel|petrol|unleaded|ulp|ppm|lrp|\b9[35]\b""").containsMatchIn(it) }
        val shop = lines.firstOrNull { l -> l.count { it.isLetter() } >= 4 && !Regex("""(?i)invoice|receipt|slip|welcome|welkom|tel|vat|copy|date""").containsMatchIn(l) }?.trim().orEmpty()
        return Slip(amount?.takeIf { it > 0 }, litres, price, low.firstNotNullOfOrNull { date(it) }, odo, shop.take(40).lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, fuel)
    }

    private fun String.num() = replace(',', '.').toDoubleOrNull()
    private val names = listOf("jan", "feb", "mar", "apr", "may|mei", "jun", "jul", "aug", "sep", "oct|okt", "nov", "dec|des")
    private fun date(s: String): LocalDate? {
        Regex("""(20\d\d)[-/.](\d{1,2})[-/.](\d{1,2})""").find(s)?.let { m -> return day(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        Regex("""(?<!\d)(\d{1,2})[-/.](\d{1,2})[-/.](20\d\d|\d\d)(?!\d)""").find(s)?.let { m -> return day(m.groupValues[3].let { if (it.length == 2) "20$it" else it }, m.groupValues[2], m.groupValues[1]) }
        Regex("""(?<!\d)(\d{1,2})[ -]([a-z]{3})[a-z]*[ -](20\d\d|\d\d)(?!\d)""").find(s)?.let { m -> val k = names.indexOfFirst { m.groupValues[2] in it.split('|') }; if (k >= 0) return day(m.groupValues[3].let { if (it.length == 2) "20$it" else it }, "${k + 1}", m.groupValues[1]) }
        return null
    }
    private fun day(y: String, m: String, d: String) = runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
}
