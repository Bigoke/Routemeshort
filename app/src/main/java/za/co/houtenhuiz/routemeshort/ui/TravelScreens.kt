package za.co.houtenhuiz.routemeshort.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import za.co.houtenhuiz.routemeshort.data.Hit
import za.co.houtenhuiz.routemeshort.data.SlipScan
import java.io.File
import java.time.LocalDate
import java.util.Locale

fun icon(b: Booking): ImageVector = when (b) {
    Booking.FLIGHT -> Icons.Rounded.Flight; Booking.TRAIN -> Icons.Rounded.Train; Booking.BUS -> Icons.Rounded.DirectionsBus; Booking.FERRY -> Icons.Rounded.DirectionsBoat
    Booking.STAY -> Icons.Rounded.Hotel; Booking.APPOINTMENT -> Icons.Rounded.EventAvailable; Booking.OTHER -> Icons.Rounded.ConfirmationNumber
}

/** An amount in its own currency; rand without a code. */
fun money(amount: Double, currency: String): String = if (currency.isBlank()) rand(amount) else currency + " " + "%,.2f".format(Locale.US, amount).replace(",", " ")
fun money(e: Expense) = money(e.amount, e.currency)

/** "Booked 09:00, be there at 08:50". */
fun bookedText(s: Stop): String? = s.booked?.let { b -> if (s.early > 0) tr("booked {0}, be there {1}", Fmt.clockMin(b), Fmt.clockMin((b - s.early).coerceAtLeast(0))) else tr("booked {0}", Fmt.clockMin(b)) }

/** Photograph a ticket, boarding pass, hotel booking or appointment card, check what was read, then put it on a route and in the costs. */
@Composable
fun ScanScreen(vm: AppViewModel, at: Screen.Scan) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val c = MaterialTheme.colorScheme
    var photo by remember { mutableStateOf<String?>(null) }; var reading by remember { mutableStateOf(false) }; var read by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(Booking.OTHER) }; var from by remember { mutableStateOf("") }; var to by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }; var time by remember { mutableStateOf<Int?>(null) }; var early by remember { mutableIntStateOf(10) }
    var amount by remember { mutableStateOf("") }; var currency by remember { mutableStateOf("") }; var ref by remember { mutableStateOf("") }; var company by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }; var place by remember { mutableStateOf<Hit?>(null) }; var finding by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }; var stop by remember { mutableStateOf(true) }; var cost by remember { mutableStateOf(true) }

    fun look(q: String) = scope.launch {
        if (q.isBlank()) return@launch
        finding = true
        val query = if (kind == Booking.FLIGHT && Regex("^[A-Z]{3}$").matches(q.trim())) "${q.trim()} airport" else q
        hits = runCatching { vm.geocoding.search(query, vm.here) }.getOrDefault(emptyList()).take(5); place = hits.firstOrNull(); finding = false
    }
    fun take(f: String) = scope.launch {
        photo = f; reading = true
        val l = SlipScan.lines(context, File(vm.store.photos, f)); reading = false; read = true
        if (l == null) { vm.message = "Nothing could be read on this photo. Fill in the details yourself."; return@launch }
        val t = TicketReader.read(l)
        kind = t.kind; from = t.from; to = t.to; t.date?.let { day = it.toEpochDay() }; time = t.time; early = t.kind.early
        amount = t.amount?.let { num(it) }.orEmpty(); currency = t.currency; ref = t.ref; company = t.company; cost = t.amount != null
        look(from)
    }
    val camera = rememberCamera(vm) { take(it) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { vm.savePhoto(u)?.let { take(it) } } }
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val route = at.tripId?.let { id -> trips.firstOrNull { it.id == id } } ?: trips.filter { day in it.days() || it.date == day }.maxByOrNull { it.date }

    Page("Scan a ticket or booking", { vm.back() }, bottom = {
        if (read) Box(Modifier.navigationBarsPadding().padding(18.dp, 10.dp)) {
            Cta(when { stop && cost -> "Add to the route and costs"; stop -> "Add to the route"; cost -> "Save the cost"; else -> "Done" }, Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = (!stop || (place != null && time != null)) && (!cost || dec(amount) != null)) {
                val what = listOfNotNull(company.ifBlank { null }, if (to.isNotBlank()) "$from → $to" else null, ref.ifBlank { null }?.let { tr("ref {0}", it) }).joinToString(", ")
                if (cost) vm.store.slips.put(Expense(date = day, kind = if (kind == Booking.STAY) Spend.STAY else if (kind.transport) Spend.TICKET else Spend.OTHER, amount = dec(amount) ?: 0.0, supplier = company.ifBlank { tr(kind.label) }, note = what, photo = photo, currency = currency))
                if (stop) vm.addBooking(route?.id, day, place!!, kind, time!!, early, what)
                else { vm.back(); vm.message = tr("Saved under Slips and costs.") }
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (!read) {
                Text("Photograph a train, bus or plane ticket, a boarding pass, a hotel booking or an appointment card. The app reads it on the phone and you check the details.", Modifier.padding(24.dp, 4.dp, 24.dp, 18.dp), color = c.onSurfaceVariant)
                if (reading) Column(Modifier.padding(24.dp, 10.dp)) { Text("Reading"); Spacer(Modifier.height(8.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else {
                    Cta("Photograph it", Modifier.fillMaxWidth().padding(20.dp, 4.dp), Icons.Rounded.PhotoCamera) { camera() }
                    Cta("Choose a photo or screenshot", Modifier.fillMaxWidth().padding(20.dp, 8.dp), Icons.Rounded.Photo, soft = true) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    TextButton({ read = true }, Modifier.padding(12.dp, 6.dp)) { Text("Type it in instead") }
                }
                return@Column
            }
            photo?.let { StopPhoto(vm, it, Modifier.fillMaxWidth().padding(20.dp, 4.dp).height(180.dp).clip(MaterialTheme.shapes.large).background(c.surfaceContainerHighest), whole = true) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Booking.entries.forEach { b -> FilterChip(kind == b, { kind = b; early = b.early }, { Text(b.label) }, leadingIcon = { Icon(icon(b), null, Modifier.size(18.dp)) }) }
            }
            key(read, photo) {
                Edit(if (kind.transport) "Leaving from" else "Place", from, KeyboardCapitalization.Words) { from = it }
                if (kind.transport) Edit("Going to", to, KeyboardCapitalization.Words) { to = it }
            }
            Group(Modifier.padding(top = 6.dp)) {
                Line(Icons.Rounded.CalendarMonth, "Date", dateLong(day), onClick = { ask = "date" })
                Line(icon(kind), when (kind) { Booking.STAY -> "Check-in"; Booking.APPOINTMENT, Booking.OTHER -> "Booked time"; else -> "Departs" }, time?.let { Fmt.clockMin(it) } ?: tr("Not read, tap to set"), onClick = { ask = "time" })
                Line(Icons.Rounded.AlarmOn, "Be there early") { Stepper(early, 5, 0..240, { Fmt.duration(it * 60.0) }) { early = it } }
            }
            Group(Modifier.padding(top = 12.dp)) {
                Toggle(Icons.Rounded.AddLocationAlt, "Put it on a route", if (route != null) tr("As a booked stop on {0}", route.name) else "As a booked stop on a new route", stop) { stop = it }
                if (stop) {
                    Line(Icons.Rounded.Search, "Find the place", if (finding) tr("Looking") else place?.let { listOf(it.name, it.address).filter { x -> x.isNotBlank() }.joinToString(", ") } ?: tr("Not found yet"), raw = place != null, onClick = { look(from) })
                    hits.drop(0).take(4).forEach { h -> Row(Modifier.fillMaxWidth().clickable { place = h }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(place == h, { place = h }); Raw(listOf(h.name, h.address).filter { it.isNotBlank() }.joinToString(", "), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) } }
                }
                Toggle(Icons.Rounded.ReceiptLong, "Save the cost", "Under Slips and costs, with the photo", cost) { cost = it }
            }
            if (cost) Row {
                Box(Modifier.weight(1.3f)) { Edit("Amount", amount, type = KeyboardType.Decimal) { amount = it } }
                Box(Modifier.weight(0.9f)) { Edit("Currency", currency.ifBlank { "ZAR" }, KeyboardCapitalization.Characters) { currency = it.trim().uppercase().take(3).let { x -> if (x == "ZAR" || x == "R") "" else x } } }
            }
            Edit("Booking reference", ref, KeyboardCapitalization.Characters) { ref = it.trim() }
            if (photo != null) Text("Compare the details with the photo; reading isn't perfect.", Modifier.padding(24.dp, 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
    if (ask == "date") DateDialog(day, { ask = "" }) { day = it }
    if (ask == "time") TimeDialog("Booked time", time ?: (9 * 60), null, { ask = "" }) { time = it }
}
