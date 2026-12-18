package za.co.houtenhuiz.routemeshort.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.core.Fmt
import za.co.houtenhuiz.routemeshort.data.Kind
import za.co.houtenhuiz.routemeshort.data.Nearby
import za.co.houtenhuiz.routemeshort.data.Spot
import za.co.houtenhuiz.routemeshort.nav.NavSession

/** Fuel, food, shops and beds around the phone, each one tap away from being a stop. */
@Composable
fun NearbyScreen(vm: AppViewModel, s: Screen.NearbyView) {
    var kind by remember { mutableStateOf(s.kind) }; var pick by remember { mutableStateOf<Spot?>(null) }; var retry by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<Spot>?>(null) }; var failed by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme; val here = vm.here
    LaunchedEffect(Unit) { if (vm.town == null) vm.locate() }
    LaunchedEffect(kind, here != null, retry) {
        found = null; failed = false
        if (here == null) return@LaunchedEffect
        // Two sources: the quick list first, then the fuller one with phone numbers and hours when its server answers
        try { found = withContext(Dispatchers.IO) { Nearby.quick(kind, here) }.ifEmpty { null } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        try { withContext(Dispatchers.IO) { Nearby.find(kind, here) }.let { if (it.isNotEmpty() || found == null) found = it } } catch (e: CancellationException) { throw e } catch (e: Exception) { if (found == null) failed = true }
    }
    Page("Nearby", if (vm.stack.size > 1) ({ vm.back() }) else null) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            vm.town?.let { Raw(tr("Around you in {0}", it), Modifier.padding(horizontal = 20.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kind.entries.forEach { k ->
                    val on = k == kind
                    Surface({ kind = k }, shape = RoundedCornerShape(14.dp), color = if (on) c.primary else c.surfaceContainer, contentColor = if (on) c.onPrimary else c.onSurface, border = if (on) null else Hairline()) {
                        Row(Modifier.padding(14.dp, 11.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon(k), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(k.label, style = MaterialTheme.typography.titleSmall) }
                    }
                }
            }
            val l = found
            if (here != null) MapPane(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(190.dp).clip(MaterialTheme.shapes.large), l.orEmpty().take(25).mapIndexed { i, x -> Marker("$i", "${i + 1}", x.pos, c.primary.toArgb(), c.onPrimary.toArgb()) }, here = here, center = here, zoom = 12.5, fit = l?.take(8)?.map { it.pos }, padding = 34, onTap = { pick = l?.getOrNull(it.toInt()) })
            when {
                here == null -> Text("Allow location, so the app can look around you.", Modifier.padding(24.dp), color = c.onSurfaceVariant)
                failed -> Column(Modifier.padding(24.dp)) { Text("Couldn't reach the places service. Check your connection.", color = c.onSurfaceVariant); TextButton({ retry++ }) { Text("Try again") } }
                l == null -> Column(Modifier.padding(24.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(12.dp)); Text("Looking around you", color = c.onSurfaceVariant) }
                l.isEmpty() -> Text("Nothing found within 50 km.", Modifier.padding(24.dp), color = c.onSurfaceVariant)
                else -> LazyColumn(contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)) {
                    items(l.take(80).withIndex().toList()) { (i, x) ->
                        Row(Modifier.fillMaxWidth().clickable { pick = x }.padding(20.dp, 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).background(c.primaryContainer, RoundedCornerShape(11.dp)), Alignment.Center) { Raw("${i + 1}", style = MaterialTheme.typography.titleSmall, color = c.onPrimaryContainer) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Raw(x.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Raw(listOf(tr(x.type), x.address).filter { it.isNotBlank() && it != x.name }.joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(10.dp)); Raw(Fmt.km(x.meters), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
    pick?.let { x -> SpotSheet(vm, x) { pick = null } }
}

@Composable
private fun SpotSheet(vm: AppViewModel, x: Spot, onClose: () -> Unit) {
    val context = LocalContext.current; val c = MaterialTheme.colorScheme
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = c.surfaceContainer) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Raw(x.name, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
            Raw(listOf(tr(x.type), Fmt.km(x.meters), x.address).filter { it.isNotBlank() }.joinToString("\u2002·\u2002"), Modifier.padding(horizontal = 20.dp), color = c.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            if (x.hours.isNotBlank()) Line(Icons.Rounded.Schedule, x.hours, "Opening hours", raw = true)
            if (x.phone.isNotBlank()) Line(Icons.Rounded.Phone, x.phone, "Call", raw = true, onClick = { Share.call(context, x.phone) })
            if (x.web.isNotBlank()) Line(Icons.Rounded.Language, "Website", onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in x.web) x.web else "https://" + x.web))) } })
            Column(Modifier.padding(20.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Cta(if (NavSession.state.value != null) "Go there next" else "Make it the next stop", Modifier.fillMaxWidth(), Icons.Rounded.Navigation) { onClose(); vm.addNearby(x, true) }
                Cta("Add it and let me optimise", Modifier.fillMaxWidth(), Icons.Rounded.Add, soft = true) { onClose(); vm.addNearby(x, false) }
            }
        }
    }
}
