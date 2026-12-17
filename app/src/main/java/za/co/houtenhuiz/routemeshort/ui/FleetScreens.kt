package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import java.time.LocalDate

private const val DOT = "\u2002·\u2002"

@Composable
private fun AddButton(text: String, onClick: () -> Unit) = Box(Modifier.navigationBarsPadding().padding(18.dp, 10.dp)) { Cta(text, Modifier.fillMaxWidth(), Icons.Rounded.Add, onClick = onClick) }

@Composable
fun VehiclesScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val today = LocalDate.now().toEpochDay()
    Page("Vehicles", { vm.back() }, bottom = { AddButton("Add a vehicle") { vm.addVehicle() } }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(if (s.vehicles.isEmpty()) "Add each car or bakkie you drive for work. Every vehicle gets its own logbook, as SARS asks." else "Every vehicle has its own logbook, as SARS asks.", Modifier.padding(24.dp, 4.dp, 24.dp, 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.vehicles.isNotEmpty()) Group {
                s.vehicles.forEach { v ->
                    val state = if (!v.inUse(today)) tr("No longer used") else if (v.id == s.car?.id && s.vehicles.size > 1) tr("Usual vehicle") else null
                    Line(Icons.Rounded.DirectionsCar, v.title, listOfNotNull(v.reg.ifBlank { null }, state).joinToString(DOT), raw = true, tint = MaterialTheme.colorScheme.primary, onClick = { vm.open(Screen.VehicleView(v.id)) }) { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.outline) }
                }
            }
        }
    }
}

@Composable
fun DriversScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle()
    Page("Drivers", { vm.back() }, bottom = { AddButton("Add a driver") { vm.addDriver() } }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Shown on travel reports and logbooks.", Modifier.padding(24.dp, 4.dp, 24.dp, 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.drivers.isNotEmpty()) Group {
                s.drivers.forEach { d ->
                    Line(Icons.Rounded.Person, d.name.ifBlank { tr("No name") }, listOfNotNull(d.staff.ifBlank { null }, d.phone.ifBlank { null }, if (d.id == s.me?.id && s.drivers.size > 1) tr("Usual driver") else null).joinToString(DOT), raw = true, tint = MaterialTheme.colorScheme.primary, onClick = { vm.open(Screen.DriverView(d.id)) }) { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.outline) }
                }
            }
        }
    }
}

@Composable
fun VehicleScreen(vm: AppViewModel, id: String) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val v = s.vehicles.firstOrNull { it.id == id }
    if (v == null) { LaunchedEffect(Unit) { vm.back() }; return }
    fun set(f: (Vehicle) -> Vehicle) = vm.store.editVehicle(id, f)
    var ask by remember { mutableStateOf("") }; val year = Logbook.year(LocalDate.now()); val kwh = v.fuel == Fuel.ELECTRIC; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Page(if (v.blank) "New vehicle" else "Vehicle", { vm.back() }, actions = { IconButton({ ask = "delete" }) { Icon(Icons.Rounded.DeleteOutline, tr("Delete")) } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Edit("Make", v.make, KeyboardCapitalization.Words) { x -> set { it.copy(make = x.trim()) } }
            Edit("Model", v.model, KeyboardCapitalization.Words) { x -> set { it.copy(model = x.trim()) } }
            Row {
                Box(Modifier.weight(0.8f)) { Edit("Year", v.year, type = KeyboardType.Number) { x -> set { it.copy(year = x.filter(Char::isDigit).take(4)) } } }
                Box(Modifier.weight(1.2f)) { Edit("Registration", v.reg, KeyboardCapitalization.Characters) { x -> set { it.copy(reg = x.trim().uppercase()) } } }
            }
            Edit("Your own name for it (optional)", v.name, KeyboardCapitalization.Sentences) { x -> set { it.copy(name = x.trim()) } }
            if (s.vehicles.size > 1) Group(Modifier.padding(top = 8.dp)) { Toggle(Icons.Rounded.Star, "Usual vehicle", "Used for new routes", s.car?.id == id) { on -> if (on) vm.store.editSettings { it.copy(mainVehicle = id) } } }

            Label("Fuel")
            Choice(Fuel.entries.map { it to it.label }, v.fuel) { x -> set { it.copy(fuel = x) } }
            key(kwh) {
                Row {
                    Box(Modifier.weight(1f)) { Edit(if (kwh) "kWh per 100 km" else "Litres per 100 km", num(v.litres), type = KeyboardType.Decimal) { x -> set { it.copy(litres = dec(x) ?: 0.0) } } }
                    Box(Modifier.weight(1f)) { Edit(if (kwh) "Price per kWh (R)" else "Price per litre (R)", num(v.price), type = KeyboardType.Decimal) { x -> set { it.copy(price = dec(x) ?: 0.0) } } }
                }
            }

            Label("For SARS")
            Choice(Owner.entries.map { it to it.label }, v.owner) { x -> set { it.copy(owner = x) } }
            if (v.owner == Owner.COMPANY) Text("For a company car the logbook lowers the fringe benefit you are taxed on.", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = soft)
            Edit(if (v.owner == Owner.LEASED) "Cash value including VAT (R)" else "Price paid including VAT (R)", num(v.value), type = KeyboardType.Decimal) { x -> set { it.copy(value = dec(x) ?: 0.0) } }
            Text("Leave out finance charges and interest.", Modifier.padding(24.dp, 0.dp, 24.dp, 6.dp), style = MaterialTheme.typography.bodySmall, color = soft)
            Edit("VIN (optional)", v.vin, KeyboardCapitalization.Characters) { x -> set { it.copy(vin = x.trim().uppercase()) } }
            Group(Modifier.padding(top = 8.dp)) {
                Day(Icons.Rounded.Event, "First used for business", v.usedFrom, { ask = "from" }) { set { it.copy(usedFrom = null) } }
                Day(Icons.Rounded.EventBusy, "Last used", v.usedUntil, { ask = "until" }, "Fill in when you sell it") { set { it.copy(usedUntil = null) } }
                Toggle(Icons.Rounded.LocalGasStation, "I pay for all the fuel", null, v.paysFuel) { x -> set { it.copy(paysFuel = x) } }
                Toggle(Icons.Rounded.Build, "I pay for all the maintenance", "Switch off if it has a maintenance plan", v.paysUpkeep) { x -> set { it.copy(paysUpkeep = x) } }
            }

            Label("Care")
            Group {
                Line(Icons.Rounded.Speed, "Odometer now", vm.store.odometer(v)?.let { tr("About {0} km", "%,.0f".format(java.util.Locale.US, it).replace(',', ' ')) } ?: "Known after the first reading")
                Day(Icons.Rounded.Badge, "Licence disc valid until", v.discUntil, { ask = "disc" }) { set { it.copy(discUntil = null) } }
                Day(Icons.Rounded.Build, "Next service before", v.serviceBy, { ask = "service" }) { set { it.copy(serviceBy = null) } }
                Line(Icons.Rounded.Checklist, "Vehicle checks", "Before a drive, with photos of damage", onClick = { vm.open(Screen.Checks(id)) })
            }
            Row { Box(Modifier.weight(1f)) { Edit("Next service at (km)", num(v.serviceKm), type = KeyboardType.Number) { x -> set { it.copy(serviceKm = dec(x) ?: 0.0) } } }; Box(Modifier.weight(1f)) { Edit("New tyres at (km)", num(v.tyresKm), type = KeyboardType.Number) { x -> set { it.copy(tyresKm = dec(x) ?: 0.0) } } } }
            Text("You get a reminder 30 days, 7 days and 1 day before, or 1 000 km and 200 km before.", Modifier.padding(24.dp, 0.dp), style = MaterialTheme.typography.bodySmall, color = soft)

            Label("What it can carry")
            Row { Box(Modifier.weight(1f)) { Edit("Most weight (kg)", num(v.room.kg), type = KeyboardType.Number) { x -> set { it.copy(room = it.room.copy(kg = dec(x) ?: 0.0)) } } }; Box(Modifier.weight(1f)) { Edit("Most parcels", if (v.room.parcels > 0) "${v.room.parcels}" else "", type = KeyboardType.Number) { x -> set { it.copy(room = it.room.copy(parcels = x.toIntOrNull() ?: 0)) } } } }

            Label("Odometer")
            Group { for (y in listOf(year, year - 1)) { val o = v.odometer[y]; Line(Icons.Rounded.Speed, tr("Tax year {0}", y), tr("1 March: {0}, end of February: {1}", num(o?.open).ifBlank { tr("not filled in") }, num(o?.close).ifBlank { tr("not filled in") }), raw = true, onClick = { ask = "odo$y" }) } }
        }
    }
    when {
        ask == "from" -> DateDialog(v.usedFrom ?: LocalDate.now().toEpochDay(), { ask = "" }) { d -> set { it.copy(usedFrom = d) } }
        ask == "until" -> DateDialog(v.usedUntil ?: LocalDate.now().toEpochDay(), { ask = "" }) { d -> set { it.copy(usedUntil = d) } }
        ask == "disc" -> DateDialog(v.discUntil ?: LocalDate.now().toEpochDay(), { ask = "" }) { d -> set { it.copy(discUntil = d) } }
        ask == "service" -> DateDialog(v.serviceBy ?: LocalDate.now().toEpochDay(), { ask = "" }) { d -> set { it.copy(serviceBy = d) } }
        ask.startsWith("odo") -> OdometerDialog(vm, v, ask.drop(3).toInt()) { ask = "" }
        ask == "delete" -> if (vm.store.log.value.any { s.carOf(it) == id }) AlertDialog({ ask = "" }, text = { Text("This vehicle has drives in its logbook, so it can't be deleted. Fill in the date it was last used instead, and it disappears from the lists.") }, confirmButton = { TextButton({ ask = "" }) { Text("Got it") } })
            else AskDialog("Delete this vehicle?", "Its details are removed.", "Delete", { ask = "" }) { vm.store.editSettings { x -> x.copy(vehicles = x.vehicles.filter { it.id != id }) } }
    }
}

@Composable
private fun Day(icon: ImageVector, title: String, d: Long?, onClick: () -> Unit, empty: String = "Not filled in", clear: () -> Unit) =
    Line(icon, title, d?.let { date(it) } ?: empty, onClick = onClick) { if (d != null) IconButton(clear) { Icon(Icons.Rounded.Close, tr("Remove")) } }

@Composable
fun OdometerDialog(vm: AppViewModel, v: Vehicle, year: Int, onClose: () -> Unit) {
    val o = v.odometer[year] ?: Odometer()
    Two("Odometer", "Reading on 1 March (km)", num(o.open), if (LocalDate.now() <= Logbook.last(year)) "Reading today or end of February (km)" else "Reading at the end of February (km)", num(o.close), true, onClose) { a, b -> vm.store.editVehicle(v.id) { it.copy(odometer = it.odometer + (year to Odometer(dec(a), dec(b)))) } }
}

@Composable
fun DriverScreen(vm: AppViewModel, id: String) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val d = s.drivers.firstOrNull { it.id == id }
    if (d == null) { LaunchedEffect(Unit) { vm.back() }; return }
    fun set(f: (Driver) -> Driver) = vm.store.editDriver(id, f)
    var ask by remember { mutableStateOf("") }; val today = LocalDate.now().toEpochDay()
    Page(if (d.name.isBlank()) "New driver" else "Driver", { vm.back() }, actions = { IconButton({ ask = "delete" }) { Icon(Icons.Rounded.DeleteOutline, tr("Delete")) } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Edit("Name and surname", d.name, KeyboardCapitalization.Words) { x -> set { it.copy(name = x.trim()) } }
            Edit("Phone", d.phone, type = KeyboardType.Phone) { x -> set { it.copy(phone = x.trim()) } }
            Edit("Employee number", d.staff, KeyboardCapitalization.Characters) { x -> set { it.copy(staff = x.trim()) } }
            Edit("Driver's licence number", d.licence, KeyboardCapitalization.Characters) { x -> set { it.copy(licence = x.trim()) } }
            Edit("Income tax reference number", d.taxRef, type = KeyboardType.Number) { x -> set { it.copy(taxRef = x.trim()) } }
            Text("The tax number appears only on the logbook, never on travel reports. Everything stays on this phone and in your backups.", Modifier.padding(24.dp, 0.dp, 24.dp, 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Group {
                Day(Icons.Rounded.Badge, "Licence valid until", d.licenceUntil, { ask = "until" }) { set { it.copy(licenceUntil = null) } }
                if (s.drivers.size > 1) Toggle(Icons.Rounded.Star, "Usual driver", "Used for new routes", s.me?.id == id) { on -> if (on) vm.store.editSettings { it.copy(mainDriver = id) } }
            }
            d.licenceUntil?.let { u -> if (u < today + 60) Notice(if (u < today) "This licence has expired." else tr("This licence expires on {0}. Renew it in time.", date(u)), true, Modifier.padding(16.dp, 12.dp)) }
        }
    }
    when (ask) {
        "until" -> DateDialog(d.licenceUntil ?: today, { ask = "" }) { x -> set { it.copy(licenceUntil = x) } }
        "delete" -> AskDialog("Delete this driver?", "Earlier trips stay in the logbook without the name.", "Delete", { ask = "" }) { vm.store.editSettings { x -> x.copy(drivers = x.drivers.filter { it.id != id }) } }
    }
}

/** Pick one of a short list, or go and add one. */
@Composable
fun <T> PickDialog(title: String, options: List<Pair<T, String>>, selected: T?, add: String, onAdd: () -> Unit, onClose: () -> Unit, pick: (T) -> Unit) = AlertDialog(onClose,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { (v, t) -> Row(Modifier.fillMaxWidth().clickable { pick(v); onClose() }, verticalAlignment = Alignment.CenterVertically) { RadioButton(v == selected, null, Modifier.padding(12.dp)); Raw(t) } }
            TextButton({ onClose(); onAdd() }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text(add) }
        }
    }, confirmButton = { TextButton(onClose) { Text("Cancel") } })

/** Vehicle and driver of a route, each on one line. */
@Composable
fun WhoAndWhat(vm: AppViewModel, mode: TravelMode, vehicle: String?, driver: String?, always: Boolean, onLeave: () -> Unit, setVehicle: (String) -> Unit, setDriver: (String) -> Unit) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val today = LocalDate.now().toEpochDay(); var ask by remember { mutableStateOf("") }
    val car = s.vehicles.firstOrNull { it.id == vehicle } ?: s.car; val who = s.drivers.firstOrNull { it.id == driver } ?: s.me
    if (mode == TravelMode.DRIVE && (always || s.vehicles.size > 1)) Line(Icons.Rounded.DirectionsCar, "Vehicle", car?.let { v -> listOf(v.title, v.reg).filter { it.isNotBlank() }.distinct().joinToString(DOT) } ?: "Add one", onClick = { ask = "car" })
    if (always || s.drivers.size > 1) Line(Icons.Rounded.Person, "Driver", who?.name?.ifBlank { null } ?: "Add one", onClick = { ask = "who" })
    if (ask == "car") PickDialog("Vehicle", s.vehicles.filter { it.inUse(today) }.map { it.id to it.title }, car?.id, "Add a vehicle", { onLeave(); vm.addVehicle() }, { ask = "" }, setVehicle)
    if (ask == "who") PickDialog("Driver", s.drivers.map { it.id to it.name.ifBlank { tr("No name") } }, who?.id, "Add a driver", { onLeave(); vm.addDriver() }, { ask = "" }, setDriver)
}

/** Makes a new route from an existing one: choose what stays, then edit it. */
@Composable
fun CopySheet(vm: AppViewModel, t: Trip, onClose: () -> Unit) {
    var name by remember { mutableStateOf(t.name) }; var day by remember { mutableLongStateOf(vm.suggestedDay()) }; var pick by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(t.stops.map { it.id }.toSet()) }; var car by remember { mutableStateOf(t.vehicle) }; var who by remember { mutableStateOf(t.driver) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 18.dp)) {
            Text("Copy route", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
            Text("The original stays as it is.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(20.dp, 14.dp, 20.dp, 8.dp), label = { Text("Name of the new route") }, singleLine = true, shape = MaterialTheme.shapes.medium, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(KeyboardCapitalization.Sentences))
                Line(Icons.Rounded.CalendarMonth, "Date", dateLong(day), onClick = { pick = true })
                WhoAndWhat(vm, t.mode, car, who, false, onClose, { car = it }, { who = it })
                if (t.stops.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Label("Stops to take along", Modifier.weight(1f))
                    TextButton({ keep = if (keep.size == t.stops.size) emptySet() else t.stops.map { it.id }.toSet() }) { Text(if (keep.size == t.stops.size) "None" else "All") }
                }
                t.stops.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable { keep = if (s.id in keep) keep - s.id else keep + s.id }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(s.id in keep, null, Modifier.padding(12.dp)); Raw(s.name, maxLines = 1)
                    }
                }
            }
            Cta("Copy and edit", Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 0.dp), Icons.Rounded.ContentCopy) { onClose(); vm.copyTrip(t, name.trim().ifBlank { t.name }, day, keep, car, who) }
        }
    }
    if (pick) DateDialog(day, { pick = false }) { day = it }
}
