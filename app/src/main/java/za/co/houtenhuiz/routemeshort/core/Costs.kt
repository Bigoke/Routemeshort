package za.co.houtenhuiz.routemeshort.core

import java.time.LocalDate
import java.util.Locale

/** [running] costs count towards an actual-cost claim; tolls and parking don't belong to the running cost of a vehicle. */
enum class Spend(val label: String, val running: Boolean) {
    FUEL("Fuel", true), REPAIR("Service and repairs", true), TYRES("Tyres", true), LICENCE("Licence", true), INSURANCE("Insurance", true),
    FINANCE("Finance charges or lease", true), TICKET("Ticket or fare", false), STAY("Accommodation", false), TOLL("Toll", false), PARKING("Parking", false), OTHER("Other", false)
}

/** A slip. Date is an epoch day; 0 means a number was not filled in. */
data class Expense(
    val id: String = newId(), val vehicle: String? = null, val date: Long, val kind: Spend = Spend.FUEL, val amount: Double = 0.0,
    val litres: Double = 0.0, val odometer: Double = 0.0, val full: Boolean = true, val supplier: String = "", val note: String = "", val photo: String? = null,
    /** Empty for rand; a code such as EUR for a ticket bought abroad. */
    val currency: String = "",
) {
    /** Tickets and stays belong to the trip, not to a vehicle. */
    val travel get() = kind == Spend.TICKET || kind == Spend.STAY
}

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
    internal fun numbers(s: String) = money.findAll(s).mapNotNull { m -> (m.groupValues[1].filter(Char::isDigit) + "." + m.groupValues[2]).toDoubleOrNull() }.toList()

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
    private val names = listOf("jan|jän|janv|gen|ene", "feb|fév|fev|febr", "mar|mär|mrt|mars|maa", "apr|avr|abr", "may|mei|mai|mag", "jun|juin|giu", "jul|juil|lug", "aug|aoû|aou|ago", "sep|set|sept", "oct|okt|ott", "nov", "dec|des|dez|déc|dic")
    internal fun date(s: String): LocalDate? {
        Regex("""(20\d\d)[-/.](\d{1,2})[-/.](\d{1,2})""").find(s)?.let { m -> return day(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        Regex("""(?<!\d)(\d{1,2})[-/.](\d{1,2})[-/.](20\d\d|\d\d)(?!\d)""").find(s)?.let { m -> return day(m.groupValues[3].let { if (it.length == 2) "20$it" else it }, m.groupValues[2], m.groupValues[1]) }
        Regex("""(?<!\d)(\d{1,2})[ -]?([a-z]{3})[a-z]*\.?[ -]?(20\d\d|\d\d)?(?![\d:])""").findAll(s).firstNotNullOfOrNull { m -> val k = names.indexOfFirst { m.groupValues[2] in it.split('|') }; if (k < 0) null else day(m.groupValues[3].ifBlank { "${LocalDate.now().year}" }.let { if (it.length == 2) "20$it" else it }, "${k + 1}", m.groupValues[1]) }?.let { return it }
        Regex("""(?<!\d)(\d{1,2})[ -]([a-z]{3})[a-z]*[ -](20\d\d|\d\d)(?!\d)""").find(s)?.let { m -> val k = names.indexOfFirst { m.groupValues[2] in it.split('|') }; if (k >= 0) return day(m.groupValues[3].let { if (it.length == 2) "20$it" else it }, "${k + 1}", m.groupValues[1]) }
        return null
    }
    private fun day(y: String, m: String, d: String) = runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
}

/** A ticket or booking, read from a photo: a train, bus or flight, a hotel, or an appointment. */
enum class Booking(val label: String, val early: Int) { FLIGHT("Flight", 120), TRAIN("Train", 15), BUS("Bus", 10), FERRY("Ferry", 30), STAY("Place to sleep", 0), APPOINTMENT("Appointment", 10), OTHER("Booking", 10);
    val transport get() = this == FLIGHT || this == TRAIN || this == BUS || this == FERRY
}

data class Ticket(val kind: Booking, val from: String, val to: String, val date: LocalDate?, val time: Int?, val amount: Double?, val currency: String, val ref: String, val company: String) {
    val transport get() = kind.transport
}

object TicketReader {
    private fun has(l: List<String>, r: String) = l.any { Regex(r).containsMatchIn(it) }
    private val clock = Regex("""(?<![0-9:.])([01]?[0-9]|2[0-3])[h.:]([0-5][0-9])(?![0-9:]|[.][0-9])""")
    private val iata = Regex("""\b([A-Z]{3})\s*(?:-|–|—|→|->|>|to|TO|/)\s*([A-Z]{3})\b""")
    private val arrow = Regex("""^\s*(.{2,40}?)\s*(?:→|->|–>|⟶|►|>|—|–| - | to | nach | naar | à | a )\s*(.{2,40}?)\s*$""", RegexOption.IGNORE_CASE)
    private val companies = listOf("FlySafair", "Airlink", "SAA", "South African Airways", "Lift", "CemAir", "Gautrain", "Shosholoza Meyl", "Metrorail", "Intercape", "Greyhound", "Eldo", "Translux", "FlixBus", "Lufthansa", "KLM", "British Airways", "Emirates", "Qatar", "Ryanair", "easyJet", "Air France", "Deutsche Bahn", "DB", "SNCF", "Trenitalia", "Italo", "Eurostar", "ÖBB", "SBB", "NS", "Renfe", "Eurowings", "Vueling", "Wizz Air", "Turkish Airlines")

    fun read(lines: List<String>): Ticket {
        val low = lines.map { it.lowercase(Locale.ROOT) }
        val kind = when {
            has(low, """boarding|flight|gate\b|seat\b.*\d[a-k]\b|airline|airways|\bflt\b|vlug|flug|vol\b|vuelo""") || iata.containsMatchIn(lines.joinToString("\n")) -> Booking.FLIGHT
            has(low, """ferry|veerboot|fähre""") -> Booking.FERRY
            has(low, """\btrain|rail|platform|perron|gleis|\bcoach \d|carriage|wagon|\bice\b|tgv|bahn|sncf|trenitalia|renfe|eurostar|gautrain|shosholoza|metrorail|\bzug|\btrein""") -> Booking.TRAIN
            has(low, """\bbus\b|flixbus|intercape|greyhound|eldo|translux|coach""") -> Booking.BUS
            has(low, """check-?in|hotel|guest ?house|lodge|b&b|booking\.com|airbnb|nights?\b|nag(?:te)?\b|accommodation|verblyf""") -> Booking.STAY
            has(low, """appointment|afspraak|\bdr\.?\s|doctor|dokter|dentist|tandarts|clinic|kliniek|consult""") -> Booking.APPOINTMENT
            else -> Booking.OTHER
        }
        var from = ""; var to = ""
        iata.find(lines.joinToString("\n"))?.let { from = it.groupValues[1]; to = it.groupValues[2] }
        fun after(r: String) = lines.indices.firstNotNullOfOrNull { i -> Regex("""(?i)^\s*(?:$r)(?=[\s:.]|$)\s*[.:]?\s*(.*)$""").find(lines[i])?.groupValues?.get(1)?.trim()?.let { v -> v.replace(clock, "").trim().ifBlank { lines.getOrNull(i + 1)?.trim() } } }?.takeIf { it.isNotBlank() }
        if (from.isBlank()) after("from|van|von|de|da|depart(?:ure)?(?: station)?|origin|vertrek")?.let { from = it }
        if (to.isBlank()) after("to|na|nach|naar|à|a|arrival(?: station)?|destination|bestemming|aankoms")?.let { to = it }
        if (from.isBlank()) lines.firstNotNullOfOrNull { l -> arrow.find(l)?.takeIf { m -> m.groupValues[1].any(Char::isLetter) && m.groupValues[2].any(Char::isLetter) && !clock.containsMatchIn(m.value) } }?.let { from = it.groupValues[1].trim(); to = it.groupValues[2].trim() }
        if (kind == Booking.STAY || kind == Booking.APPOINTMENT || kind == Booking.OTHER) {
            val place = lines.firstNotNullOfOrNull { l -> Regex("""(?i)^\s*(?:hotel|property|accommodation|address|adres|location|venue|plek)\s*:\s*(.+)$""").find(l)?.groupValues?.get(1) } ?: lines.firstOrNull { l -> l.count { it.isLetter() } >= 4 && !Regex("""(?i)confirm|booking|reserv|ticket|invoice|receipt|appointment|afspraak|date|datum|time|tyd|dear|thank""").containsMatchIn(l) }?.trim().orEmpty()
            if (from.isBlank()) from = place; to = ""
        }
        // The time to be there: departure, check-in or the appointment, not boarding or arrival
        val lead = Regex("""dep|vertrek|abfahrt|départ|partenza|salida|check-?in|appointment|afspraak|\btime|tyd|\bat\b|\bom\b""")
        fun clockOf(m: MatchResult) = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        val times = low.indices.mapNotNull { i -> lead.find(low[i])?.let { k -> clock.find(lines[i], k.range.first)?.let(::clockOf) } } +
            low.indices.filter { !has(listOf(low[it]), """arr|aankoms|ankunft|boarding""") }.flatMap { i -> clock.findAll(lines[i]).map(::clockOf) }
        val time = times.firstOrNull() ?: if (kind == Booking.STAY) 14 * 60 else null
        val date = low.firstNotNullOfOrNull { SlipReader.date(it) }
        val currency = when { lines.any { "€" in it || Regex("""\bEUR\b""").containsMatchIn(it) } -> "EUR"; lines.any { "£" in it || "GBP" in it } -> "GBP"; lines.any { Regex("""US\$|\bUSD\b""").containsMatchIn(it) } -> "USD"; lines.any { "CHF" in it } -> "CHF"; else -> "" }
        val totals = low.indices.filter { Regex("""total|totaal|amount|price|preis|prijs|prix|prezzo|precio|tarif|fare|prys|bedrag|betrag|paid|betaal""").containsMatchIn(low[it]) && !Regex("""vat|btw|tax|mwst""").containsMatchIn(low[it]) }.flatMap { i -> SlipReader.numbers(lines[i].replace(clock, " ")) + (lines.getOrNull(i + 1)?.let { SlipReader.numbers(it.replace(clock, " ")) } ?: emptyList()) }
        val ref = lines.firstNotNullOfOrNull { l -> Regex("""(?i)(?:booking|reference|ref|pnr|confirmation|bevestiging|buchung|order|reservation|ticket)\s*(?:no\.?|number|nr\.?|code)?\s*[#:]?\s*([A-Z0-9]{5,12})\b""").find(l)?.groupValues?.get(1)?.takeIf { r -> r.any(Char::isDigit) || r.length == 6 } }.orEmpty()
        val company = companies.firstOrNull { c -> lines.any { Regex("""(?i)\b${Regex.escape(c)}\b""").containsMatchIn(it) } }.orEmpty()
        fun tidy(x: String) = x.trim(' ', ',', ':', '-').take(60)
        return Ticket(kind, tidy(from), tidy(to), date, time, totals.maxOrNull(), currency, ref, company)
    }
}
