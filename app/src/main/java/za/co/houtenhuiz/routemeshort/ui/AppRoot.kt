package za.co.houtenhuiz.routemeshort.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.Trip
import za.co.houtenhuiz.routemeshort.core.TravelMode
import za.co.houtenhuiz.routemeshort.data.Locator
import za.co.houtenhuiz.routemeshort.nav.NavSession
import java.time.LocalDate

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val nav by NavSession.state.collectAsStateWithLifecycle()
    var showNav by remember { mutableStateOf(true) }
    val active = nav != null
    LaunchedEffect(active) { showNav = true }
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.locate() }
    LaunchedEffect(Unit) {
        if (Locator.allowed(context)) vm.locate() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    AppTheme(settings.theme) {
        Surface(Modifier.fillMaxSize()) {
            val now = nav
            if (now != null && showNav) NavScreen(vm, now) { vm.stack.removeAll { it is Screen.Add || it is Screen.Pin }; showNav = false }
            else Column {
                Box(Modifier.weight(1f)) {
                    BackHandler(vm.stack.size > 1) { vm.back() }
                    key(vm.screen) {
                        when (val s = vm.screen) {
                            Screen.Home -> Home(vm)
                            is Screen.TripView -> TripScreen(vm, s.id)
                            is Screen.Add -> AddScreen(vm, s)
                            is Screen.StopView -> StopScreen(vm, s)
                            is Screen.Pin -> PinScreen(vm, s)
                            Screen.SettingsView -> SettingsScreen(vm)
                            Screen.LogView -> LogScreen(vm)
                            Screen.PlacesView -> PlacesScreen(vm)
                            Screen.About -> AboutScreen(vm)
                        }
                    }
                }
                if (now != null) Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).clickable { showNav = true }.navigationBarsPadding().padding(20.dp, 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Navigation, null, tint = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.width(14.dp))
                    Text("Back to navigation", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
                }
            }
            vm.message?.let { m ->
                AlertDialog({ vm.message = null }, text = { Text(m) }, confirmButton = { TextButton({ vm.message = null }) { Text("Got it") } })
            }
        }
    }
}

@Composable
private fun Home(vm: AppViewModel) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val today = LocalDate.now().toEpochDay()
    val (next, past) = trips.partition { it.days().last() >= today }
    val c = MaterialTheme.colorScheme
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Route Me Short") }, actions = {
                IconButton({ vm.open(Screen.PlacesView) }) { Icon(Icons.Rounded.BookmarkBorder, "Saved places") }
                IconButton({ vm.open(Screen.LogView) }) { Icon(Icons.Rounded.Speed, "Km log") }
                IconButton({ vm.open(Screen.SettingsView) }) { Icon(Icons.Rounded.Settings, "Settings") }
            })
        },
        floatingActionButton = {
            if (trips.isNotEmpty()) ExtendedFloatingActionButton({ Text("New route") }, { Icon(Icons.Rounded.Add, null) }, { vm.createTrip() }, containerColor = c.primary, contentColor = c.onPrimary)
        },
    ) { pad ->
        if (trips.isEmpty()) Column(Modifier.padding(pad).fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(120.dp).background(SignGreen, RoundedCornerShape(26.dp)))
            Spacer(Modifier.height(28.dp))
            Text("Where do you need to be?", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text("Add every address in any order. You get the shortest way round and a time for each stop.", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Button({ vm.createTrip() }, Modifier.height(52.dp)) { Text("Add stops") }
        } else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 96.dp)) {
            items(next.sortedBy { it.date }, key = { it.id }) { TripRow(vm, it) }
            if (past.isNotEmpty()) item { Label("Earlier") }
            items(past.sortedByDescending { it.date }, key = { it.id }) { TripRow(vm, it) }
        }
    }
}

@Composable
private fun TripRow(vm: AppViewModel, t: Trip) {
    var menu by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.TripView(t.id)) }.padding(start = 20.dp, top = 14.dp, bottom = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (t.mode == TravelMode.WALK) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val done = t.stops.count { it.closed }
                Text(dateLong(t.date) + "  ·  " + plural(t.stops.size, "stop") + if (done > 0) ", $done done" else "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${t.name}") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Use again today") }, { menu = false; vm.duplicate(t) })
                    DropdownMenuItem({ Text("Delete") }, { menu = false; ask = true })
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 62.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
    if (ask) AskDialog("Delete ${t.name}?", "Its stops and times are removed. The km log is kept.", "Delete", { ask = false }) {
        if (NavSession.state.value?.tripId == t.id) NavSession.stop()
        vm.store.removeTrip(t.id)
    }
}
