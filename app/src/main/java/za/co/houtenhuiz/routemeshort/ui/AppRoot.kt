package za.co.houtenhuiz.routemeshort.ui

import android.Manifest
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Kind
import za.co.houtenhuiz.routemeshort.data.Locator
import za.co.houtenhuiz.routemeshort.nav.NavSession
import java.time.LocalDate

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    Lang.use(settings.lang)
    val nav by NavSession.state.collectAsStateWithLifecycle()
    var showNav by remember { mutableStateOf(true) }; var leaving by remember { mutableStateOf(false) }
    val active = nav != null
    LaunchedEffect(active) { showNav = true }
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.locate() }
    LaunchedEffect(settings.welcomed) {
        if (!settings.welcomed || vm.stack.any { it is Screen.Setup }) return@LaunchedEffect
        if (Locator.allowed(context)) { vm.locate(); NavSession.resume(context) } else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    AppTheme(settings.theme) {
        Surface(Modifier.fillMaxSize()) {
            val now = nav
            if (!settings.welcomed && now == null) key(settings.lang) { Welcome(vm) }
            else if (now != null && showNav) key(settings.lang) { NavScreen(vm, now) { vm.stack.removeAll { it is Screen.Add || it is Screen.Pin }; showNav = false } }
            else key(settings.lang) {
                Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = {
                    Column {
                        if (now != null) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).clickable { showNav = true }.then(if (vm.stack.size > 1) Modifier.navigationBarsPadding() else Modifier).padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Navigation, null, tint = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.width(14.dp))
                            Text("Back to navigation", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
                        }
                        if (vm.stack.size == 1 && vm.screen != Screen.Setup) Tabs(vm)
                    }
                }) { pad ->
                    Box(Modifier.padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(PaddingValues(bottom = pad.calculateBottomPadding()))) {
                        BackHandler { if (vm.stack.size > 1) vm.back() else if (vm.screen != Screen.Home) vm.tab(Screen.Home) else leaving = true }
                        AnimatedContent(vm.stack.size to vm.screen, label = "screen", transitionSpec = {
                            val deeper = targetState.first > initialState.first
                            if (targetState.first == initialState.first) fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            else (slideInHorizontally(tween(260)) { if (deeper) it / 6 else -it / 6 } + fadeIn(tween(260))) togetherWith fadeOut(tween(140))
                        }) { (_, s) ->
                            when (s) {
                                Screen.Home -> Home(vm)
                                is Screen.TripView -> TripScreen(vm, s.id)
                                is Screen.Add -> AddScreen(vm, s)
                                is Screen.StopView -> StopScreen(vm, s)
                                is Screen.Pin -> PinScreen(vm, s)
                                is Screen.NearbyView -> NearbyScreen(vm, s)
                                Screen.SettingsView -> SettingsScreen(vm)
                                Screen.LogView -> LogScreen(vm)
                                Screen.PlacesView -> PlacesScreen(vm)
                                Screen.About -> AboutScreen(vm)
                                Screen.Vehicles -> VehiclesScreen(vm)
                                Screen.Drivers -> DriversScreen(vm)
                                is Screen.VehicleView -> VehicleScreen(vm, s.id)
                                is Screen.DriverView -> DriverScreen(vm, s.id)
                                Screen.Setup -> SetupScreen(vm)
                                is Screen.Scan -> ScanScreen(vm, s)
                                Screen.Slips -> SlipsScreen(vm)
                                is Screen.SlipView -> SlipScreen(vm, s.id)
                                Screen.Month -> MonthScreen(vm)
                                Screen.Invoices -> InvoicesScreen(vm)
                                is Screen.InvoiceView -> InvoiceScreen(vm, s.id)
                                Screen.BusinessView -> BusinessScreen(vm)
                                is Screen.Checks -> ChecksScreen(vm, s.vehicle)
                                is Screen.CheckView -> CheckScreen(vm, s.id)
                                is Screen.ReportView -> ReportScreen(vm, s)
                            }
                        }
                    }
                }
            }
            vm.message?.let { m -> AlertDialog({ vm.message = null }, text = { Text(m) }, confirmButton = { TextButton({ vm.message = null }) { Text("Got it") } }) }
            if (leaving) {
                val close = { (context as? Activity)?.finish(); Unit }
                if (now == null) AskDialog("Close RoutMeShort?", "Your routes are saved.", "Close", { leaving = false }, close)
                else AlertDialog({ leaving = false }, title = { Text("You're still navigating", style = MaterialTheme.typography.titleLarge) }, text = { Text("Keep the sounds going in the background, or end navigation and close the app?") },
                    confirmButton = { TextButton({ leaving = false; close() }) { Text("Keep going") } }, dismissButton = { Row { TextButton({ leaving = false; NavSession.stop(); close() }) { Text("End and close") }; TextButton({ leaving = false }) { Text("Cancel") } } })
            }
        }
    }
}

@Composable
private fun Tabs(vm: AppViewModel) {
    val c = MaterialTheme.colorScheme
    NavigationBar(containerColor = c.surfaceContainer, tonalElevation = 0.dp) {
        listOf(Triple(Screen.Home, "Routes", Icons.Rounded.Route), Triple(Screen.NearbyView(Kind.FUEL), "Nearby", Icons.Rounded.NearMe), Triple(Screen.LogView, "Logbook", Icons.Rounded.MenuBook), Triple(Screen.SettingsView, "Settings", Icons.Rounded.Settings)).forEach { (s, t, i) ->
            NavigationBarItem(vm.screen::class == s::class, { vm.tab(s) }, { Icon(i, null) }, label = { Text(t, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = c.onPrimary, indicatorColor = c.primary, selectedTextColor = c.primary))
        }
    }
}

/** Route line and stops for the small drawings, thinned out so a long list stays smooth. */
@Composable
private fun shape(vm: AppViewModel, t: Trip): Pair<List<LatLng>, List<LatLng>> {
    val day = t.days().first()
    val line by produceState(emptyList<LatLng>(), t.id, vm.routeVersion, t.optimised) {
        value = withContext(Dispatchers.IO) { vm.store.route(t.id, day)?.takeIf { day in t.optimised && it.ids == vm.routeIds(t, day) }?.legs?.flatMap { it.points }?.let { p -> val k = (p.size / 160).coerceAtLeast(1); p.filterIndexed { i, _ -> i % k == 0 || i == p.size - 1 } } ?: emptyList() }
    }
    return line to t.stopsOn(day).filter { it.active }.map { it.pos }.let { if (line.isEmpty() && t.start != null) listOf(t.start.pos) + it else it }
}

@Composable
private fun Home(vm: AppViewModel) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val log by vm.store.log.collectAsStateWithLifecycle(); val slips by vm.store.slips.all.collectAsStateWithLifecycle(); val set by vm.store.settings.collectAsStateWithLifecycle()
    val today = LocalDate.now().toEpochDay()
    val (next, past) = trips.partition { it.days().last() >= today }
    val c = MaterialTheme.colorScheme
    val first = next.sortedWith(compareBy({ t -> t.stops.isNotEmpty() && t.stops.all { it.closed } }, { it.date })).firstOrNull()
    var create by remember { mutableStateOf(false) }
    LaunchedEffect(vm.startNew) { if (vm.startNew) { vm.startNew = false; create = true } }
    val due = remember(log, slips, set) { vm.store.due() }
    LaunchedEffect(vm.here) { vm.weatherHere() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Raw("RoutMeShort", style = MaterialTheme.typography.headlineMedium)
                        vm.local?.let { l ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon(Weather.sky(l.hour.code)), null, Modifier.size(18.dp), tint = c.primary); Spacer(Modifier.width(7.dp))
                                Raw(listOfNotNull(vm.town, "${Math.round(l.hour.temp)}°", Say.sky(Weather.sky(l.hour.code))).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                            }
                        }
                    }
                    IconButton({ vm.open(Screen.PlacesView) }) { Icon(Icons.Rounded.BookmarkBorder, tr("Saved places")) }
                }
            }
            vm.local?.alarm?.let { a -> item { Notice(Say.ahead(a) + ". " + Say.advice(a.danger), true, Modifier.padding(horizontal = 16.dp), icon(a.danger)) } }
            items(due.take(3), key = { "due" + it.key }) { d -> Notice(tr(d.kind.label) + ", " + d.who + ": " + Say.due(d), d.urgent, Modifier.padding(horizontal = 16.dp), Icons.Rounded.EventRepeat) { vm.open(if (d.kind == DueKind.LICENCE) Screen.DriverView(d.id) else Screen.VehicleView(d.id)) } }
            log.count { it.auto }.let { n -> if (n > 0) item { Notice(if (n == 1) "1 drive was noticed. Was it business or private?" else tr("{0} drives were noticed. Were they business or private?", n), false, Modifier.padding(horizontal = 16.dp), Icons.Rounded.DirectionsCar) { vm.tab(Screen.LogView) } } }
            vm.busy?.let { b -> item { Column(Modifier.padding(24.dp, 6.dp)) { Text(vm.busyText); Spacer(Modifier.height(8.dp)); LinearProgressIndicator({ b }, Modifier.fillMaxWidth()) } } }
            if (first == null) item {
                Empty("Where do you need to be?", "Add every address in any order. You get the shortest way round and a time for each stop.") { Cta("New route", icon = Icons.Rounded.Add) { create = true } }
            } else item(key = first.id) { Hero(vm, first) }
            item {
                for (row in listOf(listOf(Kind.FUEL, Kind.FOOD, Kind.SLEEP), listOf(Kind.FUN, Kind.TRANSIT, Kind.SHOPS))) Row(Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (k in row) Surface({ vm.open(Screen.NearbyView(k)) }, Modifier.weight(1f), shape = RoundedCornerShape(18.dp), color = c.surfaceContainer) {
                        Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { Badge(icon(k)); Spacer(Modifier.height(8.dp)); Text(k.label, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            val rest = next.filter { it.id != first?.id }.sortedBy { it.date }
            if (rest.isNotEmpty()) { item { Label("Coming up") }; items(rest, key = { it.id }) { TripRow(vm, it) } }
            if (past.isNotEmpty()) { item { Label("Earlier") }; items(past.sortedByDescending { it.date }.take(60), key = { it.id }) { TripRow(vm, it) } }
        }
        if (first != null) ExtendedFloatingActionButton({ Text("New route", style = MaterialTheme.typography.titleMedium) }, { Icon(Icons.Rounded.Add, null) }, { create = true }, Modifier.align(Alignment.BottomEnd).padding(18.dp), containerColor = c.primary, contentColor = c.onPrimary, shape = RoundedCornerShape(18.dp))
    }
    if (create) NewRoute(vm) { create = false }
}

fun icon(k: Kind): ImageVector = when (k) {
    Kind.FUEL -> Icons.Rounded.LocalGasStation; Kind.FOOD -> Icons.Rounded.Restaurant; Kind.SHOPS -> Icons.Rounded.ShoppingCart
    Kind.FUN -> Icons.Rounded.Attractions; Kind.TRANSIT -> Icons.Rounded.Train
    Kind.SLEEP -> Icons.Rounded.Hotel; Kind.CASH -> Icons.Rounded.LocalAtm; Kind.HELP -> Icons.Rounded.LocalHospital
}

@Composable
private fun NewRoute(vm: AppViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }; var mode by remember { mutableStateOf(TravelMode.DRIVE) }
    var car by remember { mutableStateOf<String?>(null) }; var who by remember { mutableStateOf<String?>(null) }
    var day by remember { mutableStateOf(vm.suggestedDay()) }; var pick by remember { mutableStateOf(false) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 18.dp)) {
            Text("New route", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(20.dp, 14.dp, 20.dp, 8.dp), label = { Text("Name, such as Monday clients") }, singleLine = true, shape = MaterialTheme.shapes.medium, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(KeyboardCapitalization.Sentences))
            Choice(listOf(TravelMode.DRIVE to "Driving", TravelMode.WALK to "Walking"), mode) { mode = it }
            Line(Icons.Rounded.CalendarMonth, "Date", dateLong(day), onClick = { pick = true })
            WhoAndWhat(vm, mode, car, who, false, onClose, { car = it }, { who = it })
            Cta("Add stops", Modifier.fillMaxWidth().padding(20.dp, 10.dp, 20.dp, 0.dp), Icons.Rounded.Add) { onClose(); vm.createTrip(name.trim(), mode, day, car, who) }
        }
    }
    if (pick) DateDialog(day, { pick = false }) { day = it }
}

@Composable
private fun Hero(vm: AppViewModel, t: Trip) {
    val day = t.days().firstOrNull { d -> t.stopsOn(d).any { it.active && !it.closed } } ?: t.days().first()
    val plan = remember(t) { vm.timeline(t, day) }
    val (line, dots) = shape(vm, t)
    val done = plan.rows.count { it.stop.closed }
    val next = plan.rows.firstOrNull { !it.stop.closed }
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(SignFill).clickable { vm.open(Screen.TripView(t.id)) }) {
        Column(Modifier.padding(22.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Raw(dateLong(day), color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium)
                    Raw(t.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (next != null) { Spacer(Modifier.height(14.dp)); Text(if (done > 0) "Next stop" else "First stop", color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodySmall); Raw("${Fmt.clock(next.arrive)}  ${next.stop.name}", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Spacer(Modifier.width(12.dp))
                RouteArt(line, dots, Color.White, Modifier.size(128.dp, 112.dp), 3.5f, hole = DeepGreen)
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Raw(listOfNotNull(stops(plan.rows.size) + if (done > 0) ", " + tr("{0} done", done) else "", Fmt.km(plan.totalMeters).takeIf { plan.rows.isNotEmpty() }).joinToString("\u2002·\u2002"), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Surface(shape = RoundedCornerShape(14.dp), color = Color.White) { Text(if (t.startedAt[day] != null && next != null) "Continue" else if (t.stops.isEmpty()) "Add stops" else "Open", Modifier.padding(20.dp, 11.dp), color = DeepGreen, style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
}

@Composable
private fun TripRow(vm: AppViewModel, t: Trip) {
    var menu by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    val c = MaterialTheme.colorScheme; val (line, dots) = shape(vm, t)
    Surface({ vm.open(Screen.TripView(t.id)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = MaterialTheme.shapes.large, color = c.surfaceContainer) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).background(c.primaryContainer, RoundedCornerShape(16.dp)), Alignment.Center) {
                if (dots.size + line.size >= 2) RouteArt(line, dots, c.primary, Modifier.size(60.dp), 2.4f) else Icon(if (t.mode == TravelMode.WALK) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.DirectionsCar, null, tint = c.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Raw(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val done = t.stops.count { it.closed }
                Raw(dateLong(t.date), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Raw(stops(t.stops.size) + if (done > 0) ", " + tr("{0} done", done) else "", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    if (t.repeat != null) { Spacer(Modifier.width(8.dp)); Icon(Icons.Rounded.Repeat, tr("Repeats"), Modifier.size(15.dp), tint = c.onSurfaceVariant) }
                }
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, tr("Options for {0}", t.name)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Rename") }, { menu = false; ask = "name" })
                    DropdownMenuItem({ Text("Copy route") }, { menu = false; ask = "copy" })
                    t.startedAt.keys.maxOrNull()?.let { d -> DropdownMenuItem({ Text("Travel report") }, { menu = false; vm.open(Screen.ReportView(t.id, d)) }) }
                    DropdownMenuItem({ Text("Delete") }, { menu = false; ask = "delete" })
                }
            }
        }
    }
    if (ask == "copy") CopySheet(vm, t) { ask = "" }
    if (ask == "name") InputDialog("Rename route", t.name, "Route name", "Save", { ask = "" }) { n -> vm.editTrip(t.id, false) { it.copy(name = n) } }
    if (ask == "delete") AskDialog(tr("Delete {0}?", t.name), "Its stops and times are removed. The logbook is kept.", "Delete", { ask = "" }) {
        if (NavSession.state.value?.tripId == t.id) NavSession.stop()
        vm.store.removeTrip(t.id)
    }
}
