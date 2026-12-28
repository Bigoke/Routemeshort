package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Kind
import za.co.houtenhuiz.routemeshort.data.Nearby
import za.co.houtenhuiz.routemeshort.data.ScenicLibrary
import za.co.houtenhuiz.routemeshort.data.Spot
import java.time.LocalDate

fun Scenic.aboutText() = if (Lang.af && aboutAf.isNotBlank()) aboutAf else about
fun Scenic.seasonText() = if (Lang.af && seasonAf.isNotBlank()) seasonAf else season
fun ScenicStop.noteText() = if (Lang.af && noteAf.isNotBlank()) noteAf else note
private fun days(n: Int) = if (n == 1) tr("1 day") else tr("{0} days", n)
private fun about(m: Double) = tr("about {0}", Fmt.km(m))

/** The ready-made routes: Garden Route, Route 62, wine valleys and more. */
@Composable
fun ScenicListScreen(vm: AppViewModel) {
    val c = MaterialTheme.colorScheme; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val book by ScenicLibrary.book.collectAsStateWithLifecycle()
    var only by remember { mutableStateOf<ScenicKind?>(null) }; var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ScenicLibrary.load(ctx); runCatching { ScenicLibrary.refresh(ctx) } }
    Page("Scenic routes", vm::back, actions = {
        IconButton({
            if (!busy) scope.launch {
                busy = true
                vm.message = runCatching { if (ScenicLibrary.refresh(ctx, now = true)) "New routes were downloaded." else "The routes are up to date." }.getOrElse { "Couldn't reach the routes file. The routes you have still work." }
                busy = false
            }
        }) { if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Refresh, tr("Look for new routes")) }
    }) { pad ->
        val list = book?.routes.orEmpty().filter { only == null || it.kind == only }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "All", ScenicKind.SCENIC to "Scenic drives", ScenicKind.WINE to "Wine routes").forEach { (k, l) ->
                        FilterChip(only == k, { only = k }, { Text(l) })
                    }
                }
            }
            item {
                Surface({ vm.open(Screen.WineDay) }, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = c.surfaceContainer, border = Hairline()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(Icons.Rounded.WineBar, size = 44); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { Text("Plan a wine day", style = MaterialTheme.typography.titleMedium); Text("Pick wine farms in any area and get the best order.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) }
                        Icon(Icons.Rounded.ChevronRight, null, tint = c.outline)
                    }
                }
            }
            items(list, key = { it.id }) { r -> ScenicCard(r) { vm.open(Screen.ScenicView(r.id)) } }
            item {
                Raw(tr("Routes are updated online now and then.") + (book?.updated?.takeIf { it.isNotBlank() }?.let { " " + tr("Last change: {0}.", it) } ?: ""),
                    Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ScenicCard(r: Scenic, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val pts = remember(r) { r.stops.map { it.pos } }
    Surface(onClick, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = c.surfaceContainer, border = Hairline()) {
        Column {
            Box(Modifier.fillMaxWidth().height(118.dp).background(SignFill).padding(horizontal = 22.dp, vertical = 16.dp)) {
                RouteArt(pts, pts, Color.White, Modifier.fillMaxSize(), 3.5f, hole = DeepGreen)
                if (r.wine) Icon(Icons.Rounded.WineBar, null, Modifier.align(Alignment.TopEnd).size(20.dp), tint = Color(0xFFBFE6D6))
            }
            Column(Modifier.padding(16.dp, 14.dp)) {
                Raw(r.name, style = MaterialTheme.typography.titleLarge)
                Raw(listOf(r.region, days(r.days), about(r.meters), stops(r.stops.size)).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.labelLarge, color = c.primary)
                Spacer(Modifier.height(6.dp))
                Raw(r.aboutText(), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** One ready-made route: what it is, its stops by day, and turning it into a route of your own. */
@Composable
fun ScenicViewScreen(vm: AppViewModel, id: String) {
    val c = MaterialTheme.colorScheme; val ctx = LocalContext.current
    val book by ScenicLibrary.book.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { ScenicLibrary.load(ctx) }
    val r = book?.routes?.firstOrNull { it.id == id } ?: run { Page("Scenic routes", vm::back) { }; return }
    var keep by remember(r) { mutableStateOf(r.stops.indices.toSet()) }
    var nDays by remember(r) { mutableIntStateOf(r.days) }
    var date by remember { mutableLongStateOf(LocalDate.now().toEpochDay() + 1) }
    var fromHere by remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }
    val kept = r.stops.filterIndexed { i, _ -> i in keep }
    val maxDays = (kept.size - 1).coerceIn(1, 14)
    val split = remember(kept, nDays) { ScenicPlanner.split(kept, nDays.coerceAtMost(maxDays)) }
    Page(r.name, vm::back, bottom = {
        Surface(color = c.surface) { Cta("Use this route", Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp), Icons.Rounded.Route, enabled = kept.size >= 2) { vm.useScenic(r, date, nDays.coerceAtMost(maxDays), keep, fromHere) } }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SignFill).padding(20.dp)) {
                val pts = kept.map { it.pos }
                RouteArt(pts, pts, Color.White, Modifier.fillMaxWidth().height(130.dp), 4f, hole = DeepGreen)
                Spacer(Modifier.height(14.dp))
                Raw(listOf(r.region, days(nDays.coerceAtMost(maxDays)), about(ScenicPlanner.straight(kept) * 1.25)).joinToString("\u2002·\u2002"), color = Color(0xFFBFE6D6), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Raw(r.aboutText(), color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(12.dp))
            if (r.seasonText().isNotBlank()) Notice(r.seasonText(), false, Modifier.padding(horizontal = 16.dp), Icons.Rounded.WbSunny)
            if (r.wine) { Spacer(Modifier.height(8.dp)); Notice(tr("Tasting and driving don't mix: choose someone to drive, or book a shuttle or taxi."), true, Modifier.padding(horizontal = 16.dp), Icons.Rounded.NoCrash) }
            Label("Your trip")
            Group {
                Line(Icons.Rounded.CalendarMonth, "First day", dateLong(date), onClick = { pick = true })
                Line(Icons.Rounded.DateRange, "Days", trailing = { Stepper(nDays.coerceAtMost(maxDays), 1, 1..maxDays, { it.toString() }) { nDays = it } })
                Toggle(Icons.Rounded.MyLocation, "Drive there from where I am", if (fromHere) "The first day starts at your location" else tr("Starts at {0}", kept.firstOrNull()?.name ?: ""), fromHere) { fromHere = it }
            }
            Label("Stops")
            Raw(tr("Untick what you want to leave out. The order stays as the route goes."), Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            Group {
                var k = 0
                r.stops.forEachIndexed { i, s ->
                    val on = i in keep
                    val d = if (on) split.getOrNull(k++) else null
                    val dayStarts = on && d != null && (d == 0 && k == 1 || split.getOrNull(k - 2) != d)
                    if (dayStarts && nDays > 1) Raw(tr("Day {0}", d!! + 1) + "\u2002·\u2002" + dateLong(date + d), Modifier.padding(start = 18.dp, top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = c.primary)
                    StopPick(s, on, last = on && d != null && d < split.last() && split.getOrNull(k) != d) { keep = if (on) keep - i else keep + i }
                }
            }
        }
    }
    if (pick) DateDialog(date, { pick = false }) { date = it }
}

@Composable
private fun StopPick(s: ScenicStop, on: Boolean, last: Boolean, toggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.Top) {
        Checkbox(on, { toggle() })
        Column(Modifier.weight(1f).padding(top = 10.dp)) {
            Raw(s.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = if (on) c.onSurface else c.onSurfaceVariant)
            Raw(listOfNotNull(if (s.pass) tr("Drive through") else tr("{0} min", s.visit), if (last) tr("Sleep over here") else null).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.labelLarge, color = if (last) c.primary else c.onSurfaceVariant)
            if (s.noteText().isNotBlank()) Raw(s.noteText(), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
        if (last) Icon(Icons.Rounded.Hotel, null, Modifier.padding(top = 12.dp).size(20.dp), tint = c.primary)
    }
}

/** Wine farms around a town, ticked into a day of tastings. */
@Composable
fun WineDayScreen(vm: AppViewModel) {
    val c = MaterialTheme.colorScheme; val scope = rememberCoroutineScope()
    var area by remember { mutableStateOf(vm.town ?: "") }
    var at by remember { mutableStateOf(vm.here) }
    var farms by remember { mutableStateOf<List<Spot>?>(null) }; var keep by remember { mutableStateOf(setOf<Int>()) }
    var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    var date by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }; var pick by remember { mutableStateOf(false) }
    fun look() { scope.launch {
        busy = true; error = null; farms = null
        try {
            val p = if (area.isNotBlank() && (area != vm.town || at == null)) vm.geocoding.search(area, vm.here).firstOrNull()?.pos else at ?: vm.here
            if (p == null) { error = tr("Couldn't find {0}. Try a town name.", area); return@launch }
            at = p
            val f = Nearby.find(Kind.WINE, p).take(25)
            farms = f; keep = f.indices.take(4).toSet()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = tr("Couldn't reach the map service. Try again in a moment.") } finally { busy = false }
    } }
    LaunchedEffect(Unit) { if (at != null) look() }
    Page("Plan a wine day", vm::back, bottom = {
        Surface(color = c.surface) { Cta(if (keep.isEmpty()) tr("Tick a few wine farms") else tr("Plan my wine day ({0})", keep.size), Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp), Icons.Rounded.WineBar, enabled = keep.isNotEmpty()) {
            farms?.let { f -> vm.wineDay(area.ifBlank { vm.town ?: tr("Wine farms") }, at, f.filterIndexed { i, _ -> i in keep }, date) }
        } }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                OutlinedTextField(area, { area = it }, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), label = { Text("Town or area") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { look() }),
                    trailingIcon = { IconButton(::look) { Icon(Icons.Rounded.Search, tr("Find wine farms")) } })
                Spacer(Modifier.height(10.dp))
                Notice(tr("Tasting and driving don't mix: choose someone to drive, or book a shuttle or taxi."), true, Modifier.padding(horizontal = 16.dp), Icons.Rounded.NoCrash) { vm.open(Screen.NearbyView(Kind.TRANSIT)) }
                Spacer(Modifier.height(4.dp))
                Group(Modifier.padding(top = 8.dp)) { Line(Icons.Rounded.CalendarMonth, "Day", dateLong(date), onClick = { pick = true }) }
                Label("Wine farms")
            }
            when {
                busy -> item { Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(14.dp)); Text("Looking for wine farms") } }
                error != null -> item { Raw(error!!, Modifier.padding(24.dp), color = c.error) }
                farms?.isEmpty() == true -> item { Empty("No wine farms here", "Try a wine area such as Stellenbosch, Franschhoek, Robertson or Paarl.") }
                farms == null -> item { Raw(tr("Type a town, such as Stellenbosch or Robertson, and search."), Modifier.padding(24.dp), color = c.onSurfaceVariant) }
                else -> {
                    item { Raw(tr("Opening hours come from OpenStreetMap and can be out of date. Phone ahead or book."), Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) }
                    items(farms!!.withIndex().toList(), key = { it.index }) { (i, f) ->
                        val on = i in keep
                        Row(Modifier.fillMaxWidth().clickable { keep = if (on) keep - i else keep + i }.padding(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { keep = if (on) keep - i else keep + i })
                            Column(Modifier.weight(1f)) {
                                Raw(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Raw(listOf(f.type, f.hours, f.address).filter { it.isNotBlank() }.joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Raw(Fmt.km(f.meters), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
    if (pick) DateDialog(date, { pick = false }) { date = it }
}
