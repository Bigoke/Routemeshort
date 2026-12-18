package za.co.houtenhuiz.routemeshort.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import za.co.houtenhuiz.routemeshort.nav.Sounds
import za.co.houtenhuiz.routemeshort.sys.Backup
import za.co.houtenhuiz.routemeshort.sys.OfflineMaps
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.util.Locale

private val prompts = listOf(Prompt.SOUND to "Sounds", Prompt.VOICE to "Voice", Prompt.BOTH to "Both", Prompt.SILENT to "Silent")

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    fun set(f: (Settings) -> Settings) = vm.store.editSettings(f)
    var ask by remember { mutableStateOf("") }; var maps by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { OfflineMaps.list(context) { maps = it.size } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) scope.launch { vm.message = if (withContext(Dispatchers.IO) { runCatching { vm.store.backupZip(context.contentResolver.openOutputStream(u)!!) }.isSuccess }) "Backup saved." else "Couldn't save the backup. Try another folder." }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch { vm.message = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(u)!!.use { vm.store.restoreAny(it) } } }.fold({ tr("Backup restored. Routes in it: {0}.", it) }, { "That file isn't a RoutMeShort backup." }) }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            context.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            set { it.copy(backupFolder = u.toString()) }
            scope.launch { vm.message = if (withContext(Dispatchers.IO) { Backup.run(context) }) "Daily backup is on. The first one has been saved." else "Couldn't write to that folder. Choose another one." }
        }
    }
    var sounds by remember { mutableStateOf<Sounds?>(null) }
    DisposableEffect(Unit) { onDispose { sounds?.close() } }
    fun hear(walk: Boolean) { sounds?.close(); sounds = Sounds(context, walk) { vm.store.settings.value }.also { it.example() } }
    // Android wants these one after the other: first the sensors, then "all the time" on its own screen
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (za.co.houtenhuiz.routemeshort.sys.Detect.allowed(context)) { set { it.copy(detect = true) }; za.co.houtenhuiz.routemeshort.sys.Detect.sync(context) } else vm.message = "To notice drives, location must be allowed all the time, and physical activity too. You can change this in the phone's app settings." }
    val sensors = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (android.os.Build.VERSION.SDK_INT >= 29) always.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) else { set { it.copy(detect = true) }; za.co.houtenhuiz.routemeshort.sys.Detect.sync(context) } }
    Page("You", null) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Profile(vm, s)
            Label("Your vehicles and business")
            Group {
                Line(Icons.Rounded.DirectionsCar, "Vehicles", s.vehicles.joinToString(", ") { it.title }.ifBlank { tr("SARS details, fuel cost and odometer") }, onClick = { vm.open(Screen.Vehicles) })
                Line(Icons.Rounded.Person, "Drivers", s.drivers.joinToString(", ") { it.name }.ifBlank { tr("Shown on reports and logbooks") }, onClick = { vm.open(Screen.Drivers) })
                Line(Icons.Rounded.Business, "Your business", s.business.name.ifBlank { tr("Details and rates for invoices") }, onClick = { vm.open(Screen.BusinessView) })
                Line(Icons.Rounded.Bookmarks, "Saved places", "Clients and places you use often", onClick = { vm.open(Screen.PlacesView) })
            }
            Label("Get started")
            Group {
                Line(Icons.Rounded.AutoFixHigh, "Setup wizard", "Go through the first steps again", onClick = { vm.startSetup() })
                Line(Icons.Rounded.BatteryChargingFull, "Run with the screen off", if (KeepAlive.on(context)) "Allowed" else "Not allowed yet: navigation may stop when the screen is off", onClick = { KeepAlive.ask(context) })
            }
            Label("Language")
            Group { Choice(listOf(AppLang.ENGLISH to "English", AppLang.AFRIKAANS to "Afrikaans"), s.lang) { v -> set { it.copy(lang = v, voice = if (v == AppLang.AFRIKAANS) Voice.AFRIKAANS else Voice.ENGLISH) } } }
            Label("Navigation prompts")
            Group {
                Line(Icons.Rounded.DirectionsCar, "When driving") { TextButton({ hear(false) }) { Text("Listen") } }
                Choice(prompts, s.drivePrompt) { v -> set { it.copy(drivePrompt = v) } }
                Line(Icons.AutoMirrored.Rounded.DirectionsWalk, "When walking") { TextButton({ hear(true) }) { Text("Listen") } }
                Choice(prompts, s.walkPrompt) { v -> set { it.copy(walkPrompt = v) } }
                Line(Icons.Rounded.RecordVoiceOver, "Voice language", if (s.voice == Voice.AFRIKAANS) "Uses the phone's Afrikaans voice if one is installed" else null)
                Choice(listOf(Voice.ENGLISH to "English", Voice.AFRIKAANS to "Afrikaans"), s.voice) { v -> set { it.copy(voice = v) } }
                Toggle(Icons.Rounded.Vibration, "Vibrate", null, s.vibrate) { v -> set { it.copy(vibrate = v) } }
                Toggle(Icons.Rounded.Speed, "Speed limits", "Shown and warned about where the map knows them. Road signs always count first.", s.limits) { v -> set { it.copy(limits = v) } }
                Toggle(Icons.Rounded.Signpost, "Show street names", null, s.showStreet) { v -> set { it.copy(showStreet = v) } }
            }
            Label("Planning")
            Group {
                Line(Icons.Rounded.Home, "Usual start point", s.home?.let { listOf(it.name, it.address).filter { x -> x.isNotBlank() }.joinToString(", ") } ?: "Not set", onClick = { vm.open(Screen.Add(null, Purpose.HOME)) }) {
                    if (s.home != null) IconButton({ set { it.copy(home = null) } }) { Icon(Icons.Rounded.Close, tr("Remove")) }
                }
                Line(Icons.Rounded.HourglassBottom, "Visit time for new stops") { Stepper(s.defaultVisit, 5, 0..240, { "$it min" }) { v -> set { it.copy(defaultVisit = v) } } }
                Line(Icons.Rounded.Traffic, "Extra time for traffic", "Added to every drive") { Stepper(s.basePercent, 5, 0..100, { "$it%" }) { v -> set { it.copy(basePercent = v) } } }
                Line(Icons.Rounded.Timelapse, "In weekday peak hours", "06:30 to 08:30 and 16:00 to 18:00") { Stepper(s.peakPercent, 5, 0..200, { "$it%" }) { v -> set { it.copy(peakPercent = v) } } }
                Toggle(Icons.Rounded.Thunderstorm, "Weather and warnings", "Forecast by Open-Meteo", s.weather) { v -> set { it.copy(weather = v) } }
            }
            Label("On the road")
            Group {
                Toggle(Icons.Rounded.Checklist, "Vehicle check before driving", "Asked before the first drive of the day", s.checkFirst) { v -> set { it.copy(checkFirst = v) } }
                Toggle(Icons.Rounded.DirectionsCar, "Notice forgotten drives", "Records a drive when you forget to start navigation. You choose business or private afterwards.", s.detect) { v -> if (v) ask = "detect" else { set { it.copy(detect = false) }; za.co.houtenhuiz.routemeshort.sys.Detect.sync(context) } }
            }
            Label("Clients")
            Group {
                Line(Icons.AutoMirrored.Rounded.Send, "Tell the next client", "Offered when you leave a stop, and when you stand still while running late")
                Choice(listOf(Tell.WHATSAPP to "WhatsApp", Tell.SMS to "SMS", Tell.OFF to "Off"), s.tell) { v -> set { it.copy(tell = v) } }
            }
            Label("Address search")
            Group {
                Toggle(Icons.Rounded.Public, "Only South Africa", "Includes Lesotho and Eswatini", s.southAfricaOnly) { v -> set { it.copy(southAfricaOnly = v) } }
                Toggle(Icons.Rounded.PhoneAndroid, "Also use the phone's address lookup", "Often better at house numbers. Searches go to the phone's provider, usually Google.", s.phoneLookup) { v -> set { it.copy(phoneLookup = v) } }
                Line(Icons.Rounded.Key, "openrouteservice key", if (s.orsKey.isBlank()) "Optional. Faster planning for long lists." else "Added", onClick = { ask = "key" })
            }
            Label("Appearance")
            Group { Choice(listOf(ThemeMode.SYSTEM to "Phone", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.theme) { v -> set { it.copy(theme = v) } } }
            Label("Your data")
            Group {
                Line(Icons.Rounded.CloudSync, "Daily backup", if (s.backupFolder == null) "Choose a folder to switch it on" else if (s.lastBackup == 0L) "On, no backup yet" else tr("Last saved {0}", Instant.ofEpochMilli(s.lastBackup).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))), onClick = { folder.launch(null) }) {
                    if (s.backupFolder != null) IconButton({ set { it.copy(backupFolder = null) } }) { Icon(Icons.Rounded.Close, tr("Switch off")) }
                }
                Line(Icons.Rounded.Save, "Save a backup now", "Everything, photos and signatures included", onClick = { save.launch("RoutMeShort backup.zip") })
                Line(Icons.Rounded.Restore, "Restore a backup", onClick = { load.launch(arrayOf("*/*")) })
                Line(Icons.Rounded.DownloadForOffline, "Offline maps", if (maps == 0) "Save one from a route's menu" else if (maps == 1) "1 saved. Tap to delete." else tr("{0} saved. Tap to delete.", maps), onClick = { if (maps > 0) ask = "maps" })
                Line(Icons.Rounded.Info, "About", "Houtenhuiz Development Studio", onClick = { vm.open(Screen.About) })
            }
        }
    }
    when (ask) {
        "key" -> {
            var t by remember { mutableStateOf(s.orsKey) }; val link = LocalUriHandler.current
            AlertDialog({ ask = "" }, title = { Text("openrouteservice key", style = MaterialTheme.typography.titleLarge) }, text = {
                Column {
                    Text("The app works without a key. A free key from HeiGIT makes planning faster for long lists.")
                    TextButton({ link.openUri("https://account.heigit.org/") }) { Text("Get a free key") }
                    OutlinedTextField(t, { t = it.trim() }, label = { Text("Key") }, singleLine = true)
                }
            }, confirmButton = { TextButton({ set { it.copy(orsKey = t) }; ask = "" }) { Text("Save") } }, dismissButton = { TextButton({ ask = "" }) { Text("Cancel") } })
        }
        "detect" -> AskDialog("Notice forgotten drives?", "The phone then tells the app when you are in a vehicle, also when the app is closed. The app records where the drive started and ended and how far it was. This stays on your phone, uses some battery, and needs location to be allowed all the time.", "Go on", { ask = "" }) { sensors.launch(za.co.houtenhuiz.routemeshort.sys.Detect.needed().toTypedArray()) }
        "maps" -> AskDialog("Delete offline maps?", "You can save them again from each route.", "Delete", { ask = "" }) { OfflineMaps.clear(context) { maps = 0 } }
    }
}

/** Who is using the app, at the top of the You tab. */
@Composable
private fun Profile(vm: AppViewModel, s: Settings) {
    val c = MaterialTheme.colorScheme; val me = s.me
    val name = me?.name?.takeIf { it.isNotBlank() }
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SignFill).clickable { if (me != null) vm.open(Screen.DriverView(me.id)) else vm.startSetup() }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(58.dp).background(Color.White.copy(alpha = 0.16f), CircleShape), Alignment.Center) {
            if (name != null) Raw(name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }, color = Color.White, style = MaterialTheme.typography.titleLarge)
            else Icon(Icons.Rounded.Person, null, tint = Color.White)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            if (name != null) Raw(name, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) else Text("Set up your profile", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Raw(listOfNotNull(s.business.name.takeIf { it.isNotBlank() }, s.car?.title).joinToString("\u2002·\u2002").ifBlank { tr("Your name, vehicle and business") }, color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White)
    }
}

internal fun num(d: Double?) = if (d == null || d == 0.0) "" else if (d % 1 == 0.0) "%.0f".format(Locale.US, d) else "%.2f".format(Locale.US, d).trimEnd('0')
internal fun dec(s: String) = s.replace(" ", "").replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }

@Composable
internal fun Two(title: String, l1: String, v1: String, l2: String, v2: String, number: Boolean, onClose: () -> Unit, set: (String, String) -> Unit) {
    var a by remember { mutableStateOf(v1) }; var b by remember { mutableStateOf(v2) }
    val k = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text)
    AlertDialog(onClose, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(a, { a = it }, label = { Text(l1) }, singleLine = true, keyboardOptions = k); OutlinedTextField(b, { b = it }, label = { Text(l2) }, singleLine = true, keyboardOptions = k) }
    }, confirmButton = { TextButton({ set(a.trim(), b.trim()); onClose() }) { Text("Save") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

@Composable
fun LogScreen(vm: AppViewModel) {
    val log by vm.store.log.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current; val z = ZoneId.systemDefault(); val c = MaterialTheme.colorScheme; val today = LocalDate.now()
    fun day(e: LogEntry) = Instant.ofEpochMilli(e.startedAt).atZone(z).toLocalDate()
    fun km(m: Double) = "%,.1f km".format(Locale.US, m / 1000)
    var chosen by remember { mutableStateOf(s.car?.id) }; val car = s.vehicles.firstOrNull { it.id == chosen } ?: s.car; var why by remember { mutableStateOf(false) }
    val drives = log.filter { !it.walking && (car == null || s.carOf(it) == car.id) }
    val years = (drives.map { Logbook.year(day(it)) } + Logbook.year(today)).distinct().sortedDescending()
    var year by remember { mutableIntStateOf(Logbook.year(today)) }; var pick by remember { mutableStateOf(false) }; var edit by remember { mutableStateOf<LogEntry?>(null) }; var odo by remember { mutableStateOf(false) }; var share by remember { mutableStateOf(false) }
    val mine = drives.filter { Logbook.year(day(it)) == year }
    val rows = mine.map { Drive(day(it), it.from, it.to, it.meters / 1000, it.business, it.reason, s.drivers.firstOrNull { d -> d.id == it.driver }?.name.orEmpty()) }
    val o = car?.odometer?.get(year) ?: Odometer(); val sum = Logbook.summary(rows, o)
    val claim = car?.let { CostScale.claim(year, it, sum.business, sum.total, today) }; val payer = s.drivers.firstOrNull { d -> mine.mapNotNull { it.driver }.distinct().singleOrNull() == d.id } ?: s.me
    Page("Records", null, actions = {
        Box { TextButton({ pick = true }) { Raw(tr("Tax year {0}", year)); Icon(Icons.Rounded.ArrowDropDown, null) }; DropdownMenu(pick, { pick = false }) { years.forEach { y -> DropdownMenuItem({ Raw(tr("Tax year {0}", y)) }, { year = y; pick = false }) } } }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (s.vehicles.size > 1) item { Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.vehicles.forEach { v -> FilterChip(v.id == car?.id, { chosen = v.id }, { Raw(v.title) }) } } }
            item {
                Column(Modifier.padding(16.dp, 4.dp).fillMaxWidth().background(SignFill, RoundedCornerShape(26.dp)).padding(22.dp)) {
                    Text("Business kilometres", color = Color(0xFFBFE6D6)); Raw(km(sum.business * 1000), color = Color.White, style = MaterialTheme.typography.displaySmall)
                    Raw(date(Logbook.first(year).toEpochDay()) + " - " + date(Logbook.last(year).toEpochDay()), color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium)
                    sum.share?.let { Spacer(Modifier.height(12.dp)); LinearProgressIndicator({ it.toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), color = Color.White, trackColor = Color(0x40FFFFFF)); Spacer(Modifier.height(6.dp)); Raw(tr("{0}% of {1} this year", Math.round(it * 100), km((sum.total ?: 0.0) * 1000)), color = Color.White, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Group {
                    Line(Icons.Rounded.Speed, "Odometer", tr("1 March: {0}, end of February: {1}", num(o.open).ifBlank { tr("not filled in") }, num(o.close).ifBlank { tr("not filled in") }), onClick = { if (car == null) vm.addVehicle() else odo = true })
                    if (car == null) Line(Icons.Rounded.DirectionsCar, "Add your vehicle", "SARS asks for its details on the logbook", onClick = { vm.addVehicle() })
                    else Line(Icons.Rounded.Calculate, "Estimate from the SARS table", claim?.let { tr("R{0} so far, at R{1} per km", "%,.0f".format(Locale.US, it.rand), "%.2f".format(Locale.US, it.rate)) } ?: when (CostScale.missing(year, car, sum.total)) {
                        CostScale.Missing.VALUE -> "Fill in what the vehicle cost"; CostScale.Missing.ODOMETER -> "Fill in both odometer readings"; CostScale.Missing.COMPANY -> "Not for a company car"; else -> "No table in the app for this tax year"
                    }, onClick = { why = true })
                    if (car != null) vm.store.slips.all.collectAsStateWithLifecycle().value.let { slips ->
                        val a = Costs.actual(year, car, slips.filter { (it.vehicle ?: s.vehicles.first().id) == car.id }, sum.business, sum.total, today)
                        Line(Icons.Rounded.ReceiptLong, "Slips and costs", a?.let { tr("R{0} so far by actual costs", "%,.0f".format(Locale.US, it.rand)) } ?: "Photograph fuel and repair slips", onClick = { vm.open(Screen.Slips) })
                    }
                    Line(Icons.Rounded.Insights, "Monthly summary", "Per vehicle and per driver", onClick = { vm.open(Screen.Month) })
                    Line(Icons.Rounded.RequestQuote, "Invoices", "Bill clients for travel and time", onClick = { vm.open(Screen.Invoices) })
                    Line(Icons.Rounded.IosShare, "Share for your tax return", "Excel or PDF, in the order SARS asks for", onClick = { if (car == null) vm.addVehicle() else share = true })
                }
            }
            if (mine.any { it.auto }) item { Notice("Drives marked \"Noticed\" aren't in your business kilometres yet. Tap each one to choose.", false, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
            if (sum.problem) item { Notice("The logged kilometres are more than the odometer allows. Check the readings.", true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) { odo = true } }
            if (sum.noReason > 0) item { Notice(if (sum.noReason == 1) "1 business trip has no reason yet. SARS asks for one." else tr("{0} business trips have no reason yet. SARS asks for one.", sum.noReason), true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
            if (mine.isEmpty()) item { Text("Each drive between stops is added here as you navigate.", Modifier.padding(24.dp), color = c.onSurfaceVariant) }
            mine.sortedByDescending { it.startedAt }.groupBy { day(it).withDayOfMonth(1) }.forEach { (m, l) ->
                item { Row(Modifier.fillMaxWidth().padding(end = 24.dp), verticalAlignment = Alignment.Bottom) { Raw(Say.months[m.monthValue - 1] + " " + m.year, Modifier.weight(1f).padding(start = 24.dp, top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = c.onSurfaceVariant); Raw(km(l.sumOf { it.meters }), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleSmall) } }
                items(l, key = { it.id }) { e ->
                    Row(Modifier.fillMaxWidth().clickable { edit = e }.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(if (e.auto) Icons.Rounded.QuestionMark else if (e.business) Icons.Rounded.Work else Icons.Rounded.Person, if (e.business) c.primary else c.onSurfaceVariant, if (e.business) c.primaryContainer else c.surfaceContainerHighest); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Raw(tr("{0} to {1}", e.from, e.to), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Raw(listOf(date(day(e).toEpochDay()), if (e.auto) tr("Noticed") else if (!e.business) tr("Private") else e.reason.ifBlank { tr("No reason") }).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodySmall, color = if (e.business && e.reason.isBlank()) c.tertiary else c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Raw(km(e.meters), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
    val carSlips = vm.store.slips.all.value.filter { car != null && (it.vehicle ?: s.vehicles.first().id) == car.id }; val real = car?.let { Costs.actual(year, it, carSlips, sum.business, sum.total, today) }
    edit?.let { e ->
        var x by remember(e.id) { mutableStateOf(e) }; var t by remember(e.id) { mutableStateOf("%.1f".format(Locale.US, e.meters / 1000)) }
        ModalBottomSheet({ edit = null }, sheetState = rememberModalBottomSheetState(true), containerColor = c.surfaceContainer) {
            Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 18.dp)) {
                Raw(tr("{0} to {1}", e.from, e.to), Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp), style = MaterialTheme.typography.titleLarge)
                Choice(listOf(true to "Business", false to "Private"), x.business) { x = x.copy(business = it) }
                if (x.business) Edit("Reason for the trip", e.reason, androidx.compose.ui.text.input.KeyboardCapitalization.Sentences) { x = x.copy(reason = it) }
                Edit("Kilometres", t, type = KeyboardType.Decimal) { t = it }
                if (s.vehicles.size > 1) { Label("Vehicle"); Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.vehicles.forEach { v -> FilterChip(v.id == s.carOf(x), { x = x.copy(vehicle = v.id) }, { Raw(v.title) }) } } }
                Text("Driving between home and your usual workplace counts as private for SARS.", Modifier.padding(20.dp, 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                Row(Modifier.padding(20.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cta("Delete", Modifier.weight(1f), soft = true) { vm.store.removeLog(e.id); edit = null }
                    Cta("Save", Modifier.weight(1f)) { vm.store.putLog(x.copy(auto = false, reason = x.reason.trim(), meters = dec(t)?.let { it * 1000 } ?: e.meters)); edit = null }
                }
            }
        }
    }
    if (odo && car != null) OdometerDialog(vm, car, year) { odo = false }
    if (why && car != null) AlertDialog({ why = false }, title = { Text("Estimate from the SARS table", style = MaterialTheme.typography.titleLarge) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            claim?.let { Raw(tr("{0} business km x R{1} = R{2}", "%,.1f".format(Locale.US, it.business), "%.2f".format(Locale.US, it.rate), "%,.0f".format(Locale.US, it.rand)), style = MaterialTheme.typography.titleMedium); Raw(tr("Counted over {0} of 365 days, from the vehicle's value, all kilometres on the odometer, and who pays for fuel and maintenance.", it.days)) }
            Text("This is the cost of your business travel by the SARS table, not your refund. SARS also accepts actual costs, if you keep the slips. You can only set it off against a travel allowance, and never for more than the allowance. Ask your tax practitioner if you are unsure.")
        }
    }, confirmButton = { TextButton({ why = false }) { Text("Got it") } }, dismissButton = { TextButton({ why = false; vm.open(Screen.VehicleView(car.id)) }) { Text("Vehicle details") } })
    if (share && car != null) AlertDialog({ share = false }, title = { Text("Share the logbook", style = MaterialTheme.typography.titleLarge) }, text = { Text("Check it before you send it to SARS. Private trips are left out.") },
        confirmButton = { TextButton({ share = false; Share.logbook(context, year, rows, car, payer, claim, carSlips, real) }) { Raw("Excel") } }, dismissButton = { Row { TextButton({ share = false }) { Text("Cancel") }; TextButton({ share = false; Share.logbookPdf(context, year, rows, car, payer, claim, real) }) { Raw("PDF") } } })
}

@Composable
fun PlacesScreen(vm: AppViewModel) {
    val places by vm.store.places.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<Place?>(null) }
    Page("Saved places", { vm.back() }) { pad ->
        if (places.isEmpty()) Text("Places you save or correct show up here, and first when you search.", Modifier.padding(pad).padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(Modifier.padding(pad)) {
            items(places.sortedBy { it.name.lowercase() }, key = { it.id }) { p -> Line(Icons.Rounded.Bookmark, p.name, raw = true, tint = MaterialTheme.colorScheme.primary, value = listOf(p.address, p.contact, p.phone).filter { it.isNotBlank() }.joinToString("\u2002·\u2002"), onClick = { edit = p }) }
        }
    }
    edit?.let { p ->
        ModalBottomSheet({ edit = null }, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            var x by remember { mutableStateOf(p) }
            Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 20.dp)) {
                Edit("Name", p.name) { x = x.copy(name = it) }; Edit("Contact person", p.contact) { x = x.copy(contact = it) }
                Edit("Phone", p.phone, type = KeyboardType.Phone) { x = x.copy(phone = it) }; Edit("Email", p.email, type = KeyboardType.Email) { x = x.copy(email = it.trim()) }; Edit("Note", p.note, lines = 4) { x = x.copy(note = it) }
                Row(Modifier.padding(20.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ vm.store.removePlace(p.id); edit = null }, Modifier.weight(1f).height(50.dp)) { Text("Delete") }
                    Button({ vm.store.putPlace(x.copy(name = x.name.ifBlank { p.name })); edit = null }, Modifier.weight(1f).height(50.dp)) { Text("Save") }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(vm: AppViewModel) {
    val context = LocalContext.current; val link = LocalUriHandler.current; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Page("About", { vm.back() }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.padding(20.dp)) { Text("RoutMeShort", style = MaterialTheme.typography.headlineMedium); Raw("Version ${BuildConfig.VERSION_NAME}", color = soft) }
            Row(Modifier.padding(20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.studio_logo), "Houtenhuiz Development Studio logo", Modifier.size(72.dp)); Spacer(Modifier.width(18.dp))
                Column { Text("Developed by"); Text("Houtenhuiz Development Studio", style = MaterialTheme.typography.titleMedium); Text("Bloemfontein, South Africa", color = soft) }
            }
            Line(Icons.Rounded.Email, "info@houtenhuiz.co.za", onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:info@houtenhuiz.co.za"))) } })
            Line(Icons.Rounded.Phone, "+27 72 872 8080", "Call or WhatsApp", onClick = { Share.call(context, "+27728728080") })
            Label("Maps and data")
            Line(Icons.Rounded.Map, "© OpenStreetMap contributors", "Map data, under the ODbL licence", onClick = { link.openUri("https://www.openstreetmap.org/copyright") })
            Line(Icons.Rounded.EditLocationAlt, "Fix the map", "Report a wrong or missing road", onClick = { link.openUri("https://www.openstreetmap.org/fixthemap") })
            Line(Icons.Rounded.Route, "Routing by FOSSGIS and openrouteservice", "OSRM servers of FOSSGIS e.V., and © openrouteservice.org by HeiGIT", onClick = { link.openUri("https://routing.openstreetmap.de/about.html") })
            Line(Icons.Rounded.Search, "Address search by Photon", "Run by komoot", onClick = { link.openUri("https://photon.komoot.io") })
            Line(Icons.Rounded.Thunderstorm, "Weather by Open-Meteo", "Forecast data, CC BY 4.0", onClick = { link.openUri("https://open-meteo.com") })
            Line(Icons.Rounded.Warning, "Official weather warnings", "South African Weather Service", onClick = { link.openUri("https://www.weathersa.co.za") })
            Line(Icons.Rounded.Speed, "Speed limits by Valhalla", "Map data of OpenStreetMap, on a server of FOSSGIS e.V.", onClick = { link.openUri("https://valhalla.openstreetmap.de") })
            Line(Icons.Rounded.Layers, "Map by OpenFreeMap and MapLibre", "© OpenMapTiles", onClick = { link.openUri("https://openfreemap.org") })
            Label("Good to know")
            Text("Follow road signs and the law first. Map data and weather forecasts can be wrong or out of date. Your routes stay on this phone; addresses and coordinates are sent to the services above to find places and plan routes.", Modifier.padding(horizontal = 20.dp), color = soft)
        }
    }
}
