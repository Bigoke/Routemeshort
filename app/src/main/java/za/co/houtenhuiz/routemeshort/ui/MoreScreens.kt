package za.co.houtenhuiz.routemeshort.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun set(f: (Settings) -> Settings) = vm.store.editSettings(f)
    var key by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) vm.message = if (runCatching { context.contentResolver.openOutputStream(u)!!.use { it.write(vm.store.backup().toByteArray()) } }.isSuccess) "Backup saved." else "Couldn't save the backup. Try another folder."
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) vm.message = runCatching { vm.store.restore(context.contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() }) }
            .fold({ "Backup restored with ${plural(it, "route")}." }, { "That file isn't a Route Me Short backup." })
    }
    Page("Settings", { vm.back() }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Label("Planning")
            Line(Icons.Rounded.Home, "Usual start point", s.home?.let { listOf(it.name, it.address).filter { x -> x.isNotBlank() }.joinToString(", ") } ?: "Not set", onClick = { vm.open(Screen.Add(null, Purpose.HOME)) }) {
                if (s.home != null) IconButton({ set { it.copy(home = null) } }) { Icon(Icons.Rounded.Close, "Remove") }
            }
            Line(Icons.Rounded.HourglassBottom, "Visit time for new stops") { Stepper(s.defaultVisit, 5, 0..240, { "$it min" }) { v -> set { it.copy(defaultVisit = v) } } }
            Line(Icons.Rounded.Traffic, "Extra time for traffic", "Added to every drive") { Stepper(s.basePercent, 5, 0..100, { "$it%" }) { v -> set { it.copy(basePercent = v) } } }
            Line(Icons.Rounded.Timelapse, "In weekday peak hours", "06:30 to 08:30 and 16:00 to 18:00") { Stepper(s.peakPercent, 5, 0..200, { "$it%" }) { v -> set { it.copy(peakPercent = v) } } }
            Label("Navigation")
            Toggle(Icons.AutoMirrored.Rounded.VolumeUp, "Sounds", "Chimes before and at each turn", s.sound) { v -> set { it.copy(sound = v) } }
            Toggle(Icons.Rounded.Vibration, "Vibrate", null, s.vibrate) { v -> set { it.copy(vibrate = v) } }
            Toggle(Icons.Rounded.Signpost, "Show street names", null, s.showStreet) { v -> set { it.copy(showStreet = v) } }
            Line(Icons.Rounded.RecordVoiceOver, "Spoken directions", if (s.voice == Voice.AFRIKAANS) "Uses the phone's Afrikaans voice if one is installed" else null)
            Choice(listOf(Voice.OFF to "Off", Voice.ENGLISH to "English", Voice.AFRIKAANS to "Afrikaans"), s.voice) { v -> set { it.copy(voice = v) } }
            Label("Address search")
            Toggle(Icons.Rounded.Public, "Only South Africa", "Includes Lesotho and Eswatini", s.southAfricaOnly) { v -> set { it.copy(southAfricaOnly = v) } }
            Toggle(Icons.Rounded.PhoneAndroid, "Also use the phone's address lookup", "Often better at house numbers. Searches go to the phone's provider, usually Google.", s.phoneLookup) { v -> set { it.copy(phoneLookup = v) } }
            Line(Icons.Rounded.Key, "openrouteservice key", if (s.orsKey.isBlank()) "Optional. Faster planning for long lists." else "Added", onClick = { key = true })
            Label("Appearance")
            Choice(listOf(ThemeMode.SYSTEM to "Phone", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.theme) { v -> set { it.copy(theme = v) } }
            Label("Your data")
            Line(Icons.Rounded.Save, "Save a backup", "Routes, places, km log and settings. Photos aren't included.", onClick = { save.launch("Route Me Short backup.json") })
            Line(Icons.Rounded.Restore, "Restore a backup", onClick = { load.launch(arrayOf("*/*")) })
            Line(Icons.Rounded.Info, "About", "Houtenhuiz Development Studio", onClick = { vm.open(Screen.About) })
        }
    }
    if (key) {
        var t by remember { mutableStateOf(s.orsKey) }; val link = LocalUriHandler.current
        AlertDialog({ key = false }, title = { Text("openrouteservice key", style = MaterialTheme.typography.titleLarge) }, text = {
            Column {
                Text("The app works without a key. A free key from HeiGIT makes planning faster for long lists.")
                TextButton({ link.openUri("https://account.heigit.org/") }) { Text("Get a free key") }
                OutlinedTextField(t, { t = it.trim() }, label = { Text("Key") }, singleLine = true)
            }
        }, confirmButton = { TextButton({ set { it.copy(orsKey = t) }; key = false }) { Text("Save") } }, dismissButton = { TextButton({ key = false }) { Text("Cancel") } })
    }
}

@Composable
fun LogScreen(vm: AppViewModel) {
    val log by vm.store.log.collectAsStateWithLifecycle()
    val context = LocalContext.current; val z = ZoneId.systemDefault()
    val month = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH); val at = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    var drop by remember { mutableStateOf<LogEntry?>(null) }
    fun km(m: Double) = "%.1f km".format(Locale.US, m / 1000)
    Page("Km log", { vm.back() }, actions = { if (log.isNotEmpty()) IconButton({ Share.csv(context, log) }) { Icon(Icons.Rounded.Share, "Share as CSV") } }) { pad ->
        if (log.isEmpty()) Text("Each drive between stops is added here as you navigate.", Modifier.padding(pad).padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            log.sortedByDescending { it.startedAt }.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(z).format(month) }.forEach { (m, l) ->
                item { Label("$m: ${km(l.filter { !it.walking }.sumOf { it.meters })} driven") }
                items(l, key = { it.id }) { e ->
                    Line(if (e.walking) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.DirectionsCar, "${e.from} to ${e.to}", Instant.ofEpochMilli(e.startedAt).atZone(z).format(at), onClick = { drop = e }) { Text(km(e.meters), style = TimeStyle) }
                }
            }
        }
    }
    drop?.let { e -> AskDialog("Remove this drive?", "${e.from} to ${e.to}, ${km(e.meters)}", "Remove", { drop = null }) { vm.store.removeLog(e.id) } }
}

@Composable
fun PlacesScreen(vm: AppViewModel) {
    val places by vm.store.places.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<Place?>(null) }
    Page("Saved places", { vm.back() }) { pad ->
        if (places.isEmpty()) Text("Places you save or correct show up here, and first when you search.", Modifier.padding(pad).padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(Modifier.padding(pad)) {
            items(places.sortedBy { it.name.lowercase() }, key = { it.id }) { p -> Line(Icons.Rounded.Bookmark, p.name, listOf(p.address, p.contact, p.phone).filter { it.isNotBlank() }.joinToString("  ·  "), onClick = { edit = p }) }
        }
    }
    edit?.let { p ->
        ModalBottomSheet({ edit = null }, sheetState = rememberModalBottomSheetState(true)) {
            var x by remember { mutableStateOf(p) }
            Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 20.dp)) {
                Edit("Name", p.name) { x = x.copy(name = it) }; Edit("Contact person", p.contact) { x = x.copy(contact = it) }
                Edit("Phone", p.phone, type = KeyboardType.Phone) { x = x.copy(phone = it) }; Edit("Note", p.note, lines = 4) { x = x.copy(note = it) }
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
            Column(Modifier.padding(20.dp)) { Text("Route Me Short", style = MaterialTheme.typography.headlineMedium); Text("Version ${BuildConfig.VERSION_NAME}", color = soft) }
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
            Line(Icons.Rounded.Layers, "Map by OpenFreeMap and MapLibre", "© OpenMapTiles", onClick = { link.openUri("https://openfreemap.org") })
            Label("Good to know")
            Text("Follow road signs and the law first. Map data can be wrong or out of date. Your routes stay on this phone; addresses and coordinates are sent to the services above to find places and plan routes.", Modifier.padding(horizontal = 20.dp), color = soft)
        }
    }
}
