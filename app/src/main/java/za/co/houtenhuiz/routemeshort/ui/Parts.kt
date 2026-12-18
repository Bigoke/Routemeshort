package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import za.co.houtenhuiz.routemeshort.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val dmy = DateTimeFormatter.ofPattern("dd/MM/yyyy")
fun date(day: Long): String = LocalDate.ofEpochDay(day).format(dmy)
fun dateLong(day: Long): String = when (day - LocalDate.now().toEpochDay()) {
    0L -> tr("Today") + ", " + date(day); 1L -> tr("Tomorrow") + ", " + date(day)
    else -> tr(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[LocalDate.ofEpochDay(day).dayOfWeek.value - 1]) + " " + date(day)
}
fun stops(n: Int) = if (n == 1) tr("1 stop") else tr("{0} stops", n)

/** Interface text: shown in the chosen language. Names and addresses use [Raw] so they are never translated. */
@Composable
fun Text(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip, maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current,
) = Raw(tr(text), modifier, color, fontSize, fontWeight, fontFamily, textAlign, lineHeight, overflow, maxLines, style)

@Composable
fun Raw(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip, maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(text, modifier, color, fontSize, null, fontWeight, fontFamily, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, maxLines = maxLines, style = style)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable () -> Unit = {}, body: @Composable (PaddingValues) -> Unit) {
    val c = MaterialTheme.colorScheme
    val top = onBack == null
    // Main tabs get a large title that folds into the bar as you scroll, inner pages a plain bar that lifts
    val scroll = if (top) TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState()) else TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = c.surface, scrolledContainerColor = c.surfaceContainer)
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (top) LargeTopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, actions = actions, colors = colors, scrollBehavior = scroll)
            else TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onBack!!) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) } }, actions = actions, colors = colors, scrollBehavior = scroll)
        }, bottomBar = bottom, content = body, contentWindowInsets = if (top) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) =
    Raw(tr(text).uppercase(), modifier.padding(start = 26.dp, end = 24.dp, top = 26.dp, bottom = 8.dp), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.9f, androidx.compose.ui.unit.TextUnitType.Sp)), color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Related lines on one white card. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer, border = Hairline()) { Column(Modifier.padding(vertical = 4.dp), content = content) }

/** The thin edge on cards in the light look; dark cards stand out without one. */
@Composable
fun Hairline(): BorderStroke? = if (LocalDark.current) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Badge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, back: Color = MaterialTheme.colorScheme.primaryContainer, size: Int = 40) =
    Box(Modifier.size(size.dp).background(back, RoundedCornerShape((size * 0.32f).dp)), Alignment.Center) { Icon(icon, null, Modifier.size((size * 0.55f).dp), tint = tint) }

/** One tappable line: icon on a soft tile, what it is, its value, and an arrow when it opens something. Set [raw] when the title is the user's own text. */
@Composable
fun Line(icon: ImageVector, title: String, value: String? = null, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: (() -> Unit)? = null, raw: Boolean = false, trailing: @Composable (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val plain = tint == c.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 62.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(if (plain) c.primaryContainer else tint.copy(alpha = 0.13f), RoundedCornerShape(12.dp)), Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (plain) c.primary else tint)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Raw(if (raw) title else tr(title), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
            if (!value.isNullOrBlank()) Raw(tr(value), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
        if (trailing != null) trailing()
        else if (onClick != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(22.dp), tint = c.outline)
    }
}

@Composable
fun Toggle(icon: ImageVector, title: String, value: String? = null, on: Boolean, set: (Boolean) -> Unit) =
    Line(icon, title, value, onClick = { set(!on) }) { Spacer(Modifier.width(12.dp)); Switch(on, set) }

@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, pick: (T) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp).background(c.surfaceContainerHighest, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (v, t) ->
            val on = v == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) c.primary else Color.Transparent).clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { pick(v) }.heightIn(min = 44.dp).padding(horizontal = 4.dp), Alignment.Center) {
                Text(t, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = if (on) c.onPrimary else c.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun Stepper(value: Int, step: Int, range: IntRange, text: (Int) -> String, set: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ set((value - step).coerceIn(range)) }) { Icon(Icons.Rounded.Remove, tr("Less")) }
        Raw(text(value), style = TimeStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)), modifier = Modifier.widthIn(min = 58.dp), textAlign = TextAlign.Center)
        IconButton({ set((value + step).coerceIn(range)) }) { Icon(Icons.Rounded.Add, tr("More")) }
    }
}

@Composable
fun Cta(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, soft: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Button(onClick, modifier.height(56.dp), enabled, RoundedCornerShape(16.dp), if (soft) ButtonDefaults.buttonColors(c.secondaryContainer, c.onSecondaryContainer) else ButtonDefaults.buttonColors(), contentPadding = PaddingValues(horizontal = 16.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, maxLines = 1, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun TimeDialog(title: String, initial: Int, onClear: (() -> Unit)? = null, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val s = rememberTimePickerState(initial / 60, initial % 60, true)
    AlertDialog(
        onDismiss, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { TimeInput(s) },
        confirmButton = { TextButton({ onPick(s.hour * 60 + s.minute); onDismiss() }) { Text("Set") } },
        dismissButton = { Row { if (onClear != null) TextButton({ onClear(); onDismiss() }) { Text("Remove") }; TextButton(onDismiss) { Text("Cancel") } } },
    )
}

@Composable
fun DateDialog(initial: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val s = rememberDatePickerState(LocalDate.ofEpochDay(initial).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(onDismiss, confirmButton = {
        TextButton({ s.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) }; onDismiss() }) { Text("Set") }
    }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } }) { DatePicker(s, showModeToggle = false) }
}

@Composable
fun AskDialog(title: String, text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismiss, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { Text(text) },
    confirmButton = { TextButton({ onDismiss(); onYes() }) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

@Composable
fun InputDialog(title: String, initial: String, hint: String, yes: String, onDismiss: () -> Unit, onYes: (String) -> Unit) {
    var t by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(0, initial.length))) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(120); runCatching { focus.requestFocus() } }
    AlertDialog(onDismiss, title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { OutlinedTextField(t, { t = it }, Modifier.then(androidx.compose.ui.Modifier.focusRequester(focus)), label = { Text(hint) }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)) },
        confirmButton = { TextButton({ if (t.text.isNotBlank()) { onDismiss(); onYes(t.text.trim()) } }) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun Notice(text: String, warn: Boolean, modifier: Modifier = Modifier, icon: ImageVector = if (warn) Icons.Rounded.WarningAmber else Icons.Rounded.Info, onClick: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val ink = if (warn) c.onTertiaryContainer else c.onSecondaryContainer
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (warn) c.tertiaryContainer else c.surfaceContainer)
            .then(if (warn) Modifier else Hairline()?.let { Modifier.border(it, RoundedCornerShape(18.dp)) } ?: Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).background(if (warn) c.tertiary.copy(alpha = 0.16f) else c.primaryContainer, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(19.dp), tint = if (warn) c.tertiary else c.primary) }
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (warn) ink else c.onSurface)
        if (onClick != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = if (warn) ink else c.outline)
    }
}

fun window(from: Int?, to: Int?): String? = when {
    from != null && to != null && from == to -> tr("at {0}", Fmt.clockMin(from))
    from != null && to != null -> tr("{0} to {1}", Fmt.clockMin(from), Fmt.clockMin(to))
    from != null -> tr("from {0}", Fmt.clockMin(from))
    to != null -> tr("before {0}", Fmt.clockMin(to))
    else -> null
}

fun icon(s: Sky): ImageVector = when (s) {
    Sky.CLEAR -> Icons.Rounded.WbSunny; Sky.CLOUD -> Icons.Rounded.Cloud; Sky.FOG -> Icons.Rounded.Dehaze; Sky.DRIZZLE -> Icons.Rounded.Grain
    Sky.RAIN -> Icons.Rounded.WaterDrop; Sky.SNOW -> Icons.Rounded.AcUnit; Sky.STORM -> Icons.Rounded.Thunderstorm
}

fun icon(d: Danger): ImageVector = when (d) {
    Danger.HAIL, Danger.STORM -> Icons.Rounded.Thunderstorm; Danger.SNOW, Danger.ICE, Danger.COLD -> Icons.Rounded.AcUnit; Danger.HEAVY_RAIN -> Icons.Rounded.WaterDrop
    Danger.GALE, Danger.WIND -> Icons.Rounded.Air; Danger.FOG -> Icons.Rounded.Dehaze; Danger.HEAT -> Icons.Rounded.DeviceThermostat
}

/** The shape of a route, drawn from start to finish. Without a route it shows a small example. */
@Composable
fun RouteArt(line: List<LatLng>, dots: List<LatLng>, color: Color, modifier: Modifier, width: Float = 4f, node: Color = color, hole: Color = Color.Transparent) {
    val grow = remember(line.size, dots.size) { Animatable(0f) }
    LaunchedEffect(line.size, dots.size) { grow.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val all = line.ifEmpty { dots }
        if (all.size < 2) return@Canvas
        val k = Math.cos(Math.toRadians(all[0].lat))
        val x0 = all.minOf { it.lng }; val x1 = all.maxOf { it.lng }; val y0 = all.minOf { it.lat }; val y1 = all.maxOf { it.lat }
        val pad = 9.dp.toPx()
        val s = minOf((size.width - 2 * pad) / ((x1 - x0) * k).coerceAtLeast(1e-6), (size.height - 2 * pad) / (y1 - y0).coerceAtLeast(1e-6)).toFloat()
        val ox = (size.width - ((x1 - x0) * k * s).toFloat()) / 2; val oy = (size.height - ((y1 - y0) * s).toFloat()) / 2
        fun at(p: LatLng) = Offset(ox + ((p.lng - x0) * k * s).toFloat(), oy + ((y1 - p.lat) * s).toFloat())
        val path = Path().apply { all.forEachIndexed { i, p -> val o = at(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        val m = PathMeasure().apply { setPath(path, false) }
        val part = Path(); m.getSegment(0f, m.length * grow.value, part, true)
        drawPath(path, color.copy(alpha = color.alpha * 0.18f), style = Stroke(width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(part, color, style = Stroke(width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        dots.forEachIndexed { i, p -> if (grow.value >= i / dots.size.toFloat()) { drawCircle(node, (width * 1.35f).dp.toPx(), at(p)); if (hole != Color.Transparent) drawCircle(hole, (width * 0.65f).dp.toPx(), at(p)) } }
    }
}

/** A made-up winding route for empty screens. */
val sampleLine = listOf(0.0 to 0.0, .5 to .9, 1.2 to 1.0, 1.7 to .4, 2.4 to .2, 3.0 to .9, 3.2 to 1.7, 4.1 to 2.0).map { LatLng(it.second * 0.6, it.first) }
val sampleDots = listOf(sampleLine[0], sampleLine[2], sampleLine[4], sampleLine[7])

@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(28.dp)) {
    RouteArt(sampleLine, sampleDots, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().height(130.dp), 5f, hole = MaterialTheme.colorScheme.surface)
    Spacer(Modifier.height(24.dp)); Text(title, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp)); Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(22.dp)); action()
}
