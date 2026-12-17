package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import za.co.houtenhuiz.routemeshort.core.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dmy = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val dayName = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale.ENGLISH)
fun date(day: Long): String = LocalDate.ofEpochDay(day).format(dmy)
fun dateLong(day: Long): String = when (day - LocalDate.now().toEpochDay()) { 0L -> "Today, ${date(day)}"; 1L -> "Tomorrow, ${date(day)}"; else -> LocalDate.ofEpochDay(day).format(dayName) }
fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

@Composable
fun Page(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable () -> Unit = {}, body: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, actions = actions)
        }, bottomBar = bottom, content = body,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** One tappable line: icon, what it is, its value. */
@Composable
fun Line(icon: ImageVector, title: String, value: String? = null, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint); Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!value.isNullOrBlank()) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable
fun Toggle(icon: ImageVector, title: String, value: String? = null, on: Boolean, set: (Boolean) -> Unit) =
    Line(icon, title, value, onClick = { set(!on) }) { Spacer(Modifier.width(12.dp)); Switch(on, set) }

@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, pick: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        options.forEachIndexed { i, (v, t) ->
            SegmentedButton(selected == v, { pick(v) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(t, maxLines = 1) }
        }
    }
}

@Composable
fun Stepper(value: Int, step: Int, range: IntRange, text: (Int) -> String, set: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ set((value - step).coerceIn(range)) }) { Icon(Icons.Rounded.Remove, "Less") }
        Text(text(value), style = TimeStyle, modifier = Modifier.widthIn(min = 62.dp), textAlign = TextAlign.Center)
        IconButton({ set((value + step).coerceIn(range)) }) { Icon(Icons.Rounded.Add, "More") }
    }
}

@Composable
fun TimeDialog(title: String, initial: Int, onClear: (() -> Unit)? = null, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val s = rememberTimePickerState(initial / 60, initial % 60, true)
    AlertDialog(
        onDismiss, title = { Text(title, style = MaterialTheme.typography.titleMedium) }, text = { TimeInput(s) },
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
    confirmButton = { TextButton({ onYes(); onDismiss() }) { Text(yes) } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

@Composable
fun Notice(text: String, warn: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val ink = if (warn) c.onTertiaryContainer else c.onSecondaryContainer
    Row(
        modifier.fillMaxWidth().background(if (warn) c.tertiaryContainer else c.secondaryContainer, RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(14.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (warn) Icons.Rounded.WarningAmber else Icons.Rounded.Info, null, tint = ink)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = ink)
    }
}

fun window(from: Int?, to: Int?): String? = when {
    from != null && to != null && from == to -> "at ${Fmt.clockMin(from)}"
    from != null && to != null -> "${Fmt.clockMin(from)} to ${Fmt.clockMin(to)}"
    from != null -> "from ${Fmt.clockMin(from)}"
    to != null -> "before ${Fmt.clockMin(to)}"
    else -> null
}
