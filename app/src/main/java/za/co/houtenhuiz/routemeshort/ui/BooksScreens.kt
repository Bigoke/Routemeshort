package za.co.houtenhuiz.routemeshort.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.SlipScan
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

private const val DOT = "\u2002·\u2002"
fun rand(x: Double): String = "R" + "%,.2f".format(Locale.US, x).replace(",", " ")

fun icon(s: Spend): ImageVector = when (s) {
    Spend.FUEL -> Icons.Rounded.LocalGasStation; Spend.REPAIR -> Icons.Rounded.Build; Spend.TYRES -> Icons.Rounded.TripOrigin; Spend.LICENCE -> Icons.Rounded.Badge; Spend.INSURANCE -> Icons.Rounded.Shield
    Spend.TICKET -> Icons.Rounded.ConfirmationNumber; Spend.STAY -> Icons.Rounded.Hotel
    Spend.FINANCE -> Icons.Rounded.AccountBalance; Spend.TOLL -> Icons.Rounded.Toll; Spend.PARKING -> Icons.Rounded.LocalParking; Spend.OTHER -> Icons.Rounded.ReceiptLong
}

@Composable
private fun <T> Chips(options: List<Pair<T, String>>, on: T, pick: (T) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (v, t) -> FilterChip(v == on, { pick(v) }, { Raw(t) }) } }

@Composable
private fun Hero(top: String, main: String, under: String) = Column(Modifier.padding(16.dp, 4.dp).fillMaxWidth().background(SignFill, RoundedCornerShape(26.dp)).padding(22.dp)) {
    Raw(top, color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium); Raw(main, color = Color.White, style = MaterialTheme.typography.displaySmall); if (under.isNotBlank()) Raw(under, color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium)
}

// ---- slips

@Composable
fun SlipsScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val all by vm.store.slips.all.collectAsStateWithLifecycle(); val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope(); val context = LocalContext.current; var reading by remember { mutableStateOf(false) }
    var car by remember { mutableStateOf(s.car?.id) }; val travel = car == "travel"; val v = if (travel) null else s.vehicles.firstOrNull { it.id == car } ?: s.car
    val mine = all.filter { if (travel) it.travel else !it.travel && (v == null || (it.vehicle ?: s.vehicles.first().id) == v.id) }
    fun take(f: String) = scope.launch {
        reading = true; val r = SlipScan.read(context, File(vm.store.photos, f)); reading = false
        vm.newSlip(Expense(vehicle = v?.id, date = (r?.date?.takeIf { it <= LocalDate.now() && it > LocalDate.now().minusYears(2) } ?: LocalDate.now()).toEpochDay(), kind = if (r == null || r.fuel) Spend.FUEL else Spend.REPAIR, amount = r?.amount ?: 0.0, litres = r?.litres ?: 0.0, odometer = r?.odometer ?: 0.0, supplier = r?.supplier.orEmpty(), photo = f))
        if (r?.amount == null) vm.message = "The amount couldn't be read. The photo is kept, so you can type it in."
    }
    val camera = rememberCamera(vm) { take(it) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { vm.savePhoto(u)?.let { take(it) } } }
    Page("Slips and costs", { vm.back() }, bottom = {
        Row(Modifier.navigationBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cta("Type it in", Modifier.weight(1f), Icons.Rounded.Edit, soft = true) { vm.newSlip(Expense(vehicle = v?.id, date = LocalDate.now().toEpochDay())) }
            Cta("Photograph", Modifier.weight(1f), Icons.Rounded.PhotoCamera, enabled = !reading) { camera() }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (s.vehicles.isNotEmpty() || all.any { it.travel }) item { Chips(s.vehicles.map { it.id to it.title } + ("travel" to tr("Tickets and stays")), if (travel) "travel" else v?.id) { car = it } }
            item { TextButton({ vm.open(Screen.Scan()) }, Modifier.padding(12.dp, 0.dp)) { Icon(Icons.Rounded.ConfirmationNumber, null); Spacer(Modifier.width(8.dp)); Text("Scan a ticket or booking") } }
            if (reading) item { Column(Modifier.padding(24.dp, 10.dp)) { Text("Reading the slip"); Spacer(Modifier.height(8.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            item {
                val year = Logbook.year(LocalDate.now()); val y = mine.filter { Logbook.year(LocalDate.ofEpochDay(it.date)) == year }
                Hero(tr("Tax year {0}", year), rand(y.filter { it.currency.isBlank() }.sumOf { it.amount }) + y.filter { it.currency.isNotBlank() }.groupBy { it.currency }.entries.joinToString("") { (k, l) -> "  +  " + money(l.sumOf { it.amount }, k) }, if (y.isEmpty()) "" else tr("{0} slips", y.size) + DOT + tr("{0} on fuel", rand(y.filter { it.kind == Spend.FUEL }.sumOf { it.amount })))
            }
            val real = Costs.measured(mine)
            if (real != null && v != null) item {
                Spacer(Modifier.height(12.dp)); Group { Line(Icons.Rounded.LocalGasStation, "Measured use", tr("{0} l/100 km, from one full tank to the next", "%.1f".format(Locale.US, real))) { if (Math.abs(real - v.litres) > 0.1) TextButton({ vm.store.editVehicle(v.id) { it.copy(litres = Math.round(real * 10) / 10.0) } }) { Text("Use it") } } }
            }
            item { TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.padding(12.dp, 6.dp)) { Icon(Icons.Rounded.Photo, null); Spacer(Modifier.width(8.dp)); Text("Read a photo you already have") } }
            if (mine.isEmpty()) item { Text("Photograph a fuel or repair slip. The app reads the amount, litres and date, and you check them.", Modifier.padding(24.dp, 4.dp), color = c.onSurfaceVariant) }
            mine.sortedByDescending { it.date }.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.date)) }.forEach { (m, l) ->
                item { Row(Modifier.fillMaxWidth().padding(24.dp, 18.dp, 24.dp, 6.dp)) { Raw(Say.months[m.monthValue - 1] + " " + m.year, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.onSurfaceVariant); Raw(rand(l.filter { it.currency.isBlank() }.sumOf { it.amount }), style = MaterialTheme.typography.titleSmall) } }
                items(l, key = { it.id }) { e ->
                    Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.SlipView(e.id)) }.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(icon(e.kind)); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { Raw(e.supplier.ifBlank { tr(e.kind.label) }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge); Raw(listOfNotNull(date(e.date), tr(e.kind.label).takeIf { e.supplier.isNotBlank() }, e.litres.takeIf { it > 0 }?.let { "%.1f l".format(Locale.US, it) }).joinToString(DOT), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1) }
                        if (e.amount > 0) Raw(money(e), style = MaterialTheme.typography.titleSmall) else Text("Fill in", color = c.tertiary, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
fun SlipScreen(vm: AppViewModel, id: String) {
    val all by vm.store.slips.all.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle(); val e = all.firstOrNull { it.id == id }
    if (e == null) { LaunchedEffect(Unit) { vm.back() }; return }
    fun set(f: (Expense) -> Expense) { vm.store.slips.all.value.firstOrNull { it.id == id }?.let { vm.store.slips.put(f(it)) } }
    var ask by remember { mutableStateOf("") }
    var big by remember { mutableStateOf(false) }
    Page("Slip", { vm.back() }, actions = { IconButton({ ask = "delete" }) { Icon(Icons.Rounded.DeleteOutline, tr("Delete")) } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            e.photo?.let { StopPhoto(vm, it, Modifier.fillMaxWidth().padding(20.dp, 4.dp).height(if (big) 620.dp else 280.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { big = !big }, whole = true) }
            if (e.photo != null) Text("Compare the numbers with the photo; reading isn't perfect. Tap the photo to enlarge it.", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Chips(Spend.entries.map { it to tr(it.label) }, e.kind) { k -> set { it.copy(kind = k) } }
            if (e.currency.isNotBlank()) Text(tr("Amount in {0}", e.currency), Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Edit(if (e.currency.isBlank()) "Amount (R)" else "Amount", num(e.amount), type = KeyboardType.Decimal) { x -> set { it.copy(amount = dec(x) ?: 0.0) } }
            if (e.kind == Spend.FUEL) {
                Row { Box(Modifier.weight(1f)) { Edit("Litres", num(e.litres), type = KeyboardType.Decimal) { x -> set { it.copy(litres = dec(x) ?: 0.0) } } }; Box(Modifier.weight(1f)) { Edit("Odometer (km)", num(e.odometer), type = KeyboardType.Number) { x -> set { it.copy(odometer = dec(x) ?: 0.0) } } } }
                Group { Toggle(Icons.Rounded.LocalGasStation, "Filled to the top", "Needed to measure the real use", e.full) { x -> set { it.copy(full = x) } } }
            } else Edit("Odometer (km)", num(e.odometer), type = KeyboardType.Number) { x -> set { it.copy(odometer = dec(x) ?: 0.0) } }
            Edit("Where", e.supplier, KeyboardCapitalization.Words) { x -> set { it.copy(supplier = x.trim()) } }
            Edit("Note", e.note, KeyboardCapitalization.Sentences, lines = 3) { x -> set { it.copy(note = x.trim()) } }
            Group(Modifier.padding(top = 8.dp)) {
                Line(Icons.Rounded.CalendarMonth, "Date", date(e.date), onClick = { ask = "date" })
                if (s.vehicles.size > 1 && !e.travel) Line(Icons.Rounded.DirectionsCar, "Vehicle", (s.vehicles.firstOrNull { it.id == e.vehicle } ?: s.vehicles.first()).title, onClick = { ask = "car" })
            }
            if (!e.kind.running) Text("Not counted in the running costs for SARS.", Modifier.padding(24.dp, 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Cta("Save", Modifier.fillMaxWidth().padding(20.dp, 16.dp)) { vm.back() }
        }
    }
    when (ask) {
        "date" -> DateDialog(e.date, { ask = "" }) { d -> set { it.copy(date = d) } }
        "car" -> PickDialog("Vehicle", s.vehicles.map { it.id to it.title }, e.vehicle ?: s.vehicles.first().id, "Add a vehicle", { vm.addVehicle() }, { ask = "" }) { v -> set { it.copy(vehicle = v) } }
        "delete" -> AskDialog("Delete this slip?", "The photo goes too. SARS can ask for slips for years after a claim.", "Delete", { ask = "" }) { e.photo?.let { File(vm.store.photos, it).delete() }; vm.store.slips.remove(id) }
    }
}

// ---- month

@Composable
fun MonthScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val log by vm.store.log.collectAsStateWithLifecycle(); val slips by vm.store.slips.all.collectAsStateWithLifecycle(); val trips by vm.store.trips.collectAsStateWithLifecycle()
    var m by remember { mutableStateOf(YearMonth.now()) }; val context = LocalContext.current; val c = MaterialTheme.colorScheme
    val (cars, people) = remember(m, s, log, slips, trips) { vm.month(m) }; val title = Say.months[m.monthValue - 1] + " " + m.year; val km = cars.sumOf { it.second.meters }
    Page("Monthly summary", { vm.back() }, bottom = {
        Row(Modifier.navigationBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cta("Excel", Modifier.weight(1f), Icons.Rounded.TableChart, soft = true) { Share.monthSheet(context, title, cars, people) }
            Cta("Share PDF", Modifier.weight(1f), Icons.Rounded.IosShare) { Share.month(context, title, cars, people) }
        }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(8.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ m = m.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, tr("Month before")) }
                Raw(title, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                IconButton({ m = m.plusMonths(1) }, enabled = m < YearMonth.now()) { Icon(Icons.Rounded.ChevronRight, tr("Month after")) }
            }
            Hero(tr("Driven"), Fmt.km(km), tr("{0} for business", Fmt.km(cars.sumOf { it.second.business })) + DOT + tr("{0} spent", rand(cars.sumOf { it.second.spent })))
            if (cars.isEmpty() && people.isEmpty()) Text("Nothing was recorded in this month.", Modifier.padding(24.dp), color = c.onSurfaceVariant)
            for ((head, l) in listOf("Vehicles" to cars, "Drivers" to people)) if (l.isNotEmpty()) {
                Label(head)
                val most = l.maxOf { it.second.meters }.coerceAtLeast(1.0)
                l.forEach { (n, r) ->
                    Surface(Modifier.fillMaxWidth().padding(16.dp, 4.dp), MaterialTheme.shapes.large, c.surfaceContainer, border = Hairline()) {
                        Column(Modifier.padding(18.dp, 14.dp)) {
                            Row { Raw(n, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Raw(Fmt.km(r.meters), style = TimeStyle) }
                            Box(Modifier.padding(vertical = 8.dp).fillMaxWidth((r.meters / most).toFloat().coerceIn(0.02f, 1f)).height(8.dp).background(c.primary, RoundedCornerShape(4.dp)))
                            Raw(listOfNotNull(if (r.drives == 1) tr("1 drive") else tr("{0} drives", r.drives), Fmt.duration(r.seconds), r.average?.let { kmh(it) }).joinToString(DOT), style = MaterialTheme.typography.bodyMedium)
                            Raw(listOfNotNull(tr("{0} for business", Fmt.km(r.business)), if (r.judged > 0) tr("{0} of {1} on time", r.onTime, r.judged) else null, if (r.spent > 0) tr("{0} spent", rand(r.spent)) else null).joinToString(DOT), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ---- invoices

@Composable
fun InvoicesScreen(vm: AppViewModel) {
    val all by vm.store.invoices.all.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle(); val today = LocalDate.now().toEpochDay(); val c = MaterialTheme.colorScheme
    Page("Invoices", { vm.back() }, bottom = { Box(Modifier.navigationBarsPadding().padding(18.dp, 10.dp)) { Cta("New invoice", Modifier.fillMaxWidth(), Icons.Rounded.Add) { vm.newInvoice() } } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            val open = all.filter { !it.paid }
            if (all.isNotEmpty()) item { Hero(tr("Not paid yet"), rand(open.sumOf { it.total }), if (open.any { it.due < today }) tr("{0} overdue", rand(open.filter { it.due < today }.sumOf { it.total })) else "") }
            item { Spacer(Modifier.height(12.dp)); Group { Line(Icons.Rounded.Business, "Your business details and rates", s.business.name.ifBlank { tr("Fill these in first") }, onClick = { vm.open(Screen.BusinessView) }) } }
            if (all.isEmpty()) item { Text("Bill a client for the kilometres and time of a visit. You can also start one from a travel report.", Modifier.padding(24.dp, 16.dp), color = c.onSurfaceVariant) }
            items(all.sortedByDescending { it.number }, key = { it.id }) { i ->
                Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.InvoiceView(i.id)) }.padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Raw(i.client.ifBlank { tr("No client") }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); Raw(listOf(i.code, date(i.date), if (i.paid) tr("Paid") else if (i.due < today) tr("Overdue") else tr("Due {0}", date(i.due))).joinToString(DOT), style = MaterialTheme.typography.bodySmall, color = if (!i.paid && i.due < today) c.error else c.onSurfaceVariant) }
                    Raw(rand(i.total), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun InvoiceScreen(vm: AppViewModel, id: String) {
    val all by vm.store.invoices.all.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle(); val i = all.firstOrNull { it.id == id }
    if (i == null) { LaunchedEffect(Unit) { vm.back() }; return }
    fun set(f: (Invoice) -> Invoice) { vm.store.invoices.all.value.firstOrNull { it.id == id }?.let { vm.store.invoices.put(f(it)) } }
    var ask by remember { mutableStateOf("") }; var line by remember { mutableIntStateOf(-1) }; val context = LocalContext.current; val c = MaterialTheme.colorScheme
    Page(i.code, { vm.back() }, actions = { IconButton({ ask = "delete" }) { Icon(Icons.Rounded.DeleteOutline, tr("Delete")) } }, bottom = {
        Surface(color = c.surfaceContainer, shadowElevation = 12.dp) { Row(Modifier.navigationBarsPadding().padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Raw(rand(i.total), style = MaterialTheme.typography.headlineSmall); Raw(if (i.vat) tr("{0} VAT included", rand(i.tax)) else tr("No VAT"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
            Cta("Share PDF", icon = Icons.Rounded.IosShare, enabled = i.lines.isNotEmpty()) { val m = i.missing(s.business); if (m.isEmpty()) Share.invoice(context, i, s.business) else vm.message = tr("Still missing: {0}.", m.joinToString(", ") { tr(it) }) }
        } }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Edit("Client", i.client, KeyboardCapitalization.Words) { x -> set { it.copy(client = x) } }
            Edit("Client's address", i.address, KeyboardCapitalization.Words, lines = 3) { x -> set { it.copy(address = x) } }
            Edit("Client's email", i.email, type = KeyboardType.Email) { x -> set { it.copy(email = x.trim()) } }
            if (i.vat) Edit("Client's VAT number, if registered", i.vatNo, type = KeyboardType.Number) { x -> set { it.copy(vatNo = x.trim()) } }
            Label("What you bill")
            Group {
                i.lines.forEachIndexed { k, l -> Line(Icons.Rounded.Notes, l.text, listOf(num(l.qty).ifBlank { "0" }, l.unit).filter { it.isNotBlank() }.joinToString(" ") + " x " + rand(l.price), raw = true, onClick = { line = k; ask = "line" }) { Raw(rand(l.amount), style = MaterialTheme.typography.titleSmall) } }
                TextButton({ line = -1; ask = "line" }, Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Add a line") }
            }
            Group(Modifier.padding(top = 12.dp)) {
                Line(Icons.Rounded.CalendarMonth, "Date", date(i.date), onClick = { ask = "date" }); Line(Icons.Rounded.Event, "Pay before", date(i.due), onClick = { ask = "due" })
                Toggle(Icons.Rounded.Percent, "Charge 15% VAT", if (s.business.vatNo.isBlank()) "Only when you are registered. Fill in your VAT number first." else tr("Your VAT number: {0}", s.business.vatNo), i.vat) { x -> if (x && s.business.vatNo.isBlank()) vm.open(Screen.BusinessView) else set { it.copy(vat = x) } }
                Toggle(Icons.Rounded.CheckCircle, "Paid", null, i.paid) { x -> set { it.copy(paid = x) } }
            }
            Edit("Note on the invoice", i.note, KeyboardCapitalization.Sentences, lines = 3) { x -> set { it.copy(note = x) } }
        }
    }
    when (ask) {
        "date" -> DateDialog(i.date, { ask = "" }) { d -> set { it.copy(date = d, due = d + (it.due - it.date)) } }
        "due" -> DateDialog(i.due, { ask = "" }) { d -> set { it.copy(due = d) } }
        "delete" -> AskDialog("Delete this invoice?", "If you have already sent it, rather keep it: numbers should not have gaps.", "Delete", { ask = "" }) { vm.store.invoices.remove(id) }
        "line" -> {
            val l = i.lines.getOrNull(line); var t by remember { mutableStateOf(l?.text.orEmpty()) }; var q by remember { mutableStateOf(num(l?.qty ?: 1.0)) }; var u by remember { mutableStateOf(l?.unit.orEmpty()) }; var p by remember { mutableStateOf(num(l?.price)) }
            val n = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal)
            AlertDialog({ ask = "" }, title = { Text(if (l == null) "Add a line" else "Change the line", style = MaterialTheme.typography.titleLarge) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(t, { t = it }, label = { Text("Description") }); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(q, { q = it }, Modifier.weight(1f), label = { Text("Quantity") }, singleLine = true, keyboardOptions = n); OutlinedTextField(u, { u = it }, Modifier.weight(1f), label = { Text("Unit") }, singleLine = true) }
                    OutlinedTextField(p, { p = it }, label = { Text("Price without VAT (R)") }, singleLine = true, keyboardOptions = n)
                }
            }, confirmButton = { TextButton({ val x = InvoiceLine(t.trim(), dec(q) ?: 1.0, u.trim(), dec(p) ?: 0.0); if (x.text.isNotBlank()) { set { v -> v.copy(lines = if (l == null) v.lines + x else v.lines.mapIndexed { k, o -> if (k == line) x else o }) }; ask = "" } }) { Text("Save") } },
                dismissButton = { Row { if (l != null) TextButton({ set { v -> v.copy(lines = v.lines.filterIndexed { k, _ -> k != line }) }; ask = "" }) { Text("Remove") }; TextButton({ ask = "" }) { Text("Cancel") } } })
        }
    }
}

@Composable
fun BusinessScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val b = s.business
    fun set(f: (Business) -> Business) = vm.store.editSettings { it.copy(business = f(it.business)) }
    Page("Your business", { vm.back() }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Edit("Business name", b.name, KeyboardCapitalization.Words) { x -> set { it.copy(name = x.trim()) } }
            Edit("Address", b.address, KeyboardCapitalization.Words, lines = 3) { x -> set { it.copy(address = x.trim()) } }
            Edit("VAT number, if registered", b.vatNo, type = KeyboardType.Number) { x -> set { it.copy(vatNo = x.trim()) } }
            Edit("Phone", b.phone, type = KeyboardType.Phone) { x -> set { it.copy(phone = x.trim()) } }; Edit("Email", b.email, type = KeyboardType.Email) { x -> set { it.copy(email = x.trim()) } }
            Edit("Bank details for payment", b.bank, KeyboardCapitalization.Sentences, lines = 5) { x -> set { it.copy(bank = x.trim()) } }
            Text("Printed on your invoices. Kept on this phone and in your backups.", Modifier.padding(24.dp, 0.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Label("Rates without VAT")
            Row { Box(Modifier.weight(1f)) { Edit("Per km (R)", num(b.perKm), type = KeyboardType.Decimal) { x -> set { it.copy(perKm = dec(x) ?: 0.0) } } }; Box(Modifier.weight(1f)) { Edit("Per hour (R)", num(b.perHour), type = KeyboardType.Decimal) { x -> set { it.copy(perHour = dec(x) ?: 0.0) } } } }
            Edit("Call-out fee (R)", num(b.callOut), type = KeyboardType.Decimal) { x -> set { it.copy(callOut = dec(x) ?: 0.0) } }
            Group(Modifier.padding(top = 8.dp)) {
                Line(Icons.Rounded.Event, "Time to pay") { Stepper(b.termDays, 1, 0..90, { tr("{0} days", it) }) { x -> set { it.copy(termDays = x) } } }
                Line(Icons.Rounded.Numbers, "Next invoice number") { Stepper(maxOf(b.next, vm.nextInvoice()), 1, vm.nextInvoice()..99_999, { "$it" }) { x -> set { it.copy(next = x) } } }
            }
        }
    }
}

// ---- vehicle checks

@Composable
fun ChecksScreen(vm: AppViewModel, car: String) {
    val all by vm.store.checks.all.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle(); val v = s.vehicles.firstOrNull { it.id == car }; val c = MaterialTheme.colorScheme
    if (v == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val mine = all.filter { it.vehicle == car }.sortedByDescending { it.at }
    Page("Vehicle checks", { vm.back() }, bottom = { Box(Modifier.navigationBarsPadding().padding(18.dp, 10.dp)) { Cta("Check it now", Modifier.fillMaxWidth(), Icons.Rounded.Checklist) { vm.newCheck(car) } } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Raw(v.title, Modifier.padding(24.dp, 0.dp, 24.dp, 8.dp), color = c.onSurfaceVariant) }
            val bad = mine.flatMap { k -> k.problems.map { k to it } }
            if (bad.isNotEmpty()) { item { Label("Still to fix") }; item { Group { bad.forEach { (k, p) -> Line(Icons.Rounded.WarningAmber, p.name, listOf(date(dayOf(k.at)), p.note).filter { it.isNotBlank() }.joinToString(DOT), tint = c.tertiary) { TextButton({ vm.store.checks.put(k.copy(items = k.items.map { if (it.name == p.name) it.copy(fixed = true) else it })) }) { Text("Fixed") } } } } } }
            if (mine.isEmpty()) item { Text("A short walk round the vehicle before you leave. Photos of damage show what was already there.", Modifier.padding(24.dp, 8.dp), color = c.onSurfaceVariant) }
            else item { Label("Earlier checks") }
            items(mine, key = { it.id }) { k -> Line(if (k.problems.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, date(dayOf(k.at)) + "  " + clockAt(k.at), listOfNotNull(s.drivers.firstOrNull { it.id == k.driver }?.name, if (!k.done) tr("Not finished") else if (k.items.none { it.ok == false }) tr("All in order") else if (k.items.count { it.ok == false } == 1) tr("1 problem") else tr("{0} problems", k.items.count { it.ok == false })).joinToString(DOT), raw = true, tint = if (k.problems.isEmpty()) c.primary else c.tertiary, onClick = { vm.open(Screen.CheckView(k.id)) }) }
        }
    }
}

fun dayOf(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

@Composable
fun CheckScreen(vm: AppViewModel, id: String) {
    val all by vm.store.checks.all.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle(); val k = all.firstOrNull { it.id == id }; val c = MaterialTheme.colorScheme; val context = LocalContext.current
    if (k == null) { LaunchedEffect(Unit) { vm.back() }; return }
    fun set(f: (Check) -> Check) { vm.store.checks.all.value.firstOrNull { it.id == id }?.let { vm.store.checks.put(f(it)) } }
    fun item(n: String, f: (CheckItem) -> CheckItem) = set { x -> x.copy(items = x.items.map { if (it.name == n) f(it) else it }) }
    var sign by remember { mutableStateOf(false) }; var remove by remember { mutableStateOf(false) }; var target by remember { mutableStateOf("") }; val v = s.vehicles.firstOrNull { it.id == k.vehicle }
    val camera = rememberCamera(vm) { f -> item(target) { it.copy(photos = it.photos + f) } }; val left = k.items.count { it.ok == null }
    Page("Vehicle check", { vm.back() }, actions = { if (k.done) IconButton({ v?.let { Share.check(context, vm.store, k, it, s.drivers.firstOrNull { d -> d.id == k.driver }) } }) { Icon(Icons.Rounded.IosShare, tr("Share PDF")) }; IconButton({ remove = true }) { Icon(Icons.Rounded.DeleteOutline, tr("Delete")) } }, bottom = {
        if (!k.done) Box(Modifier.navigationBarsPadding().padding(18.dp, 10.dp)) {
            if (left == k.items.size) Cta("Everything is in order", Modifier.fillMaxWidth(), Icons.Rounded.DoneAll) { set { x -> x.copy(items = x.items.map { it.copy(ok = true) }) } }
            else Cta(if (left > 0) tr("{0} still to check", left) else "Finish the check", Modifier.fillMaxWidth(), enabled = left == 0) { set { it.copy(done = true) }; vm.back() }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Raw(listOfNotNull(v?.title, v?.reg?.ifBlank { null }, date(dayOf(k.at)) + " " + clockAt(k.at)).joinToString(DOT), Modifier.padding(24.dp, 0.dp, 24.dp, 8.dp), color = c.onSurfaceVariant)
            Edit("Odometer (km)", num(k.odometer), type = KeyboardType.Number) { x -> set { it.copy(odometer = dec(x) ?: 0.0) } }
            Label("Fuel in the tank"); Choice(listOf(0 to "Empty", 2 to "1/4", 4 to "1/2", 6 to "3/4", 8 to "Full"), k.fuel) { x -> set { it.copy(fuel = x) } }
            Spacer(Modifier.height(10.dp))
            k.items.forEach { t ->
                Surface(Modifier.fillMaxWidth().padding(16.dp, 4.dp), MaterialTheme.shapes.large, c.surfaceContainer, border = Hairline()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(Modifier.padding(start = 18.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            FilterChip(t.ok == true, { item(t.name) { it.copy(ok = true) } }, { Text("Good") }); Spacer(Modifier.width(8.dp)); FilterChip(t.ok == false, { item(t.name) { it.copy(ok = false) } }, { Text("Problem") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.tertiaryContainer, selectedLabelColor = c.onTertiaryContainer))
                        }
                        if (t.ok == false) {
                            Edit("What is wrong?", t.note, KeyboardCapitalization.Sentences, lines = 3) { x -> item(t.name) { it.copy(note = x) } }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(18.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { t.photos.forEach { StopPhoto(vm, it, Modifier.size(84.dp).clip(MaterialTheme.shapes.medium)) }; FilledTonalButton({ target = t.name; camera() }) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Take photo") } }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp)); Group { Line(Icons.Rounded.Draw, "Signature of the driver", if (k.signature != null) tr("Signed") else "Optional") { FilledTonalButton({ sign = true }) { Text(if (k.signature == null) "Sign" else "Sign again") } } }
            if (k.items.any { it.ok == false && it.name in listOf("Brakes", "Tyres and tread", "Lights and indicators", "Seat belts") }) Notice("Have this fixed before you drive. It isn't safe, and the vehicle may not be roadworthy.", true, Modifier.padding(16.dp, 12.dp))
        }
    }
    if (sign) SignDialog(vm, s.drivers.firstOrNull { it.id == k.driver }?.name.orEmpty(), { sign = false }) { f, _ -> set { it.copy(signature = f) } }
    if (remove) AskDialog("Delete this check?", "Its photos go too.", "Delete", { remove = false }) { k.items.flatMap { it.photos }.forEach { File(vm.store.photos, it).delete() }; vm.store.checks.remove(id) }
}

// ---- split

@Composable
fun SplitSheet(vm: AppViewModel, t: Trip, day: Long, onClose: () -> Unit) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val today = LocalDate.now().toEpochDay(); val cars = s.vehicles.filter { it.inUse(today) }
    var on by remember { mutableStateOf(cars.take(6).map { it.id }.toSet()) }; val c = MaterialTheme.colorScheme; val open = t.stopsOn(day).filter { it.active && !it.closed }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = c.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 18.dp)) {
            Text("Split between vehicles", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
            Raw(tr("Divides the {0} open stops so that everybody finishes as early as possible, within what each vehicle can carry. The original route stays.", open.size), Modifier.padding(20.dp, 6.dp), color = c.onSurfaceVariant)
            cars.forEach { v ->
                Row(Modifier.fillMaxWidth().clickable { on = if (v.id in on) on - v.id else if (on.size < 6) on + v.id else on }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(v.id in on, null, Modifier.padding(12.dp)); Column { Raw(v.title); Raw(listOfNotNull(v.room.kg.takeIf { it > 0 }?.let { tr("up to {0} kg", num(it)) }, v.room.parcels.takeIf { it > 0 }?.let { tr("up to {0} parcels", it) }).joinToString(", ").ifBlank { tr("No load limit filled in") }, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                }
            }
            TextButton({ onClose(); vm.addVehicle() }, Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Add a vehicle") }
            Cta(tr("Make {0} routes", on.size), Modifier.fillMaxWidth().padding(20.dp, 8.dp, 20.dp, 0.dp), Icons.Rounded.CallSplit, enabled = on.size >= 2 && open.size >= 2) { onClose(); vm.split(t.id, day, cars.filter { it.id in on }) }
        }
    }
}
