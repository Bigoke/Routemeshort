package za.co.houtenhuiz.routemeshort.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Field
import java.io.File
import java.util.Locale

private fun icon(f: Field): ImageVector = when (f) {
    Field.TIME -> Icons.Rounded.Schedule; Field.DATE -> Icons.Rounded.CalendarMonth; Field.PRIORITY -> Icons.Rounded.Flag; Field.LOCK -> Icons.Rounded.Lock
    Field.CONTACT -> Icons.Rounded.Person; Field.PHONE -> Icons.Rounded.Phone; Field.EMAIL -> Icons.Rounded.Email; Field.NOTE -> Icons.AutoMirrored.Rounded.Notes; Field.PHOTO -> Icons.Rounded.Photo
    Field.BOOKED -> Icons.Rounded.EventAvailable; Field.LOAD -> Icons.Rounded.Scale; Field.TICKS -> Icons.Rounded.Checklist; Field.PARCELS -> Icons.Rounded.Inventory2; Field.SIGN -> Icons.Rounded.Draw
}

private fun used(s: Stop, f: Field) = when (f) {
    Field.TIME -> s.from != null || s.to != null; Field.DATE -> s.date != null; Field.PRIORITY -> s.optional; Field.LOCK -> s.lock != Lock.NONE
    Field.CONTACT -> s.contact.isNotBlank(); Field.PHONE -> s.phone.isNotBlank(); Field.EMAIL -> s.email.isNotBlank(); Field.BOOKED -> s.booked != null; Field.LOAD -> s.load > 0; Field.TICKS -> s.ticks.isNotEmpty(); Field.PARCELS -> s.parcels.isNotEmpty(); Field.SIGN -> s.signature != null; Field.NOTE -> s.note.isNotBlank(); Field.PHOTO -> s.photo != null
}

@Composable
fun StopScreen(vm: AppViewModel, at: Screen.StopView) {
    val trips by vm.store.trips.collectAsState()
    val settings by vm.store.settings.collectAsState()
    val trip = trips.firstOrNull { it.id == at.tripId }; val s = trip?.stops?.firstOrNull { it.id == at.stopId }
    if (trip == null || s == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val context = LocalContext.current; val c = MaterialTheme.colorScheme; val scope = rememberCoroutineScope()
    // Always edit the newest version, so quick changes to two fields never undo each other
    fun set(f: (Stop) -> Stop) { vm.store.trip(trip.id)?.stops?.firstOrNull { it.id == s.id }?.let { vm.saveStop(trip.id, f(it)) } }
    var shown by remember { mutableStateOf(settings.fields + Field.entries.filter { used(s, it) }) }
    LaunchedEffect(Unit) {
        val missing = settings.customNames.filter { n -> s.custom.none { it.name.equals(n, true) } }
        if (missing.isNotEmpty()) set { it.copy(custom = it.custom + missing.map { n -> CustomField(n, "") }) }
    }
    var more by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }; var remove by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { vm.savePhoto(u)?.let { f -> set { it.copy(photo = f) } } } }
    val row = vm.timeline(trip, trip.dayOf(s)).rows.firstOrNull { it.stop.id == s.id }

    Page("Stop details", { vm.back() }, actions = { IconButton({ remove = true }) { Icon(Icons.Rounded.DeleteOutline, "Remove stop") } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Edit("Name", s.name, KeyboardCapitalization.Words) { v -> if (v.isNotBlank()) set { it.copy(name = v) } }
            Line(Icons.Rounded.Place, raw = true, title = s.address.ifBlank { "%.5f, %.5f".format(Locale.US, s.pos.lat, s.pos.lng) }, value = if (s.approx) "Only the street was found. Tap to place the pin." else "Tap to move the pin", tint = if (s.approx) c.tertiary else c.primary,
                onClick = { vm.open(Screen.Pin(trip.id, s.id, Purpose.STOP, s.pos)) })
            row?.let { r ->
                Row(Modifier.padding(20.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column { Raw(Fmt.clock(r.arrive), style = TimeStyle); Text(if (s.arrivedAt != null) "arrived" else "arrive", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    Column { Raw(Fmt.clock(r.depart), style = TimeStyle); Text(if (s.departedAt != null) "left" else "leave", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                    if (r.late > 60) Column { Raw(Fmt.duration(r.late), style = TimeStyle, color = c.error); Text("late", style = MaterialTheme.typography.bodySmall, color = c.error) }
                }
                if (s.phone.isNotBlank() || s.email.isNotBlank()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(20.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.phone.isNotBlank()) FilledTonalButton({ Share.call(context, s.phone) }) { Icon(Icons.Rounded.Phone, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Call") }
                    if (s.phone.isNotBlank()) FilledTonalButton({ if (!Share.whatsapp(context, s, Fmt.clock(r.arrive), trip.dayOf(s))) vm.message = "Check the phone number. Use the form 082 123 4567 or +27 82 123 4567." }) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("WhatsApp my time")
                    }
                    if (s.email.isNotBlank()) FilledTonalButton({ Share.email(context, s, Fmt.clock(r.arrive), trip.dayOf(s)) }) { Icon(Icons.Rounded.Email, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Email my time") }
                }
            }
            val past = remember(s.name, s.pos) { History.at(vm.store.visits.value, s.name, s.pos) }
            if (past.isNotEmpty()) {
                val usual = History.usual(past)
                Line(Icons.Rounded.History, if (past.size == 1) "Visited once before" else tr("Visited {0} times before", past.size), tr("Last on {0}", date(java.time.Instant.ofEpochMilli(past[0].arrived).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())) + (usual?.let { ", " + tr("usually {0}", Fmt.duration(it * 60.0)) } ?: ""), onClick = { ask = "history" }) {
                    if (usual != null && usual != s.visitMin) TextButton({ set { it.copy(visitMin = usual) } }) { Raw(tr("Use {0}", Fmt.duration(usual * 60.0))) }
                }
            }
            if (s.departedAt != null || s.signature != null || s.proof.isNotEmpty()) Cta("Share proof of visit", Modifier.fillMaxWidth().padding(16.dp, 8.dp), Icons.Rounded.Verified) { Share.proof(context, vm.store, trip, s) }
            if (s.skipped || s.leftOut) Box(Modifier.padding(16.dp, 8.dp)) {
                Notice(if (s.skipped) "You skipped this stop. Tap to put it back." else "Left out because the day was full. Tap to put it back.", false) { set { it.copy(skipped = false, leftOut = false, optional = false) } }
            }
            Line(Icons.Rounded.HourglassBottom, "Visit time") { Stepper(s.visitMin, 5, 0..720, { Fmt.duration(it * 60.0) }) { v -> set { it.copy(visitMin = v) } } }

            for (f in Field.entries.filter { it in shown && !(it == Field.TIME && s.booked != null) }) when (f) {
                Field.TIME -> Line(icon(f), "Arrive between", window(s.from, s.to) ?: "Any time") {
                    TextButton({ ask = "from" }) { Text(s.from?.let { Fmt.clockMin(it) } ?: "From") }; TextButton({ ask = "to" }) { Text(s.to?.let { Fmt.clockMin(it) } ?: "Until") }
                }
                Field.DATE -> Line(icon(f), "Date", s.date?.let { dateLong(it) } ?: "Same as the route", onClick = { ask = "date" }) {
                    if (s.date != null) IconButton({ set { it.copy(date = null) } }) { Icon(Icons.Rounded.Close, "Use the route's date") }
                }
                Field.PRIORITY -> Toggle(icon(f), "Must visit", if (s.optional) "Optional: left out if the day is too full" else "Always part of the route", !s.optional) { v -> set { it.copy(optional = !v) } }
                Field.LOCK -> Column {
                    Line(icon(f), "Place in route", when (s.lock) { Lock.NONE -> "Best place"; Lock.FIRST -> "Always first"; Lock.LAST -> "Always last"; Lock.POSITION -> tr("Always number {0}", s.lockPos) }) {
                        if (s.lock == Lock.POSITION) Stepper(s.lockPos, 1, 1..999, { "$it" }) { v -> set { it.copy(lockPos = v) } }
                    }
                    Choice(listOf(Lock.NONE to "Best", Lock.FIRST to "First", Lock.LAST to "Last", Lock.POSITION to "Number"), s.lock) { v -> set { it.copy(lock = v) } }
                }
                Field.CONTACT -> Edit("Contact person", s.contact, KeyboardCapitalization.Words) { v -> set { it.copy(contact = v) } }
                Field.PHONE -> Edit("Phone", s.phone, type = KeyboardType.Phone) { v -> set { it.copy(phone = v) } }
                Field.EMAIL -> Edit("Email", s.email, type = KeyboardType.Email) { v -> set { it.copy(email = v.trim()) } }
                Field.BOOKED -> Column {
                    Line(icon(f), "Booked time", bookedText(s) ?: tr("For a doctor, a ticket or a check-in")) {
                        TextButton({ ask = "booked" }) { Text(s.booked?.let { Fmt.clockMin(it) } ?: tr("Set")) }
                        if (s.booked != null) IconButton({ set { it.book(null) } }) { Icon(Icons.Rounded.Close, tr("Remove")) }
                    }
                    if (s.booked != null) Line(Icons.Rounded.AlarmOn, "Be there early") { Stepper(s.early, 5, 0..240, { Fmt.duration(it * 60.0) }) { v -> set { it.book(it.booked, v) } } }
                }
                Field.LOAD -> Edit("Weight of the load (kg)", num(s.load), type = KeyboardType.Decimal) { v -> set { it.copy(load = dec(v) ?: 0.0) } }
                Field.TICKS -> Ticks(s, ::set)
                Field.PARCELS -> Parcels(vm, s, false, ::set)
                Field.SIGN -> Line(Icons.Rounded.Draw, "Signature", if (s.signature != null) s.signedBy.ifBlank { tr("Signed") } else "You can also sign when you arrive") { FilledTonalButton({ ask = "sign" }) { Text(if (s.signature == null) "Sign" else "Sign again") } }
                Field.NOTE -> Column {
                    Edit("Note", s.note, KeyboardCapitalization.Sentences, lines = 5) { v -> set { it.copy(note = v) } }
                    if (s.note.isNotBlank()) Toggle(Icons.Rounded.NotificationsActive, "Show large when I arrive", null, s.remind) { v -> set { it.copy(remind = v) } }
                }
                Field.PHOTO -> Photo(vm, s.photo, { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { set { it.copy(photo = null) } }
            }
            s.custom.forEach { f ->
                key(f.name) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Edit(f.name, f.value, KeyboardCapitalization.Sentences) { v -> set { x -> x.copy(custom = x.custom.map { if (it.name == f.name) it.copy(value = v) else it }) } } }
                        IconButton({ set { x -> x.copy(custom = x.custom.filter { it.name != f.name }) } }, Modifier.padding(end = 10.dp)) { Icon(Icons.Rounded.Close, tr("Remove {0}", f.name)) }
                    }
                }
            }
            Box(Modifier.padding(12.dp, 14.dp, 12.dp, 0.dp)) {
                TextButton({ more = true }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Add field") }
                DropdownMenu(more, { more = false }) {
                    Field.entries.filter { it !in shown }.forEach { f -> DropdownMenuItem({ Text(f.label) }, { more = false; shown = shown + f }, leadingIcon = { Icon(icon(f), null) }) }
                    DropdownMenuItem({ Text("My own field") }, { more = false; ask = "custom" }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                }
            }
            TextButton({ vm.store.editSettings { it.copy(fields = shown, customNames = s.custom.map { f -> f.name }) }; vm.message = "Every stop now shows these fields." }, Modifier.padding(horizontal = 12.dp)) {
                Icon(Icons.Rounded.DoneAll, null); Spacer(Modifier.width(8.dp)); Text("Show these fields for every stop")
            }
            TextButton({ vm.store.remember(Place(name = s.name, address = s.address, pos = s.pos, contact = s.contact, phone = s.phone, note = s.note, email = s.email)); vm.message = tr("{0} is in your saved places.", s.name) }, Modifier.padding(horizontal = 12.dp)) {
                Icon(Icons.Rounded.BookmarkAdd, null); Spacer(Modifier.width(8.dp)); Text("Save to my places")
            }
        }
    }
    when (ask) {
        "booked" -> TimeDialog("Booked time", s.booked ?: (9 * 60), null, { ask = "" }) { m -> set { it.book(m) } }
        "from" -> TimeDialog("Arrive from", s.from ?: (9 * 60), { set { it.copy(from = null) } }, { ask = "" }) { m -> set { it.copy(from = m, to = it.to?.coerceAtLeast(m)) } }
        "to" -> TimeDialog("Arrive no later than", s.to ?: ((s.from ?: (9 * 60)) + 60).coerceAtMost(1439), { set { it.copy(to = null) } }, { ask = "" }) { m -> set { it.copy(to = m, from = it.from?.coerceAtMost(m)) } }
        "date" -> DateDialog(s.date ?: trip.date, { ask = "" }) { d -> set { it.copy(date = d.takeIf { d != trip.date }) } }
        "sign" -> SignDialog(vm, s.signedBy.ifBlank { s.contact }, { ask = "" }) { f, w -> set { it.copy(signature = f, signedBy = w) } }
        "history" -> AlertDialog({ ask = "" }, title = { Text("Earlier visits", style = MaterialTheme.typography.titleLarge) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) { History.at(vm.store.visits.value, s.name, s.pos).take(30).forEach { v ->
                val z = java.time.Instant.ofEpochMilli(v.arrived).atZone(java.time.ZoneId.systemDefault())
                Raw(date(z.toLocalDate().toEpochDay()) + "  " + "%02d:%02d".format(z.hour, z.minute) + "\u2002·\u2002" + Fmt.duration((v.left - v.arrived) / 1000.0), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                Raw(listOf(v.trip, v.note).filter { it.isNotBlank() }.joinToString("\u2002·\u2002"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } }
        }, confirmButton = { TextButton({ ask = "" }) { Text("Close") } })
        "custom" -> {
            var n by remember { mutableStateOf("") }
            AlertDialog({ ask = "" }, title = { Text("My own field", style = MaterialTheme.typography.titleLarge) }, text = { OutlinedTextField(n, { n = it }, label = { Text("Name, such as Order number") }, singleLine = true) },
                confirmButton = { TextButton({ val k = n.trim(); if (k.isNotEmpty()) set { x -> if (x.custom.any { it.name.equals(k, true) }) x else x.copy(custom = x.custom + CustomField(k, "")) }; ask = "" }) { Text("Add") } },
                dismissButton = { TextButton({ ask = "" }) { Text("Cancel") } })
        }
    }
    if (remove) AskDialog(tr("Remove {0}?", s.name), "It's taken off this route.", "Remove", { remove = false }) { vm.removeStop(trip.id, s.id) }
}

/** Text box that keeps its own text while typing, so the cursor never jumps. */
@Composable
fun Edit(label: String, value: String, caps: KeyboardCapitalization = KeyboardCapitalization.None, type: KeyboardType = KeyboardType.Text, lines: Int = 1, set: (String) -> Unit) {
    var t by remember { mutableStateOf(value) }
    OutlinedTextField(t, { t = it; set(it) }, Modifier.fillMaxWidth().padding(20.dp, 6.dp), shape = MaterialTheme.shapes.medium, label = { Text(label) }, singleLine = lines == 1, maxLines = lines, keyboardOptions = KeyboardOptions(capitalization = caps, keyboardType = type))
}

@Composable
private fun Photo(vm: AppViewModel, name: String?, pick: () -> Unit, clear: () -> Unit) {
    if (name == null) { Line(Icons.Rounded.Photo, "Add a photo", "Such as the gate or the entrance", onClick = pick); return }
    Column {
        StopPhoto(vm, name, Modifier.fillMaxWidth().padding(20.dp, 8.dp).height(190.dp).clip(MaterialTheme.shapes.medium))
        Row(Modifier.padding(horizontal = 12.dp)) { TextButton(pick) { Text("Change photo") }; TextButton(clear) { Text("Remove") } }
    }
}

@Composable
fun StopPhoto(vm: AppViewModel, name: String, modifier: Modifier, whole: Boolean = false) {
    val img by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(vm.store.photos, name).path
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f, o)
                var k = 1; while (o.outWidth / k > 1600) k *= 2
                BitmapFactory.decodeFile(f, BitmapFactory.Options().apply { inSampleSize = k })?.asImageBitmap()
            }.getOrNull()
        }
    }
    img?.let { Image(it, "Photo of this stop", modifier, contentScale = if (whole) ContentScale.Fit else ContentScale.Crop) }
}
