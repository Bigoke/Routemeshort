package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.ui.graphics.vector.ImageVector
import android.app.Activity
import android.graphics.Color as AColor
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Kind
import za.co.houtenhuiz.routemeshort.data.Prompt
import za.co.houtenhuiz.routemeshort.data.Tell
import za.co.houtenhuiz.routemeshort.data.ThemeMode
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.nav.NavState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Soft = Color(0xFFB9B9B9)
private val Amber = Color(0xFFFFB27A)
private val hm = DateTimeFormatter.ofPattern("HH:mm")
private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(hm)

/** White on black. While driving: an arrow, a distance, the street and the arrival time. */
@Composable
fun NavScreen(vm: AppViewModel, st: NavState, onLeave: () -> Unit) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val stop = trips.firstOrNull { it.id == st.tripId }?.target(st.stopId, st.day)
    val coming = trips.firstOrNull { it.id == st.tripId }?.takeIf { it.scenic != null }?.let { stop?.takeIf { s -> s.note.isNotBlank() && st.pos != null && Geo.distance(st.pos, s.pos) < 5000 } }
        ?.let { s -> tr("Coming up: {0}", s.name) + "\n" + s.note }
    var panel by remember(st.stopId) { mutableStateOf(false) }
    val view = LocalView.current
    val dark = LocalDark.current
    DisposableEffect(Unit) {
        val w = (view.context as Activity).window
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val bars = WindowCompat.getInsetsController(w, view)
        bars.isAppearanceLightStatusBars = false; bars.isAppearanceLightNavigationBars = false
        onDispose { w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bars.isAppearanceLightStatusBars = !dark; bars.isAppearanceLightNavigationBars = !dark }
    }
    BackHandler { if (panel) panel = false else onLeave() }
    AppTheme(ThemeMode.DARK) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (stop != null) when {
                    st.arrived && st.home -> Back(vm, st, stop)
                    st.arrived -> Arrived(vm, st, stop, onLeave)
                    st.tell && st.arriveAt != null -> TellNext(vm, st, stop)
                    panel -> Panel(vm, st, stop, { panel = false }, onLeave)
                    else -> Drive(st, settings.showStreet, coming, if (st.still && st.late != null && settings.tell != Tell.OFF && PlaceParser.whatsappNumber(stop.phone) != null) ({ Share.tell(view.context, stop, st.arriveAt!!, true, settings.tell) }) else null) { panel = true }
                }
            }
        }
    }
}

@Composable
private fun Drive(st: NavState, street: Boolean, coming: String?, onLate: (() -> Unit)?, onOpen: () -> Unit) {
    val p = st.progress
    val source = remember { MutableInteractionSource() }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var sum = 0f
            detectVerticalDragGestures(onDragStart = { sum = 0f }) { _, d -> sum += d; if (sum < -120) { sum = 0f; onOpen() } }
        }.clickable(source, null, onClickLabel = tr("Show map and options")) { onOpen() }.safeDrawingPadding().padding(24.dp, 14.dp),
    ) {
        val wide = maxWidth > maxHeight; val half = maxWidth * 0.5f
        val arrow = if (wide) maxHeight * 0.62f else minOf(maxWidth * 0.74f, maxHeight * 0.4f)
        val words = when { p == null && st.offline -> "No signal"; p == null -> "Finding route"; p.offRoute -> "New route"; else -> null }
        val figure = @Composable {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Raw(words?.let { tr(it) } ?: if (p!!.toTurn < 20) tr("Now") else Fmt.nav(p.toTurn), fontWeight = FontWeight.ExtraBold, fontSize = if (words != null) 42.sp else 98.sp, lineHeight = if (words != null) 52.sp else 104.sp, maxLines = 1, textAlign = TextAlign.Center)
                if (street && words == null && p!!.street.isNotBlank()) Raw(p.street, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        val pic = @Composable {
            AnimatedContent((p?.turn ?: Turn.STRAIGHT) to (p?.exit ?: 0), transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(220), 0.85f)) togetherWith fadeOut(tween(90)) }, label = "arrow") { (t, e) -> TurnArrow(t, e, if (p == null) Color(0xFF5A5A5A) else Color.White, Modifier.size(arrow)) }
        }
        if (street && p != null && p.road.isNotBlank()) Raw(p.road, Modifier.align(Alignment.TopCenter), color = Soft, fontSize = 20.sp, lineHeight = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (wide) Row(Modifier.fillMaxSize().padding(bottom = 36.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { pic(); Box(Modifier.widthIn(max = half)) { figure() } }
        else Column(Modifier.fillMaxSize().padding(bottom = 60.dp, top = 26.dp), Arrangement.Center, Alignment.CenterHorizontally) { pic(); Spacer(Modifier.height(16.dp)); figure() }
        st.limit?.let { SpeedSign(it, st.over, Modifier.align(Alignment.BottomStart)) }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = if (st.limit != null && !wide) 62.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (onLate != null && st.arriveAt != null) FilledTonalButton(onLate, Modifier.padding(bottom = 8.dp)) { Text("Tell the client") }
            if (coming != null && st.late == null && st.weather == null) Raw(coming, Modifier.padding(bottom = 6.dp), color = Color(0xFFBFE6D6), fontSize = 18.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            (st.late ?: st.weather)?.let { Raw(it, color = Amber, fontSize = 18.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, maxLines = 2) }
            Raw(st.arriveAt?.let { tr("Arrive {0}", clock(it)) } ?: if (st.home) tr("The way back") else tr("Stop {0} of {1}", st.number, st.count), color = Soft, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp)
        }
    }
}

private val prompts = listOf(Prompt.SOUND to "Sounds", Prompt.VOICE to "Voice", Prompt.BOTH to "Both", Prompt.SILENT to "Silent")

@Composable
private fun Panel(vm: AppViewModel, st: NavState, stop: Stop, onClose: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current; val settings by vm.store.settings.collectAsStateWithLifecycle(); val c = MaterialTheme.colorScheme
    var skip by remember { mutableStateOf(false) }; var end by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(c.surfaceContainer).navigationBarsPadding()) {
        MapPane(Modifier.fillMaxWidth().weight(1f), listOf(Marker(stop.id, if (st.home) "E" else "${st.number}", stop.pos, AColor.rgb(92, 201, 160), AColor.rgb(0, 48, 31))), st.leg?.points ?: emptyList(), st.pos, fit = st.leg ?: st.stopId, padding = 70)
        Column(Modifier.padding(22.dp, 16.dp, 22.dp, 8.dp)) {
            Raw(stop.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Raw(listOfNotNull(if (st.home) tr("The way back") else tr("Stop {0} of {1}", st.number, st.count), st.progress?.let { Fmt.km(it.remaining) }, st.arriveAt?.let { tr("arrive {0}", clock(it)) }).joinToString("\u2002·\u2002"), color = c.onSurfaceVariant)
        }
        st.weather?.let { Notice(it, true, Modifier.padding(16.dp, 4.dp)) }
        Choice(prompts, settings.prompt(st.walking)) { v -> vm.store.editSettings { if (st.walking) it.copy(walkPrompt = v) else it.copy(drivePrompt = v) } }
        Row(Modifier.padding(18.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cta("Back to the arrow", Modifier.weight(1f), Icons.Rounded.Navigation) { onClose() }
            Cta("Pause or stop", Modifier.weight(1f), Icons.Rounded.PauseCircle, soft = true) { end = true }
        }
        Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cta("I'm here", Modifier.weight(1f), soft = true) { NavSession.arrive() }
            Cta(if (st.home) "Finish here" else "Skip stop", Modifier.weight(1f), soft = true) { if (st.home) { NavSession.stop(); vm.showReport(st.tripId, st.day) } else skip = true }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp, 6.dp)) {
            TextButton({ onLeave(); vm.tab(Screen.Home); vm.open(Screen.NearbyView(Kind.FUEL)) }) { Text("Nearby") }
            TextButton(onLeave) { Text("All stops") }
            TextButton({ Share.googleMaps(context, stop.pos, st.walking) }) { Raw("Google Maps") }
            TextButton({ end = true }) { Text("Pause or stop") }
        }
    }
    if (skip) AskDialog(tr("Skip {0}?", stop.name), "You go straight to the next stop. You can put it back later.", "Skip", { skip = false }) { NavSession.skip() }
    if (end) PauseSheet(vm, st.tripId, st.day, { end = false }) { onClose() }
}

/** Pause for a while, carry on another day, or end the route. Also used from the route screen. */
@Composable
fun PauseSheet(vm: AppViewModel, tripId: String, day: Long, onClose: () -> Unit, onDone: () -> Unit = {}) {
    val trips by vm.store.trips.collectAsStateWithLifecycle(); val t = trips.firstOrNull { it.id == tripId } ?: return
    val left = t.stopsOn(day).count { !it.closed && it.arrivedAt == null }; val today = java.time.LocalDate.now().toEpochDay(); val c = MaterialTheme.colorScheme
    val navigating = NavSession.state.value?.tripId == tripId; var pick by remember { mutableStateOf(false) }; var end by remember { mutableStateOf(false) }
    val walk = t.mode == TravelMode.WALK
    ModalBottomSheet(onClose, containerColor = c.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Pause or stop", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            Raw(if (left == 1) tr("1 stop is still open.") else tr("{0} stops are still open.", left), Modifier.padding(24.dp, 4.dp, 24.dp, 12.dp), color = c.onSurfaceVariant)
            if (left > 0) {
                Option(Icons.Rounded.Pause, "Pause", if (walk) "Stop walking for now. Carry on later from where you are." else "Stop navigating for now. Carry on later from where you are.") { onClose(); vm.pauseTrip(tripId, day); onDone() }
                Option(Icons.Rounded.AddRoad, "Pause and do another trip", "Plan and drive another route now. This one waits with its open stops.") { onClose(); vm.pauseTrip(tripId, day, another = true); onDone() }
            } else if (navigating) Option(Icons.Rounded.Pause, "Pause", "Stop navigating for now.") { onClose(); NavSession.stop(); onDone() }
            if (left > 0) {
                Option(Icons.Rounded.WbTwilight, if (walk) "Walk the rest tomorrow" else "Drive the rest tomorrow", tr("The open stops move to {0}, in a new best order. The kilometres so far stay in the logbook.", dateLong(maxOf(day, today) + 1))) { onClose(); vm.moveRest(tripId, day, maxOf(day, today) + 1); onDone() }
                Option(Icons.Rounded.EditCalendar, "Another day", "Choose the date for the open stops.") { pick = true }
            }
            Option(Icons.Rounded.StopCircle, "End the route", if (left > 0) "The open stops are marked as skipped, and you see the report." else "Stop here and see the report.", c.error) { end = true }
        }
    }
    if (pick) DateDialog(maxOf(day, today) + 1, { pick = false }) { d -> pick = false; onClose(); vm.moveRest(tripId, day, d); onDone() }
    if (end) AskDialog("End the route?", if (left > 0) tr("{0} open stops will be marked as skipped. You can put them back later.", left) else "Navigation stops and the report opens.", "End", { end = false }) { onClose(); vm.endDay(tripId, day); onDone() }
}

@Composable
private fun Option(icon: ImageVector, title: String, text: String, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Badge(icon, tint); Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium, color = if (tint == MaterialTheme.colorScheme.error) tint else Color.Unspecified); Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

/** The round sign from the roadside; it fills in red when you are too fast. */
@Composable
private fun SpeedSign(kmh: Int, over: Boolean, modifier: Modifier) {
    val words = tr("The limit is {0}", kmh); val red = Color(0xFFD3202A)
    Box(modifier.size(58.dp).background(if (over) red else Color.White, androidx.compose.foundation.shape.CircleShape).border(6.dp, if (over) Color.White else red, androidx.compose.foundation.shape.CircleShape).semantics { contentDescription = words }, Alignment.Center) {
        Raw("$kmh", color = if (over) Color.White else Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = if (kmh > 99) 19.sp else 23.sp)
    }
}

/** Shown for a moment after leaving a stop, before driving off. */
@Composable
private fun TellNext(vm: AppViewModel, st: NavState, s: Stop) {
    val context = LocalContext.current; val settings by vm.store.settings.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(22.dp)) {
        Text("Next stop", color = Soft, fontSize = 19.sp); Raw(s.name, style = MaterialTheme.typography.displaySmall); Raw(tr("Arrive {0}", clock(st.arriveAt!!)), color = Soft, fontSize = 24.sp)
        Spacer(Modifier.height(26.dp)); Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Raw(Share.words(s, st.arriveAt, false), Modifier.padding(18.dp), fontSize = 18.sp, lineHeight = 26.sp) }
        Spacer(Modifier.weight(1f))
        Button({ NavSession.told(); Share.tell(context, s, st.arriveAt, false, settings.tell) }, Modifier.fillMaxWidth().height(64.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) { Text(if (settings.tell == Tell.SMS) "Send by SMS" else "Send by WhatsApp", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        TextButton({ NavSession.told() }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { Text("Just drive", color = Soft, fontSize = 18.sp) }
    }
}

/** At the end point after the last stop: nothing to fill in, only the day to close. */
@Composable
private fun Back(vm: AppViewModel, st: NavState, s: Stop) = Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.weight(1f)); TurnArrow(Turn.ARRIVE, 0, Color.White, Modifier.size(170.dp)); Spacer(Modifier.height(30.dp))
    Text("The route is finished", color = Soft, fontSize = 19.sp); Raw(s.name, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center); Spacer(Modifier.weight(1f))
    Button({ NavSession.done(); vm.showReport(st.tripId, st.day) }, Modifier.fillMaxWidth().height(68.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) { Text("See the report", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Arrived(vm: AppViewModel, st: NavState, s: Stop, onLeave: () -> Unit) {
    val context = LocalContext.current; val c = MaterialTheme.colorScheme
    var sign by remember { mutableStateOf(false) }
    fun set(f: (Stop) -> Stop) = vm.editStop(st.tripId, s.id, f)
    val camera = rememberCamera(vm) { f -> set { it.copy(proof = it.proof + f) } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(24.dp, 12.dp)) {
                Raw(tr("Stop {0} of {1}", st.number, st.count), color = Soft, fontSize = 17.sp)
                Raw(s.name, style = MaterialTheme.typography.displaySmall)
                if (s.address.isNotBlank()) Raw(s.address, color = Soft, fontSize = 17.sp)
                if (s.note.isNotBlank()) { Spacer(Modifier.height(16.dp)); Raw(s.note, color = if (s.remind) Amber else Color.White, fontWeight = if (s.remind) FontWeight.Bold else null, fontSize = if (s.remind) 27.sp else 19.sp, lineHeight = if (s.remind) 34.sp else 27.sp) }
                s.custom.filter { it.value.isNotBlank() }.forEach { Spacer(Modifier.height(10.dp)); Raw(it.name, color = Soft, fontSize = 15.sp); Raw(it.value, fontSize = 19.sp) }
            }
            if (s.contact.isNotBlank() || s.phone.isNotBlank()) Group {
                Line(Icons.Rounded.Person, s.contact.ifBlank { s.phone }, s.phone.takeIf { s.contact.isNotBlank() }, raw = true) {
                    if (s.phone.isNotBlank()) { IconButton({ Share.call(context, s.phone) }) { Icon(Icons.Rounded.Phone, tr("Call"), tint = c.primary) }; IconButton({ Share.whatsapp(context, s, null, st.day) }) { Icon(Icons.AutoMirrored.Rounded.Send, tr("WhatsApp: I have arrived"), tint = c.primary) } }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (s.ticks.isNotEmpty()) { Group { Ticks(s, ::set) }; Spacer(Modifier.height(12.dp)) }
            Group { Parcels(vm, s, true, ::set) }
            Spacer(Modifier.height(12.dp))
            Group {
                Line(Icons.Rounded.Draw, "Signature", if (s.signature != null) s.signedBy.ifBlank { tr("Signed") } else null) { FilledTonalButton({ sign = true }) { Text(if (s.signature == null) "Sign" else "Sign again") } }
                Line(Icons.Rounded.PhotoCamera, "Photos", if (s.proof.isEmpty()) null else if (s.proof.size == 1) "1 photo" else tr("{0} photos", s.proof.size)) { FilledTonalButton(camera) { Text("Take photo") } }
                if (s.proof.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.proof.forEach { StopPhoto(vm, it, Modifier.size(84.dp).clip(MaterialTheme.shapes.medium)) } }
                if (s.signature != null || s.proof.isNotEmpty() || s.parcels.any { it.done }) Line(Icons.Rounded.Verified, "Share proof of visit", "PDF with time, place, parcels, photos and signature", tint = c.primary, onClick = { vm.store.trip(st.tripId)?.let { Share.proof(context, vm.store, it, s) } })
            }
            s.photo?.let { StopPhoto(vm, it, Modifier.fillMaxWidth().padding(16.dp).height(200.dp).clip(MaterialTheme.shapes.large)) }
            Raw(tr("Planned visit: {0}", Fmt.duration(s.visitMin * 60.0)), Modifier.padding(24.dp, 14.dp), color = Soft, fontSize = 16.sp)
        }
        val last = vm.store.trip(st.tripId)?.let { t -> t.endPos() == null && t.stopsOn(st.day).none { it.id != s.id && !it.closed && !it.leftOut } } == true
        Button({ NavSession.done(); if (NavSession.state.value == null) vm.showReport(st.tripId, st.day) }, Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(68.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) {
            Text(if (last) "Done, see the report" else if (st.number < st.count) "Done, next stop" else "Done, drive back", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onLeave, Modifier.align(Alignment.CenterHorizontally)) { Text("All stops", color = Soft) }
    }
    if (sign) SignDialog(vm, s.signedBy.ifBlank { s.contact }, { sign = false }) { f, w -> set { it.copy(signature = f, signedBy = w) } }
}

@Composable
fun TurnArrow(turn: Turn, exit: Int, color: Color, modifier: Modifier) {
    val measure = rememberTextMeasurer()
    val words = turn.name.lowercase().replace('_', ' ') + if (turn == Turn.ROUNDABOUT && exit > 0) ", exit $exit" else ""
    Canvas(modifier.semantics { contentDescription = words }) {
        val u = size.minDimension / 200f
        scale(u, u, Offset.Zero) {
            when (turn) {
                Turn.STRAIGHT, Turn.DEPART -> bend(0f, color)
                Turn.SLIGHT_RIGHT -> bend(42f, color); Turn.RIGHT -> bend(90f, color); Turn.SHARP_RIGHT -> bend(138f, color)
                Turn.SLIGHT_LEFT -> bend(-42f, color); Turn.LEFT -> bend(-90f, color); Turn.SHARP_LEFT -> bend(-138f, color)
                Turn.UTURN -> {
                    drawPath(Path().apply { moveTo(58f, 186f); lineTo(58f, 72f); arcTo(Rect(58f, 30f, 142f, 114f), 180f, 180f, false); lineTo(142f, 124f) }, color, style = Stroke(26f, join = StrokeJoin.Round))
                    head(142f, 172f, 180f, color)
                }
                Turn.ROUNDABOUT -> {
                    // Traffic circles run clockwise when driving on the left
                    drawLine(color, Offset(100f, 198f), Offset(100f, 158f), 22f)
                    drawArc(color, 84f, 264f, false, Offset(38f, 36f), Size(124f, 124f), style = Stroke(20f))
                    head(160f, 126f, 176f, color, 0.8f)
                }
                Turn.ARRIVE -> { drawCircle(color, 70f, Offset(100f, 100f), style = Stroke(20f)); drawCircle(color, 28f, Offset(100f, 100f)) }
            }
        }
        if (turn == Turn.ROUNDABOUT && exit > 0) {
            val t = measure.measure(AnnotatedString("$exit"), TextStyle(fontFamily = Sign, fontWeight = FontWeight.ExtraBold, fontSize = (62 * u).toSp(), color = color))
            drawText(t, topLeft = Offset(98 * u - t.size.width / 2f, 98 * u - t.size.height / 2f))
        }
    }
}

/** A road that comes up from the bottom and leaves at the given angle. */
private fun DrawScope.bend(deg: Float, color: Color) {
    val a = Math.toRadians(deg.toDouble())
    val dx = Math.sin(a).toFloat(); val dy = -Math.cos(a).toFloat()
    val straight = deg == 0f
    val sharp = Math.abs(deg) > 100; val k = if (sharp) 0.8f else 1f
    val x0 = 100f - dx * (if (sharp) 66f else 40f); val y0 = if (straight) 100f else if (sharp) 40f else if (Math.abs(deg) < 60) 112f else 82f
    val len = if (straight) 38f else if (sharp) 92f else 52f
    val ex = x0 + dx * len; val ey = y0 + dy * len
    drawPath(Path().apply { moveTo(x0, 192f); lineTo(x0, y0); lineTo(ex, ey) }, color, style = Stroke(28f, join = StrokeJoin.Round))
    head(ex + dx * 50f * k, ey + dy * 50f * k, deg, color, k)
}

/** Filled arrow head with its tip at (x, y), pointing at deg clockwise from up. */
private fun DrawScope.head(x: Float, y: Float, deg: Float, color: Color, k: Float = 1f) = rotate(deg, Offset(x, y)) {
    drawPath(Path().apply { moveTo(x, y); lineTo(x + 42f * k, y + 52f * k); lineTo(x - 42f * k, y + 52f * k); close() }, color)
}
