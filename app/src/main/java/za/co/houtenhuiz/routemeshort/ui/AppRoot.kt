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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AccountCircle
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
                                Screen.Explore -> ExploreScreen(vm)
                                Screen.ScenicList -> ScenicListScreen(vm)
                                is Screen.ScenicView -> ScenicViewScreen(vm, s.id)
                                Screen.WineDay -> WineDayScreen(vm)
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
            vm.undo?.let { u ->
                LaunchedEffect(u) { kotlinx.coroutines.delay(if (u.action != null) 7000 else 5000); if (vm.undo === u) vm.undo = null }
                Box(Modifier.fillMaxSize().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = if (vm.stack.size > 1) 96.dp else 92.dp), Alignment.BottomCenter) {
                    Snackbar(action = u.action?.let { a -> { TextButton({ u.run(); vm.undo = null }) { Text(a, color = MaterialTheme.colorScheme.inversePrimary) } } },
                        dismissAction = { IconButton({ vm.undo = null }) { Icon(Icons.Rounded.Close, tr("Close"), tint = MaterialTheme.colorScheme.inverseOnSurface) } }, shape = RoundedCornerShape(16.dp)) { Raw(u.text) }
                }
            }
            if (leaving) {
                val close = { (context as? Activity)?.finish(); Unit }
                if (now == null) AskDialog("Close RoutMeShort?", "Your routes are saved.", "Close", { leaving = false }, close)
                else AlertDialog({ leaving = false }, title = { Text("You're still navigating", style = MaterialTheme.typography.titleLarge) }, text = { Text("Keep the sounds going in the background, or end navigation and close the app?") },
                    confirmButton = { TextButton({ leaving = false; close() }) { Text("Keep going") } }, dismissButton = { Row { TextButton({ leaving = false; NavSession.stop(); close() }) { Text("End and close") }; TextButton({ leaving = false }) { Text("Cancel") } } })
            }
        }
    }
}

private class Tab(val screen: Screen, val label: String, val on: ImageVector, val off: ImageVector, val also: (Screen) -> Boolean = { false })
private val tabs = listOf(
    Tab(Screen.Home, "Plan", Icons.Rounded.Route, Icons.Outlined.Route),
    Tab(Screen.Explore, "Explore", Icons.Rounded.Explore, Icons.Outlined.Explore, { it is Screen.NearbyView }),
    Tab(Screen.LogView, "Records", Icons.Rounded.Assessment, Icons.Outlined.Assessment),
    Tab(Screen.SettingsView, "You", Icons.Rounded.AccountCircle, Icons.Outlined.AccountCircle),
)

@Composable
private fun Tabs(vm: AppViewModel) {
    val c = MaterialTheme.colorScheme
    Column {
        HorizontalDivider(color = c.outlineVariant)
        NavigationBar(containerColor = c.surfaceContainer, tonalElevation = 0.dp) {
            tabs.forEach { t ->
                val on = vm.screen::class == t.screen::class || t.also(vm.screen)
                NavigationBarItem(on, { vm.tab(t.screen) }, { Icon(if (on) t.on else t.off, null) }, label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = c.primary, indicatorColor = c.primaryContainer, selectedTextColor = c.primary, unselectedIconColor = c.onSurfaceVariant, unselectedTextColor = c.onSurfaceVariant))
            }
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
    return line to t.stopsOn(day).filter { it.active }.map { it.pos }.let { t.startOn(day).let { s -> if (line.isEmpty() && s != null) listOf(s.pos) + it else it } }
}

@Composable
private fun Home(vm: AppViewModel) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val log by vm.store.log.collectAsStateWithLifecycle(); val slips by vm.store.slips.all.collectAsStateWithLifecycle(); val set by vm.store.settings.collectAsStateWithLifecycle()
    val today = LocalDate.now().toEpochDay()
    val (next, past) = trips.partition { it.days().last() >= today }
    val c = MaterialTheme.colorScheme
    val first = next.sortedWith(compareBy({ t -> t.stops.isNotEmpty() && t.stops.all { it.closed } }, { t -> t.paused.isNotEmpty() && t.stops.any { !it.closed } }, { it.date })).firstOrNull()
    var create by remember { mutableStateOf(false) }; var all by remember { mutableStateOf(false) }
    LaunchedEffect(vm.startNew) { if (vm.startNew) { vm.startNew = false; create = true } }
    val due = remember(log, slips, set) { vm.store.due() }
    LaunchedEffect(vm.here) { vm.weatherHere() }
    val noticed = log.count { it.auto }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 18.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Greeting(vm, set) }
        vm.local?.alarm?.let { a -> item { Notice(Say.ahead(a) + ". " + Say.advice(a.danger), true, Modifier.padding(horizontal = 16.dp), icon(a.danger)) } }
        vm.busy?.let { b -> item { Column(Modifier.padding(24.dp, 6.dp)) { Text(vm.busyText); Spacer(Modifier.height(8.dp)); LinearProgressIndicator({ b }, Modifier.fillMaxWidth()) } } }
        if (first == null) item { FirstRoute() } else item(key = first.id) { Hero(vm, first) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Quick("New route", Icons.Rounded.AddRoad, Modifier.weight(1f), main = true) { create = true }
                Quick("Scan a ticket", Icons.Rounded.DocumentScanner, Modifier.weight(1f)) { vm.open(Screen.Scan()) }
                Quick("Nearby", Icons.Rounded.NearMe, Modifier.weight(1f)) { vm.tab(Screen.Explore) }
            }
        }
        if (due.isNotEmpty() || noticed > 0) {
            item { Label("For your attention", Modifier.padding(top = 4.dp)) }
            items(due.take(3), key = { "due" + it.key }) { d -> Notice(tr(d.kind.label) + ", " + d.who + ": " + Say.due(d), d.urgent, Modifier.padding(horizontal = 16.dp), Icons.Rounded.EventRepeat) { vm.open(if (d.kind == DueKind.LICENCE) Screen.DriverView(d.id) else Screen.VehicleView(d.id)) } }
            if (noticed > 0) item { Notice(if (noticed == 1) "1 drive was noticed. Was it business or private?" else tr("{0} drives were noticed. Were they business or private?", noticed), false, Modifier.padding(horizontal = 16.dp), Icons.Rounded.DirectionsCar) { vm.tab(Screen.LogView) } }
        }
        val rest = next.filter { it.id != first?.id }.sortedBy { it.date }
        if (rest.isNotEmpty()) { item { Label("Coming up", Modifier.padding(top = 4.dp)) }; items(rest, key = { it.id }) { TripRow(vm, it) } }
        if (past.isNotEmpty()) {
            val old = past.sortedByDescending { it.date }
            item { Label("Earlier", Modifier.padding(top = 4.dp)) }
            items(if (all) old.take(60) else old.take(4), key = { it.id }) { TripRow(vm, it) }
            if (old.size > 4 && !all) item { TextButton({ all = true }, Modifier.padding(horizontal = 12.dp)) { Raw(tr("Show all {0}", minOf(old.size, 60))) } }
        }
    }
    if (create) NewRoute(vm) { create = false }
}

/** The day's greeting with the date and weather, the first thing on the Plan tab. */
@Composable
private fun Greeting(vm: AppViewModel, set: za.co.houtenhuiz.routemeshort.data.Settings) {
    val c = MaterialTheme.colorScheme
    val hour = java.time.LocalTime.now().hour
    val hello = when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }
    val name = set.me?.name?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Raw(dateLong(LocalDate.now().toEpochDay()), style = MaterialTheme.typography.labelLarge, color = c.primary)
            Raw(if (name != null) tr(hello) + ", " + name else tr(hello), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            vm.local?.let { l ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(icon(Weather.sky(l.hour.code)), null, Modifier.size(17.dp), tint = c.onSurfaceVariant); Spacer(Modifier.width(6.dp))
                    Raw(listOfNotNull(vm.town, "${Math.round(l.hour.temp)}°", Say.sky(Weather.sky(l.hour.code))).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
        }
        Surface({ vm.open(Screen.PlacesView) }, shape = CircleShape, color = c.surfaceContainer, border = Hairline()) { Box(Modifier.size(46.dp), Alignment.Center) { Icon(Icons.Rounded.BookmarkBorder, tr("Saved places"), tint = c.onSurface) } }
    }
}

/** A big button on the Plan tab. */
@Composable
private fun Quick(label: String, icon: ImageVector, modifier: Modifier, main: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick, modifier.height(92.dp), shape = RoundedCornerShape(20.dp), color = if (main) c.primary else c.surfaceContainer, border = if (main) null else Hairline()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(34.dp).background(if (main) Color.White.copy(alpha = 0.18f) else c.primaryContainer, RoundedCornerShape(11.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = if (main) c.onPrimary else c.primary) }
            Text(label, style = MaterialTheme.typography.titleSmall, color = if (main) c.onPrimary else c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Shown on the Plan tab before there is any route. */
@Composable
private fun FirstRoute() {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(SignFill).padding(22.dp)) {
        RouteArt(sampleLine, sampleDots, Color.White, Modifier.fillMaxWidth().height(96.dp), 4f, hole = DeepGreen)
        Spacer(Modifier.height(18.dp))
        Text("Where do you need to be?", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text("Add every address in any order. You get the shortest way round and a time for each stop.", color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium)
    }
}

fun icon(k: Kind): ImageVector = when (k) {
    Kind.FUEL -> Icons.Rounded.LocalGasStation; Kind.FOOD -> Icons.Rounded.Restaurant; Kind.SHOPS -> Icons.Rounded.ShoppingCart
    Kind.FUN -> Icons.Rounded.Attractions; Kind.TRANSIT -> Icons.Rounded.Train
    Kind.SLEEP -> Icons.Rounded.Hotel; Kind.CASH -> Icons.Rounded.LocalAtm; Kind.HELP -> Icons.Rounded.LocalHospital; Kind.WINE -> Icons.Rounded.WineBar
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
    SwipeAway(vm, t, RoundedCornerShape(26.dp)) {
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(SignFill).clickable { vm.open(Screen.TripView(t.id)) }) {
        Column(Modifier.padding(22.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Raw(if (day in t.paused) dateLong(day) + "\u2002·\u2002" + tr("Paused") else dateLong(day), color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodyMedium)
                    Raw(t.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (next != null) { Spacer(Modifier.height(14.dp)); Text(if (done > 0) "Next stop" else "First stop", color = Color(0xFFBFE6D6), style = MaterialTheme.typography.bodySmall); Raw("${Fmt.clock(next.arrive)}  ${next.stop.name}", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Spacer(Modifier.width(12.dp))
                RouteArt(line, dots, Color.White, Modifier.size(128.dp, 112.dp), 3.5f, hole = DeepGreen)
            }
            if (plan.rows.isNotEmpty()) { Spacer(Modifier.height(16.dp)); LinearProgressIndicator({ done / plan.rows.size.toFloat() }, Modifier.fillMaxWidth().height(6.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.22f), gapSize = 0.dp, drawStopIndicator = {}) }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Raw(listOfNotNull(stops(plan.rows.size) + if (done > 0) ", " + tr("{0} done", done) else "", Fmt.km(plan.totalMeters).takeIf { plan.rows.isNotEmpty() }).joinToString("\u2002·\u2002"), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Surface(shape = RoundedCornerShape(14.dp), color = Color.White) { Text(if (t.startedAt[day] != null && next != null) "Continue" else if (t.stops.isEmpty()) "Add stops" else "Open", Modifier.padding(20.dp, 11.dp), color = DeepGreen, style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
    }
}

/** Swipe a route card to the left to delete it; Undo brings it back. */
@Composable
private fun SwipeAway(vm: AppViewModel, t: Trip, round: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { v -> if (v == SwipeToDismissBoxValue.EndToStart) { vm.deleteTrip(t.id); true } else false }, positionalThreshold = { it * 0.4f })
    SwipeToDismissBox(swipe, enableDismissFromStartToEnd = false, backgroundContent = {
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp).clip(round).background(c.error).padding(horizontal = 24.dp), Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Delete", color = c.onError, style = MaterialTheme.typography.titleSmall); Spacer(Modifier.width(8.dp)); Icon(Icons.Rounded.Delete, null, tint = c.onError) }
        }
    }) { content() }
}

@Composable
private fun TripRow(vm: AppViewModel, t: Trip) {
    var menu by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    val c = MaterialTheme.colorScheme; val (line, dots) = shape(vm, t)
    SwipeAway(vm, t) {
    Surface({ vm.open(Screen.TripView(t.id)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = MaterialTheme.shapes.large, color = c.surfaceContainer, border = Hairline()) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).background(c.primaryContainer, RoundedCornerShape(16.dp)), Alignment.Center) {
                if (dots.size + line.size >= 2) RouteArt(line, dots, c.primary, Modifier.size(60.dp), 2.4f) else Icon(if (t.mode == TravelMode.WALK) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.DirectionsCar, null, tint = c.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Raw(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val done = t.stops.count { it.closed }
                Raw(dateLong(t.date) + if (t.paused.isNotEmpty() && t.stops.any { !it.closed }) "\u2002·\u2002" + tr("Paused") else "", style = MaterialTheme.typography.bodyMedium, color = if (t.paused.isNotEmpty() && t.stops.any { !it.closed }) c.tertiary else c.onSurfaceVariant)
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
                    DropdownMenuItem({ Text("Delete") }, { menu = false; vm.deleteTrip(t.id) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                }
            }
        }
    }
    }
    if (ask == "copy") CopySheet(vm, t) { ask = "" }
    if (ask == "name") InputDialog("Rename route", t.name, "Route name", "Save", { ask = "" }) { n -> vm.editTrip(t.id, false) { it.copy(name = n) } }
}
