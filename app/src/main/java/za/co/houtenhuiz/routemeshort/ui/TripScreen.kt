package za.co.houtenhuiz.routemeshort.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Locator
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.sys.OfflineMaps

@Composable
fun TripScreen(vm: AppViewModel, id: String) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val nav by NavSession.state.collectAsStateWithLifecycle()
    val trip = trips.firstOrNull { it.id == id }
    if (trip == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val days = trip.days()
    var picked by remember { mutableStateOf<Long?>(null) }
    val day = picked?.takeIf { it in days } ?: days.firstOrNull { d -> trip.stopsOn(d).any { !it.closed } } ?: days.first()
    var setup by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var reset by remember { mutableStateOf(false) }; var rename by remember { mutableStateOf(false) }; var copy by remember { mutableStateOf(false) }; var pause by remember { mutableStateOf(false) }; var battery by remember { mutableStateOf(false) }; var split by remember { mutableStateOf(false) }; var check by remember { mutableStateOf(false) }

    // Recalculate every half minute while the trip is under way
    var tick by remember { mutableIntStateOf(0) }
    var end by remember { mutableStateOf(false) }; var remove by remember { mutableStateOf(false) }
    val underway = trip.startedAt[day] != null
    LaunchedEffect(underway) { while (underway) { delay(30_000); tick++ } }
    val plan = remember(trip, day, settings, tick, nav?.arriveAt?.div(30_000)) {
        val live = nav?.takeIf { it.tripId == id && it.day == day && !it.arrived }?.arriveAt?.let { (it - System.currentTimeMillis()) / 1000.0 }
        vm.timeline(trip, day, live)
    }
    val stops = trip.stopsOn(day)
    val open = stops.filter { it.active && !it.closed }
    val left = stops.filter { it.leftOut || it.skipped }
    val ready = day in trip.optimised
    val ids = vm.routeIds(trip, day)
    val line by produceState(emptyList<LatLng>(), vm.routeVersion, ids, trip.startOn(day)?.pos, trip.endPos()) {
        value = withContext(Dispatchers.IO) { vm.store.route(id, day)?.takeIf { it.ids == ids && ready }?.legs?.flatMap { it.points } ?: emptyList() }
    }
    val dark = LocalDark.current
    val markers = remember(trip, day, dark) {
        val green = if (dark) AColor.rgb(92, 201, 160) else SignGreen.toArgb()
        val onGreen = if (dark) AColor.rgb(0, 48, 31) else AColor.WHITE
        buildList {
            stops.filter { it.active }.forEachIndexed { i, s ->
                add(Marker(s.id, "${i + 1}", s.pos, if (s.closed) AColor.GRAY else if (s.approx) Doubt.toArgb() else green, if (s.closed || s.approx) AColor.WHITE else onGreen))
            }
            trip.endPos()?.let { if (trip.endMode == EndMode.PLACE) add(Marker(END, "E", it, AColor.DKGRAY)) }
            trip.start?.let { add(Marker(START, "S", it.pos, AColor.DKGRAY)) }
        }
    }

    val back = underway && day == java.time.LocalDate.now().toEpochDay() && trip.headingBack(day)
    val start = { if (open.isNotEmpty() || back) NavSession.start(context, id, day) }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Locator.allowed(context)) start() else vm.message = "Navigation needs your precise location. Allow it in the phone's app settings."
    }
    fun launch() {
        val want = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) want += Manifest.permission.POST_NOTIFICATIONS
        if (want.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) start() else permit.launch(want.toTypedArray())
    }
    fun go() { val v = settings.car(trip); if (settings.checkFirst && v != null && !vm.checkedToday(v.id)) check = true else if (!KeepAlive.on(context) && !settings.askedBattery) battery = true else launch() }

    val sky by produceState<AppViewModel.Sky?>(null, trip.id, day, ready, settings.weather, vm.routeVersion, plan.rows.map { it.stop.id to (it.arrive / 1800).toInt() }) { value = vm.weatherFor(trip, day, plan) }
    var offline by remember { mutableStateOf<Float?>(null) }
    val sheetState = rememberBottomSheetScaffoldState()
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val full = maxHeight; val peek = full * 0.58f; val bar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            BottomSheetScaffold(
                scaffoldState = sheetState, sheetPeekHeight = peek, sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), sheetContainerColor = c.surfaceContainer, sheetShadowElevation = 14.dp,
                sheetDragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(38.dp, 5.dp).background(c.outlineVariant, CircleShape)) }, containerColor = c.surface,
                sheetContent = {
                    Column(Modifier.heightIn(max = full - bar - 8.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { menu = false; rename = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Raw(trip.name, Modifier.weight(1f, false), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Rounded.Edit, tr("Rename route"), Modifier.padding(start = 10.dp).size(18.dp), tint = c.onSurfaceVariant)
                            }
                            IconButton({ setup = true }) { Icon(Icons.Rounded.Tune, tr("Route settings")) }
                        }
                        if (days.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(18.dp, 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            days.forEach { d -> FilterChip(d == day, { picked = d }, { Raw(date(d)) }) }
                        }
                        if (plan.rows.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(22.dp, 8.dp, 22.dp, 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            val about = if (plan.estimated) "~" else ""
                            Figure("${plan.rows.size}", if (plan.rows.size == 1) "stop" else "stops"); Figure(about + Fmt.km(plan.totalMeters), "distance")
                            Figure(about + Fmt.duration(plan.totalDrive), if (trip.mode == TravelMode.WALK) "walking" else "driving")
                            if (trip.mode == TravelMode.DRIVE) settings.car(trip)?.cost(plan.totalMeters)?.let { Figure("R" + Math.round(it), "fuel") }
                            Figure(Fmt.clock(plan.finish), "finish")
                        }
                        HorizontalDivider(color = c.outlineVariant)
                        Stops(vm, trip, day, plan, left, ready, sky, Modifier.weight(1f, false)) { setup = true }
                    }
                },
            ) {
                Box(Modifier.fillMaxSize()) {
                    MapPane(
                        Modifier.fillMaxSize(), markers, line, vm.here, fit = Triple(markers.map { it.id to it.pos }.toSet(), line.size > 1, vm.here == null && markers.isEmpty()), topCover = bar + 44.dp, bottomCover = peek, padding = 30,
                        onTap = { if (it != START && it != END) vm.open(Screen.StopView(id, it)) }, onLongPress = { p -> vm.dropPin(id, p) },
                    )
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp, 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Round(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) { vm.back() }
                        Box {
                            Round(Icons.Rounded.MoreVert, tr("More")) { menu = true }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Nearby places") }, { menu = false; vm.open(Screen.NearbyView(za.co.houtenhuiz.routemeshort.data.Kind.FUEL)) })
                                DropdownMenuItem({ Text("Share trip sheet (PDF)") }, { menu = false; Share.pdf(context, trip, day, plan) }, enabled = plan.rows.isNotEmpty())
                                DropdownMenuItem({ Text("Optimise again") }, { menu = false; vm.optimise(id, day) }, enabled = open.isNotEmpty())
                                DropdownMenuItem({ Text("Save map for offline use") }, { menu = false; offline = 0f; OfflineMaps.save(context, trip.name, line.ifEmpty { markers.map { it.pos } }, dark, { offline = it }) { ok -> offline = null; vm.message = if (ok) "The map for this route is saved. It works without signal." else "Couldn't save the map. Check your connection and try again." } }, enabled = markers.isNotEmpty() && offline == null)
                                if (trip.mode == TravelMode.DRIVE) DropdownMenuItem({ Text("Split between vehicles") }, { menu = false; split = true }, enabled = open.size > 1)
                                settings.car(trip)?.let { v -> DropdownMenuItem({ Text("Vehicle check") }, { menu = false; vm.open(Screen.Checks(v.id)) }) }
                                if (underway && trip.stopsOn(day).any { !it.closed && it.arrivedAt == null }) DropdownMenuItem({ Text("Pause or stop") }, { menu = false; pause = true })
                                DropdownMenuItem({ Text("Copy route") }, { menu = false; copy = true })
                                DropdownMenuItem({ Text("Export as scenic route") }, { menu = false
                                    val text = za.co.houtenhuiz.routemeshort.data.ScenicJson.export(trip, wine = trip.stops.size > 1 && trip.name.contains(Regex("(?i)wine|wyn")))
                                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("RoutMeShort scenic route", text))
                                    runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_SUBJECT, trip.name).putExtra(android.content.Intent.EXTRA_TEXT, text), null)) }
                                    vm.message = "Copied. Paste it into the routes list in routes/scenic.json on GitHub, then fill in the about and season lines."
                                })
                                if (underway) DropdownMenuItem({ Text("Travel report") }, { menu = false; vm.open(Screen.ReportView(id, day)) })
                                DropdownMenuItem({ Text("Delete route", color = c.error) }, { menu = false; remove = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = c.error) })
                                if (back) DropdownMenuItem({ Text("Navigate to the end point") }, { menu = false; go() })
                                if (underway) DropdownMenuItem({ Text("Clear progress") }, { menu = false; reset = true })
                            }
                        }
                    }
                    offline?.let { o -> Surface(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp), RoundedCornerShape(14.dp), c.surfaceContainer, shadowElevation = 6.dp) { Raw(tr("Saving map {0}%", (o * 100).toInt()), Modifier.padding(16.dp, 10.dp), style = MaterialTheme.typography.titleSmall) } }
                }
            }
        }
        Surface(color = c.surfaceContainer, shadowElevation = 14.dp) {
            Column(Modifier.navigationBarsPadding().padding(16.dp, 12.dp)) {
                if (vm.busy != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(vm.busyText, style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(8.dp)); LinearProgressIndicator({ vm.busy ?: 0f }, Modifier.fillMaxWidth()) }
                    TextButton({ vm.cancelWork() }) { Text("Cancel") }
                } else {
                if (underway && open.isNotEmpty()) {
                    // One tap to put the route on hold, do another trip in between, or finish it
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Quick("Pause", Icons.Rounded.Pause, Modifier.weight(1f)) { vm.pauseTrip(id, day) }
                        Quick("Another trip", Icons.Rounded.AddRoad, Modifier.weight(1f)) { vm.pauseTrip(id, day, another = true) }
                        Quick("End trip", Icons.Rounded.StopCircle, Modifier.weight(1f), c.error) { end = true }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cta("Add stops", Modifier.weight(1f), Icons.Rounded.Add, soft = open.isNotEmpty() || underway) { vm.open(Screen.Add(id, Purpose.STOP)) }
                    if (open.isNotEmpty()) {
                        if (ready) Cta(if (underway) "Continue" else "Start", Modifier.weight(1f), Icons.Rounded.Navigation) { go() }
                        else Cta("Optimise", Modifier.weight(1f), Icons.Rounded.Route) { vm.optimise(id, day) }
                    } else if (underway) Cta("Report", Modifier.weight(1f), Icons.Rounded.Assessment) { vm.open(Screen.ReportView(id, day)) }
                }
                }
            }
        }
    }
    if (split) SplitSheet(vm, trip, day) { split = false }
    if (check) settings.car(trip)?.let { v -> AlertDialog({ check = false }, title = { Text("Check the vehicle first?", style = MaterialTheme.typography.titleLarge) }, text = { Raw(tr("{0} has not been checked today.", v.title)) }, confirmButton = { TextButton({ check = false; vm.newCheck(v.id, settings.driver(trip)?.id) }) { Text("Check it now") } }, dismissButton = { TextButton({ check = false; launch() }) { Text("Drive without") } }) }
    if (pause) PauseSheet(vm, id, day, { pause = false })
    if (end) { val left = trip.stopsOn(day).count { !it.closed && it.arrivedAt == null }
        AskDialog("End the trip?", if (left > 0) tr("{0} open stops will be marked as skipped. You can put them back later.", left) else "Navigation stops and the report opens.", "End", { end = false }) { vm.endDay(id, day) } }
    if (remove) AskDialog(tr("Delete {0}?", trip.name), "Its stops and times are removed. The logbook is kept.", "Delete", { remove = false }) { vm.deleteTrip(id) }
    if (battery) KeepAliveDialog(vm, { battery = false }) { battery = false; launch() }
    if (copy) CopySheet(vm, trip) { copy = false }
    if (setup) SetupSheet(vm, trip) { setup = false }
    if (rename) InputDialog("Rename route", trip.name, "Route name", "Save", { rename = false }) { n -> vm.editTrip(id, false) { it.copy(name = n) } }
    if (reset) AskDialog("Clear progress?", "Arrival and departure times for this route are removed, so you can start it again.", "Clear", { reset = false }) { vm.resetProgress(id) }
}

@Composable
private fun Round(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Surface(onClick, shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 5.dp) { Icon(icon, label, Modifier.padding(12.dp)) }

@Composable
private fun Figure(v: String, l: String) = Column {
    Raw(v, style = TimeStyle.copy(fontSize = 19.sp)); Text(l, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Stops(vm: AppViewModel, trip: Trip, day: Long, plan: DayTimeline, left: List<Stop>, ready: Boolean, sky: AppViewModel.Sky?, modifier: Modifier, onSetup: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var order by remember { mutableStateOf(plan.rows.map { it.stop.id }) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(plan) { if (!dragging) order = plan.rows.map { it.stop.id } }
    val rows = plan.rows.associateBy { it.stop.id }
    val list = rememberLazyListState(); val haptic = LocalHapticFeedback.current
    val drag = rememberReorderableLazyListState(list) { from, to ->
        val a = order.indexOf(from.key); val b = order.indexOf(to.key)
        if (a >= 0 && b >= 0 && rows[order[b]]?.stop?.let { it.closed || it.arrivedAt != null } != true) {
            order = order.toMutableList().apply { add(b, removeAt(a)) }; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LazyColumn(modifier.fillMaxWidth(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (plan.rows.isNotEmpty() && !ready) item { Notice("The order isn't optimised yet, so these times are rough.", true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
        val set = vm.store.settings.value; val car = set.car(trip); val kg = plan.rows.sumOf { it.stop.load }; val n = plan.rows.sumOf { it.stop.parcels.size }
        if (car != null && !car.room.fits(kg, n)) item { Notice(tr("Too much for {0}:", car.title) + " " + listOfNotNull(tr("{0} of {1} kg", num(kg), num(car.room.kg)).takeIf { car.room.kg > 0 && kg > car.room.kg }, tr("{0} of {1} parcels", n, car.room.parcels).takeIf { car.room.parcels > 0 && n > car.room.parcels }).joinToString(", ") + ". " + tr("Split the route from the menu, or choose a bigger vehicle."), true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), Icons.Rounded.Scale) }
        sky?.alarms?.take(3)?.forEach { a -> item(key = "alarm-${a.danger}") { Notice(Say.alarm(a) + " " + Say.advice(a.danger), true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), icon(a.danger)) } }
        item {
            Row(Modifier.fillMaxWidth().clickable(onClick = onSetup).padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(34.dp).spine(c.primary, up = false, down = plan.rows.isNotEmpty()), Alignment.Center) { Icon(Icons.Rounded.TripOrigin, null, Modifier.size(22.dp).background(c.surfaceContainer, CircleShape), tint = c.primary) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Raw(trip.startOn(day)?.name ?: tr("Start from my location"), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Raw(tr("Leave {0}", dateLong(day).replaceFirstChar { it.lowercase() }), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Raw(Fmt.clock(plan.start), style = TimeStyle)
            }
        }
        itemsIndexed(order.filter { it in rows }, key = { _, k -> k }) { i, k ->
            val r = rows.getValue(k)
            ReorderableItem(drag, k) { up ->
                Surface(color = if (up) c.surfaceContainerHigh else c.surfaceContainer, shadowElevation = if (up) 8.dp else 0.dp) {
                    StopRow(i + 1, r, sky?.at?.get(k), i < order.size - 1 || plan.endArrive != null, { vm.open(Screen.StopView(trip.id, k)) }) {
                        if (!r.stop.closed && r.stop.arrivedAt == null) Icon(
                            Icons.Rounded.DragHandle, tr("Move {0}", r.stop.name),
                            Modifier.draggableHandle(
                                onDragStarted = { dragging = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragStopped = { dragging = false; vm.reorder(trip.id, day, order) },
                            ).padding(10.dp), tint = c.outline,
                        )
                    }
                }
            }
        }
        plan.endArrive?.let { e ->
            item {
                Row(Modifier.fillMaxWidth().clickable(onClick = onSetup).padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(34.dp).spine(c.primary, up = true, down = false), Alignment.Center) { Icon(Icons.Rounded.SportsScore, null, Modifier.background(c.surfaceContainer, CircleShape), tint = c.primary) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Raw("${Fmt.duration(plan.endDrive)}\u2002·\u2002${Fmt.km(plan.endMeters)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Raw(if (trip.endMode == EndMode.RETURN) tr("Back at {0}", trip.start?.name ?: tr("start")) else trip.end?.name ?: tr("End point"), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Raw(Fmt.clock(e), style = TimeStyle)
                }
            }
        }
        if (left.isNotEmpty()) {
            item { Label("Not visited") }
            itemsIndexed(left, key = { _, s -> "left-" + s.id }) { _, s ->
                Line(Icons.Rounded.RemoveCircleOutline, s.name, if (s.skipped) "Skipped" else "Optional, didn't fit the day", raw = true, onClick = { vm.open(Screen.StopView(trip.id, s.id)) })
            }
        }
        if (plan.rows.isEmpty() && left.isEmpty()) item { Text("Add the places you need to visit, in any order.", Modifier.padding(20.dp), color = c.onSurfaceVariant) }
    }
}

/** The line that joins the stops, like the line on a strip map. */
private fun Modifier.spine(color: Color, up: Boolean, down: Boolean) = drawBehind {
    val x = size.width / 2; val w = 4.dp.toPx(); val far = 60.dp.toPx()
    if (up) drawLine(color.copy(alpha = 0.35f), Offset(x, -far), Offset(x, size.height / 2), w)
    if (down) drawLine(color.copy(alpha = 0.35f), Offset(x, size.height / 2), Offset(x, size.height + far), w)
}

@Composable
private fun StopRow(n: Int, r: Row, sky: Hour?, more: Boolean, onClick: () -> Unit, handle: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme; val s = r.stop; val late = r.late > 60 && !s.closed
    Row(Modifier.fillMaxWidth().clipToBounds().clickable(onClick = onClick).padding(start = 20.dp, top = 11.dp, bottom = 11.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(34.dp).spine(c.primary, true, more), Alignment.Center) {
            Box(Modifier.size(34.dp).background(if (s.closed) c.surfaceContainerHighest else if (s.approx) c.tertiary else c.primary, CircleShape), Alignment.Center) {
                if (s.closed) Icon(Icons.Rounded.Check, tr("Done"), Modifier.size(20.dp), tint = c.onSurfaceVariant)
                else Raw("$n", style = MaterialTheme.typography.titleSmall, fontSize = if (n > 99) 12.sp else 16.sp, color = if (s.approx) c.onTertiary else c.onPrimary)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Raw("${if (r.estimated) "~" else ""}${Fmt.duration(r.driveSec)}\u2002·\u2002${Fmt.km(r.meters)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            Raw(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val info = listOfNotNull(tr("{0} visit", Fmt.duration(s.visitMin * 60.0)), bookedText(s) ?: window(s.from, s.to), if (r.wait > 60) tr("wait {0}", Fmt.duration(r.wait)) else null, s.contact.ifBlank { null },
                if (s.parcels.isNotEmpty()) (if (s.parcels.size == 1) tr("1 parcel") else tr("{0} parcels", s.parcels.size)) else null, if (s.load > 0) num(s.load) + " kg" else null).joinToString("\u2002·\u2002")
            Raw(info, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.approx && !s.closed) Text("Check this pin", style = MaterialTheme.typography.labelMedium, color = c.tertiary)
            if (late) Raw(tr("{0} late", Fmt.duration(r.late)), style = MaterialTheme.typography.labelMedium, color = c.error)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Raw(Fmt.clock(r.arrive), style = TimeStyle, color = if (late) c.error else Color.Unspecified)
            if (sky != null && !s.closed) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon(Weather.sky(sky.code)), Say.sky(Weather.sky(sky.code)), Modifier.size(16.dp), tint = if (Weather.dangers(sky).isNotEmpty()) c.tertiary else c.onSurfaceVariant); Spacer(Modifier.width(4.dp))
                Raw("${Math.round(sky.temp)}°", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
        }
        Box(Modifier.width(48.dp), Alignment.Center) { handle() }
    }
}

@Composable
private fun SetupSheet(vm: AppViewModel, trip: Trip, onClose: () -> Unit) {
    var ask by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(trip.name) }
    fun edit(re: Boolean, f: (Trip) -> Trip) = vm.editTrip(trip.id, re, f)
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            OutlinedTextField(name, { n -> name = n; if (n.isNotBlank()) edit(false) { it.copy(name = n) } }, Modifier.fillMaxWidth().padding(20.dp, 0.dp), label = { Text("Route name") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Spacer(Modifier.height(12.dp))
            Choice(listOf(TravelMode.DRIVE to "Driving", TravelMode.WALK to "Walking"), trip.mode) { m -> if (m != trip.mode) edit(true) { it.copy(mode = m) } }
            Line(Icons.Rounded.CalendarMonth, "Date", dateLong(trip.date), onClick = { ask = "date" })
            WhoAndWhat(vm, trip.mode, trip.vehicle, trip.driver, true, onClose, { v -> edit(false) { it.copy(vehicle = v) } }, { v -> edit(false) { it.copy(driver = v) } })
            Line(Icons.Rounded.Schedule, "Leave at", Fmt.clockMin(trip.departMin), onClick = { ask = "depart" })
            Line(Icons.Rounded.TripOrigin, "Start", trip.start?.name ?: "My location when I optimise", onClick = { onClose(); vm.open(Screen.Add(trip.id, Purpose.START)) }) {
                if (trip.start != null) IconButton({ edit(true) { it.copy(start = null) } }) { Icon(Icons.Rounded.MyLocation, "Use my location") }
            }
            Label("Finish")
            Choice(listOf(EndMode.LAST_STOP to "Last stop", EndMode.RETURN to "Start point", EndMode.PLACE to "Other"), trip.endMode) { m ->
                if (m == EndMode.PLACE && trip.end == null) { onClose(); vm.open(Screen.Add(trip.id, Purpose.END)) } else edit(true) { it.copy(endMode = m) }
            }
            if (trip.endMode == EndMode.PLACE) Line(Icons.Rounded.SportsScore, trip.end?.name ?: "Choose a place", trip.end?.address, onClick = { onClose(); vm.open(Screen.Add(trip.id, Purpose.END)) })
            Line(Icons.Rounded.HourglassBottom, "Finish before", trip.finishBy?.let { tr("{0}, optional stops are left out if needed", Fmt.clockMin(it)) } ?: "No limit", onClick = { ask = "finish" })
            Line(Icons.Rounded.Repeat, "Repeat", trip.repeat?.let { Say.repeat(it) } ?: "Never", onClick = { ask = "repeat" })
            Spacer(Modifier.height(20.dp))
        }
    }
    if (ask == "repeat") RepeatDialog(trip, { ask = "" }) { r -> vm.editTrip(trip.id, false) { it.copy(repeat = r, series = if (r == null) it.series else it.series ?: newId()) } }
    when (ask) {
        "date" -> DateDialog(trip.date, { ask = "" }) { d -> edit(true) { it.copy(date = d) } }
        "depart" -> TimeDialog("Leave at", trip.departMin, null, { ask = "" }) { m -> edit(trip.finishBy != null || trip.stops.any { it.from != null || it.to != null }) { it.copy(departMin = m) } }
        "finish" -> TimeDialog("Finish before", trip.finishBy ?: (17 * 60), { edit(true) { it.copy(finishBy = null) } }, { ask = "" }) { m -> edit(true) { it.copy(finishBy = m) } }
    }
}

@Composable
private fun RepeatDialog(t: Trip, onClose: () -> Unit, set: (Repeat?) -> Unit) {
    val d = java.time.LocalDate.ofEpochDay(t.date); val w = d.dayOfWeek.value
    var every by remember { mutableStateOf(t.repeat?.every) }; var days by remember { mutableStateOf(t.repeat?.days?.ifEmpty { null } ?: setOf(w)) }
    var nth by remember { mutableIntStateOf(t.repeat?.nth ?: ((d.dayOfMonth - 1) / 7 + 1)) }
    AlertDialog(onClose, title = { Text("Repeat this route", style = MaterialTheme.typography.titleLarge) }, text = {
        Column {
            for ((e, l) in listOf(null to "Never", Every.WEEK to "Every week", Every.MONTH_WEEKDAY to "Every month on a weekday", Every.MONTH_DAY to "Every month on a date"))
                Row(Modifier.fillMaxWidth().clickable { every = e; if (e == Every.MONTH_DAY) nth = d.dayOfMonth else if (e == Every.MONTH_WEEKDAY) { nth = (d.dayOfMonth - 1) / 7 + 1; days = setOf(w) } }, verticalAlignment = Alignment.CenterVertically) { RadioButton(every == e, null, Modifier.padding(12.dp)); Text(l) }
            if (every == Every.WEEK) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Say.days.forEachIndexed { i, n -> FilterChip(i + 1 in days, { days = if (i + 1 in days && days.size > 1) days - (i + 1) else days + (i + 1) }, { Text(n) }) }
            }
            if (every != null) Raw(Say.repeat(Repeat(every!!, days, nth)), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({ set(every?.let { Repeat(it, if (it == Every.MONTH_DAY) emptySet() else days, nth) }); onClose() }) { Text("Save") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

/** A small one-tap button above the main ones. */
@Composable
private fun Quick(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick, modifier.height(46.dp), shape = RoundedCornerShape(14.dp), color = c.surface, border = androidx.compose.foundation.BorderStroke(1.dp, c.outlineVariant)) {
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp), tint = tint); Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (tint == c.error) tint else c.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}
