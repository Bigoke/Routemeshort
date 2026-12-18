package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.nav.NavSession
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

fun clockAt(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { "%02d:%02d".format(it.hour, it.minute) }
fun kmh(v: Double?): String = v?.let { "${Math.round(it)} km/h" } ?: "-"
/** "5 min later", "on time" or "12 min earlier". */
fun shift(sec: Double): String = if (Math.abs(sec) < 60) tr("as planned") else if (sec > 0) tr("{0} later", Fmt.duration(sec)) else tr("{0} earlier", Fmt.duration(-sec))

/** What happened on the road, next to what was planned. */
@Composable
fun ReportScreen(vm: AppViewModel, at: Screen.ReportView) {
    val trips by vm.store.trips.collectAsStateWithLifecycle(); val s by vm.store.settings.collectAsStateWithLifecycle()
    val t = trips.firstOrNull { it.id == at.tripId }; if (t == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val r = remember(t, at.day) { Reports.build(t, at.day, NavSession.dayStart(at.day)) }
    val context = LocalContext.current; val c = MaterialTheme.colorScheme; val car = s.car(t); val who = s.driver(t); val pale = Color(0xFFBFE6D6)
    Page("Travel report", { vm.back() }, bottom = {
        Row(Modifier.navigationBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cta("Excel", Modifier.weight(1f), Icons.Rounded.TableChart, soft = true) { Share.reportSheet(context, t, at.day, r, car, who) }
            Cta("Share PDF", Modifier.weight(1f), Icons.Rounded.IosShare) { Share.report(context, t, at.day, r, car, who) }
        }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.padding(16.dp, 4.dp).fillMaxWidth().background(SignFill, RoundedCornerShape(26.dp)).padding(22.dp)) {
                Raw(date(at.day) + (if (r.started != null && r.finished != null) "\u2002·\u2002" + tr("{0} to {1}", clockAt(r.started), clockAt(r.finished)) else ""), color = pale, style = MaterialTheme.typography.bodyMedium)
                Raw(t.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(Fmt.km(r.meters) to "distance", kmh(r.average) to "average", kmh(r.top) to "top speed").forEach { (v, l) -> Column { Raw(v, color = Color.White, style = MaterialTheme.typography.titleLarge); Text(l, color = pale, style = MaterialTheme.typography.bodySmall) } }
                }
            }
            if (r.open.isNotEmpty()) Notice(if (r.open.size == 1) "1 stop is still open, so this report isn't final." else tr("{0} stops are still open, so this report isn't final.", r.open.size), true, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp))

            Label("Planned and actual")
            Group {
                Versus("Driving time", r.planDrive, r.drive, Fmt::duration); Versus("Time at stops", r.planVisit, r.visit, Fmt::duration); Versus("Distance", r.planMeters, r.meters, Fmt::km)
            }
            Label("The day")
            Group {
                Line(Icons.Rounded.CheckCircle, "Stops visited", tr("{0} of {1}", r.visited, r.planStops) + if (r.skipped.isNotEmpty()) ", " + tr("{0} skipped", r.skipped.size) else "")
                r.started?.let { b -> val late = (b - NavSession.dayStart(at.day)) / 1000.0 - t.departMin * 60; Line(Icons.Rounded.TripOrigin, "Departure", clockAt(b) + ". " + tr("Planned {0}, {1}", Fmt.clockMin(t.departMin), shift(late))) }
                if (r.judged > 0) Line(Icons.Rounded.Schedule, "On time", tr("{0} of {1}. Within the arrival window, or at most 10 minutes after the plan.", r.onTime, r.judged))
                r.out?.let { Line(Icons.Rounded.Timelapse, "Total time out", Fmt.duration(it)) }
                if (r.moving > 0) { Line(Icons.Rounded.Speed, "Average while moving", kmh(r.movingAverage)); Line(Icons.Rounded.Traffic, "Standing still on the road", Fmt.duration(r.standing)) }
                if (r.over >= 5) Line(Icons.Rounded.Warning, "Above a known speed limit", tr("{0}, counted from 5 km/h over", if (r.over < 60) "${r.over.toInt()} s" else Fmt.duration(r.over)))
                car?.cost(r.meters)?.let { m -> Line(Icons.Rounded.LocalGasStation, "Fuel, estimated", "%.1f %s, R%.0f".format(Locale.US, car.used(r.meters), if (car.fuel == Fuel.ELECTRIC) "kWh" else "l", m)) }
                r.slowest?.let { l -> Line(Icons.Rounded.HourglassBottom, "Longest delay at a stop", tr("{0}, {1} longer than planned", l.stop.name, Fmt.duration(l.visit!! - l.planVisit))) }
            }
            Label("Driver and vehicle")
            Group { WhoAndWhat(vm, t.mode, t.vehicle, t.driver, true, {}, { v -> vm.editTrip(t.id, false) { it.copy(vehicle = v) } }, { v -> vm.editTrip(t.id, false) { it.copy(driver = v) } }) }
            Label("Stop by stop")
            r.legs.forEachIndexed { i, l ->
                Surface(Modifier.fillMaxWidth().padding(16.dp, 4.dp), MaterialTheme.shapes.large, c.surfaceContainer, border = Hairline()) {
                    Column(Modifier.padding(18.dp, 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Raw(if (l.end) tr("Back at {0}", l.stop.name) else "${l.number}. ${l.stop.name}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Raw(l.arrived?.let { clockAt(it) } ?: "-", style = TimeStyle)
                        }
                        if (l.arrived == null) Text("Not visited yet", color = c.onSurfaceVariant)
                        else {
                            l.planArrive?.let { p -> Raw(tr("Planned {0}, {1}", clockAt(p), shift(l.diff!!)), color = if (l.onTime(NavSession.dayStart(at.day)) == false) c.error else c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                            Spacer(Modifier.height(8.dp))
                            if (l.drive != null) Raw(listOfNotNull(Fmt.km(l.meters ?: 0.0), tr("{0} on the road", Fmt.duration(l.drive)) + (l.planDrive?.let { " (" + tr("plan {0}", Fmt.duration(it)) + ")" } ?: "")).joinToString("\u2002·\u2002"), style = MaterialTheme.typography.bodyMedium)
                            if (l.average != null) Raw(tr("Average {0}, top {1}", kmh(l.average), kmh(l.run?.top)), style = MaterialTheme.typography.bodyMedium)
                            l.visit?.let { v -> Raw(tr("{0} at the stop", Fmt.duration(v)) + " (" + tr("plan {0}", Fmt.duration(l.planVisit)) + ")", style = MaterialTheme.typography.bodyMedium) }
                            if (!l.end) TextButton({ vm.newInvoice(l, r.legs.take(i).lastOrNull { it.arrived != null }?.stop?.name ?: t.start?.name ?: tr("start"), at.day) }, contentPadding = PaddingValues(0.dp)) { Text("Make an invoice") }
                        }
                    }
                }
            }
            Text("Speeds and distances come from the phone's GPS and can differ a little from the car's own meter.", Modifier.padding(24.dp, 14.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

/** Two bars on one scale: grey for the plan, green for what happened. */
@Composable
private fun Versus(title: String, plan: Double, real: Double, text: (Double) -> String) {
    val c = MaterialTheme.colorScheme; val most = maxOf(plan, real, 1.0)
    Column(Modifier.padding(18.dp, 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall); Spacer(Modifier.height(8.dp))
        for ((name, v, color) in listOf(Triple("Planned", plan, c.outline), Triple("Actual", real, c.primary))) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.width(66.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            Box(Modifier.weight(1f).height(12.dp)) { Box(Modifier.fillMaxWidth((v / most).toFloat().coerceIn(0.01f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color)) }
            Raw(text(v), Modifier.width(92.dp).padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
        }
    }
}
