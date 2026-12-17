package za.co.houtenhuiz.routemeshort.ui

import android.app.Activity
import android.graphics.Color as AColor
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.core.*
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

/** White on black. While driving: an arrow, a distance and the arrival time. Nothing else. */
@Composable
fun NavScreen(vm: AppViewModel, st: NavState, onLeave: () -> Unit) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val stop = trips.firstOrNull { it.id == st.tripId }?.stops?.firstOrNull { it.id == st.stopId }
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
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (stop != null) when {
                st.arrived -> Arrived(vm, st, stop, onLeave)
                panel -> Panel(vm, st, stop, { panel = false }, onLeave)
                else -> Drive(st, settings.showStreet) { panel = true }
            }
        }
    }
}

@Composable
private fun Drive(st: NavState, street: Boolean, onOpen: () -> Unit) {
    val p = st.progress
    val source = remember { MutableInteractionSource() }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var sum = 0f
            detectVerticalDragGestures(onDragStart = { sum = 0f }) { _, d -> sum += d; if (sum < -120) { sum = 0f; onOpen() } }
        }.clickable(source, null, onClickLabel = "Show map and options") { onOpen() }.safeDrawingPadding().padding(24.dp, 16.dp),
    ) {
        val wide = maxWidth > maxHeight
        val arrow = if (wide) maxHeight * 0.72f else minOf(maxWidth * 0.78f, maxHeight * 0.44f)
        val words = when { p == null && st.offline -> "No signal"; p == null -> "Finding route"; p.offRoute -> "New route"; else -> null }
        val figure = @Composable {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(words ?: Fmt.nav(p!!.toTurn), color = Color.White, fontFamily = Sign, fontSize = if (words != null) 44.sp else 104.sp, lineHeight = if (words != null) 52.sp else 112.sp, maxLines = 1, textAlign = TextAlign.Center)
                if (street && !p?.street.isNullOrBlank()) Text(p!!.street, color = Soft, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val pic = @Composable { TurnArrow(p?.turn ?: Turn.STRAIGHT, p?.exit ?: 0, if (p == null) Color(0xFF5A5A5A) else Color.White, Modifier.size(arrow)) }
        if (wide) Row(Modifier.fillMaxSize().padding(bottom = 36.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { pic(); figure() }
        else Column(Modifier.fillMaxSize().padding(bottom = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) { pic(); Spacer(Modifier.height(20.dp)); figure() }
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            st.late?.let { Text(it, color = Amber, fontSize = 18.sp, textAlign = TextAlign.Center) }
            Text(st.arriveAt?.let { "Arrive ${clock(it)}" } ?: "Stop ${st.number} of ${st.count}", color = Soft, fontFamily = Sign, fontSize = 30.sp)
        }
    }
}

@Composable
private fun Panel(vm: AppViewModel, st: NavState, stop: Stop, onClose: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current; val settings by vm.store.settings.collectAsStateWithLifecycle()
    var skip by remember { mutableStateOf(false) }; var end by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        MapPane(Modifier.fillMaxWidth().weight(1f), listOf(Marker(stop.id, "${st.number}", stop.pos, AColor.rgb(92, 201, 160), AColor.rgb(0, 48, 31))), st.leg?.points ?: emptyList(), st.pos, fit = st.leg ?: st.stopId, padding = 70)
        Row(Modifier.padding(20.dp, 14.dp, 8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stop.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull("Stop ${st.number} of ${st.count}", st.progress?.let { Fmt.km(it.remaining) }, st.arriveAt?.let { "arrive ${clock(it)}" }).joinToString("  ·  "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ vm.store.editSettings { it.copy(sound = !it.sound) } }) { Icon(if (settings.sound) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (settings.sound) "Turn sound off" else "Turn sound on") }
        }
        Button(onClose, Modifier.fillMaxWidth().padding(20.dp, 8.dp).height(56.dp)) { Icon(Icons.Rounded.Navigation, null); Spacer(Modifier.width(10.dp)); Text("Back to the arrow") }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ NavSession.arrive() }, Modifier.weight(1f).height(48.dp)) { Text("I'm here") }
            OutlinedButton({ skip = true }, Modifier.weight(1f).height(48.dp)) { Text("Skip stop") }
        }
        Row(Modifier.padding(12.dp, 4.dp, 12.dp, 10.dp)) {
            TextButton({ Share.googleMaps(context, stop.pos, st.walking) }) { Text("Google Maps") }
            TextButton(onLeave) { Text("All stops") }
            Spacer(Modifier.weight(1f))
            TextButton({ end = true }) { Text("End", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (skip) AskDialog("Skip ${stop.name}?", "You go straight to the next stop. You can put it back later.", "Skip", { skip = false }) { NavSession.skip() }
    if (end) AskDialog("End navigation?", "Your progress is kept, so you can continue later.", "End", { end = false }) { NavSession.stop() }
}

@Composable
private fun Arrived(vm: AppViewModel, st: NavState, s: Stop, onLeave: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp, 16.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Stop ${st.number} of ${st.count}", color = Soft, fontSize = 18.sp)
            Spacer(Modifier.height(6.dp))
            Text(s.name, color = Color.White, fontSize = 38.sp, lineHeight = 44.sp, fontFamily = Sign)
            if (s.address.isNotBlank()) Text(s.address, color = Soft, fontSize = 17.sp)
            if (s.note.isNotBlank()) { Spacer(Modifier.height(22.dp)); Text(s.note, color = if (s.remind) Amber else Color.White, fontSize = if (s.remind) 28.sp else 20.sp, lineHeight = if (s.remind) 36.sp else 28.sp) }
            s.custom.filter { it.value.isNotBlank() }.forEach { Spacer(Modifier.height(12.dp)); Text(it.name, color = Soft, fontSize = 15.sp); Text(it.value, color = Color.White, fontSize = 20.sp) }
            if (s.contact.isNotBlank()) { Spacer(Modifier.height(18.dp)); Text(s.contact, color = Color.White, fontSize = 20.sp) }
            if (s.phone.isNotBlank()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ Share.call(context, s.phone) }, Modifier.height(52.dp)) { Icon(Icons.Rounded.Phone, null); Spacer(Modifier.width(8.dp)); Text("Call") }
                OutlinedButton({ Share.whatsapp(context, s, null, st.day) }, Modifier.height(52.dp)) { Icon(Icons.AutoMirrored.Rounded.Send, null); Spacer(Modifier.width(8.dp)); Text("WhatsApp") }
            }
            s.photo?.let { Spacer(Modifier.height(18.dp)); StopPhoto(vm, it, Modifier.fillMaxWidth().height(220.dp)) }
        }
        Text("Planned visit: ${Fmt.duration(s.visitMin * 60.0)}", color = Soft, fontSize = 17.sp, modifier = Modifier.padding(vertical = 10.dp))
        Button({ NavSession.done(); if (NavSession.state.value == null) vm.message = "That was the last stop. Your drives are in the km log." }, Modifier.fillMaxWidth().height(72.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) {
            Text(if (st.number < st.count) "Done, next stop" else "Done", fontSize = 24.sp, fontFamily = Sign)
        }
        TextButton(onLeave, Modifier.align(Alignment.CenterHorizontally)) { Text("All stops", color = Soft) }
    }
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
                    drawArc(color, 80f, 268f, false, Offset(38f, 36f), Size(124f, 124f), style = Stroke(20f))
                    head(160f, 126f, 176f, color, 0.8f)
                }
                Turn.ARRIVE -> { drawCircle(color, 70f, Offset(100f, 100f), style = Stroke(20f)); drawCircle(color, 28f, Offset(100f, 100f)) }
            }
        }
        if (turn == Turn.ROUNDABOUT && exit > 0) {
            val t = measure.measure(AnnotatedString("$exit"), TextStyle(fontFamily = Sign, fontSize = (62 * u).toSp(), color = color))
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
