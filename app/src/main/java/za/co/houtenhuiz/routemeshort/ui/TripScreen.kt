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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    var setup by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var reset by remember { mutableStateOf(false) }

    // Recalculate every half minute while the trip is under way
    var tick by remember { mutableIntStateOf(0) }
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
    val line by produceState(emptyList<LatLng>(), vm.routeVersion, ids, trip.start?.pos, trip.endPos()) {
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

    val start = { if (open.isNotEmpty()) NavSession.start(context, id, day) }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Locator.allowed(context)) start() else vm.message = "Navigation needs your precise location. Allow it in the phone's app settings."
    }
    fun go() {
        val want = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) want += Manifest.permission.POST_NOTIFICATIONS
        if (want.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) start() else permit.launch(want.toTypedArray())
    }

    Page(trip.name, { vm.back() }, actions = {
        IconButton({ setup = true }) { Icon(Icons.Rounded.Tune, "Route settings") }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Share trip sheet (PDF)") }, { menu = false; Share.pdf(context, trip, day, plan) }, enabled = plan.rows.isNotEmpty())
                DropdownMenuItem({ Text("Optimise again") }, { menu = false; vm.optimise(id, day) }, enabled = open.isNotEmpty())
                DropdownMenuItem({ Text("Use again today") }, { menu = false; vm.back(); vm.duplicate(trip) })
                if (underway) DropdownMenuItem({ Text("Clear progress") }, { menu = false; reset = true })
            }
        }
    }, bottom = {
        Surface(color = c.surfaceContainerLow, shadowElevation = 6.dp) {
            Column(Modifier.navigationBarsPadding().padding(16.dp, 12.dp)) {
                if (vm.busy != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(vm.busyText, style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(8.dp)); LinearProgressIndicator({ vm.busy ?: 0f }, Modifier.fillMaxWidth()) }
                    TextButton({ vm.cancelWork() }) { Text("Cancel") }
                } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ vm.open(Screen.Add(id, Purpose.STOP)) }, Modifier.weight(1f).height(52.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Add stops") }
                    if (open.isNotEmpty()) {
                        if (ready) Button({ go() }, Modifier.weight(1f).height(52.dp)) { Icon(Icons.Rounded.Navigation, null); Spacer(Modifier.width(8.dp)); Text(if (underway) "Continue" else "Start") }
                        else Button({ vm.optimise(id, day) }, Modifier.weight(1f).height(52.dp)) { Icon(Icons.Rounded.Route, null); Spacer(Modifier.width(8.dp)); Text("Optimise") }
                    }
                }
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            MapPane(
                Modifier.fillMaxWidth().weight(0.4f), markers, line, vm.here, fit = Triple(markers.map { it.id to it.pos }.toSet(), line.size > 1, vm.here == null && markers.isEmpty()),
                onTap = { if (it != START && it != END) vm.open(Screen.StopView(id, it)) },
                onLongPress = { p -> vm.dropPin(id, p) },
            )
            if (days.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEach { d -> FilterChip(d == day, { picked = d }, { Text(date(d)) }) }
            }
            if (plan.rows.isNotEmpty()) Row(Modifier.fillMaxWidth().background(c.surfaceContainer).padding(20.dp, 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val a = if (plan.estimated) "~" else ""
                Figure(plan.rows.size.toString(), if (plan.rows.size == 1) "stop" else "stops"); Figure(a + Fmt.km(plan.totalMeters), "distance")
                Figure(a + Fmt.duration(plan.totalDrive), if (trip.mode == TravelMode.WALK) "walking" else "driving"); Figure(Fmt.clock(plan.finish), "finish")
            }
            Stops(vm, trip, day, plan, left, ready, Modifier.weight(0.6f)) { setup = true }
        }
    }
    if (setup) SetupSheet(vm, trip) { setup = false }
    if (reset) AskDialog("Clear progress?", "Arrival and departure times for this route are removed, so you can start it again.", "Clear", { reset = false }) { vm.resetProgress(id) }
}

@Composable
private fun Figure(v: String, l: String) = Column {
    Text(v, style = TimeStyle); Text(l, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Stops(vm: AppViewModel, trip: Trip, day: Long, plan: DayTimeline, left: List<Stop>, ready: Boolean, modifier: Modifier, onSetup: () -> Unit) {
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
        item {
            Row(Modifier.fillMaxWidth().clickable(onClick = onSetup).padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(34.dp), Alignment.Center) { Icon(Icons.Rounded.TripOrigin, null, Modifier.size(20.dp), tint = c.onSurfaceVariant) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(trip.start?.name ?: "Start from my location", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Leave ${dateLong(day).replace("Today", "today").replace("Tomorrow", "tomorrow")}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Text(Fmt.clock(plan.start), style = TimeStyle)
            }
        }
        itemsIndexed(order.filter { it in rows }, key = { _, k -> k }) { i, k ->
            val r = rows.getValue(k)
            ReorderableItem(drag, k) { up ->
                Surface(color = if (up) c.surfaceContainerHigh else c.surface, shadowElevation = if (up) 8.dp else 0.dp) {
                    StopRow(i + 1, r, { vm.open(Screen.StopView(trip.id, k)) }) {
                        if (!r.stop.closed && r.stop.arrivedAt == null) Icon(
                            Icons.Rounded.DragHandle, "Move ${r.stop.name}",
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
                    Box(Modifier.width(34.dp), Alignment.Center) { Icon(Icons.Rounded.SportsScore, null, tint = c.onSurfaceVariant) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${Fmt.duration(plan.endDrive)}  ·  ${Fmt.km(plan.endMeters)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Text(if (trip.endMode == EndMode.RETURN) "Back at ${trip.start?.name ?: "start"}" else trip.end?.name ?: "End", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(Fmt.clock(e), style = TimeStyle)
                }
            }
        }
        if (left.isNotEmpty()) {
            item { Label("Not visited") }
            itemsIndexed(left, key = { _, s -> "left-" + s.id }) { _, s ->
                Line(Icons.Rounded.RemoveCircleOutline, s.name, if (s.skipped) "Skipped" else "Optional, didn't fit the day", onClick = { vm.open(Screen.StopView(trip.id, s.id)) })
            }
        }
        if (plan.rows.isEmpty() && left.isEmpty()) item { Text("Add the places you need to visit, in any order.", Modifier.padding(20.dp), color = c.onSurfaceVariant) }
    }
}

@Composable
private fun StopRow(n: Int, r: Row, onClick: () -> Unit, handle: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme; val s = r.stop; val late = r.late > 60 && !s.closed
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(if (s.closed) c.surfaceVariant else if (s.approx) c.tertiary else c.primary, CircleShape), Alignment.Center) {
            if (s.closed) Icon(Icons.Rounded.Check, "Done", Modifier.size(20.dp), tint = c.onSurfaceVariant)
            else Text("$n", fontFamily = Sign, fontSize = if (n > 99) 13.sp else 17.sp, color = if (s.approx) c.onTertiary else c.onPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${if (r.estimated) "~" else ""}${Fmt.duration(r.driveSec)}  ·  ${Fmt.km(r.meters)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val info = listOfNotNull("${Fmt.duration(s.visitMin * 60.0)} visit", window(s.from, s.to), if (r.wait > 60) "wait ${Fmt.duration(r.wait)}" else null, s.contact.ifBlank { null }).joinToString("  ·  ")
            Text(info, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.approx && !s.closed) Text("Check this pin", style = MaterialTheme.typography.bodySmall, color = c.tertiary)
            if (late) Text("${Fmt.duration(r.late)} late", style = MaterialTheme.typography.bodySmall, color = c.error)
        }
        Spacer(Modifier.width(8.dp))
        Text(Fmt.clock(r.arrive), style = TimeStyle, color = if (late) c.error else Color.Unspecified)
        Box(Modifier.width(48.dp), Alignment.Center) { handle() }
    }
}

@Composable
private fun SetupSheet(vm: AppViewModel, trip: Trip, onClose: () -> Unit) {
    var ask by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(trip.name) }
    fun edit(re: Boolean, f: (Trip) -> Trip) = vm.editTrip(trip.id, re, f)
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            OutlinedTextField(name, { n -> name = n; if (n.isNotBlank()) edit(false) { it.copy(name = n) } }, Modifier.fillMaxWidth().padding(20.dp, 0.dp), label = { Text("Route name") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Spacer(Modifier.height(12.dp))
            Choice(listOf(TravelMode.DRIVE to "Driving", TravelMode.WALK to "Walking"), trip.mode) { m -> if (m != trip.mode) edit(true) { it.copy(mode = m) } }
            Line(Icons.Rounded.CalendarMonth, "Date", dateLong(trip.date), onClick = { ask = "date" })
            Line(Icons.Rounded.Schedule, "Leave at", Fmt.clockMin(trip.departMin), onClick = { ask = "depart" })
            Line(Icons.Rounded.TripOrigin, "Start", trip.start?.name ?: "My location when I optimise", onClick = { onClose(); vm.open(Screen.Add(trip.id, Purpose.START)) }) {
                if (trip.start != null) IconButton({ edit(true) { it.copy(start = null) } }) { Icon(Icons.Rounded.MyLocation, "Use my location") }
            }
            Label("Finish")
            Choice(listOf(EndMode.LAST_STOP to "Last stop", EndMode.RETURN to "Start point", EndMode.PLACE to "Other"), trip.endMode) { m ->
                if (m == EndMode.PLACE && trip.end == null) { onClose(); vm.open(Screen.Add(trip.id, Purpose.END)) } else edit(true) { it.copy(endMode = m) }
            }
            if (trip.endMode == EndMode.PLACE) Line(Icons.Rounded.SportsScore, trip.end?.name ?: "Choose a place", trip.end?.address, onClick = { onClose(); vm.open(Screen.Add(trip.id, Purpose.END)) })
            Line(Icons.Rounded.HourglassBottom, "Finish before", trip.finishBy?.let { Fmt.clockMin(it) + ", optional stops are left out if needed" } ?: "No limit", onClick = { ask = "finish" })
            Spacer(Modifier.height(20.dp))
        }
    }
    when (ask) {
        "date" -> DateDialog(trip.date, { ask = "" }) { d -> edit(true) { it.copy(date = d) } }
        "depart" -> TimeDialog("Leave at", trip.departMin, null, { ask = "" }) { m -> edit(trip.finishBy != null || trip.stops.any { it.from != null || it.to != null }) { it.copy(departMin = m) } }
        "finish" -> TimeDialog("Finish before", trip.finishBy ?: (17 * 60), { edit(true) { it.copy(finishBy = null) } }, { ask = "" }) { m -> edit(true) { it.copy(finishBy = m) } }
    }
}
