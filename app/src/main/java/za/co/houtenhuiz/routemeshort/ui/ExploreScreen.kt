package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.data.Kind

private val about = mapOf(
    Kind.FUEL to "Filling stations", Kind.FOOD to "Restaurants and coffee", Kind.SLEEP to "Hotels and guest houses", Kind.FUN to "Attractions and museums",
    Kind.TRANSIT to "Stations, airports and buses", Kind.SHOPS to "Shops and malls", Kind.CASH to "ATMs and banks", Kind.WINE to "Tastings and cellars", Kind.HELP to "Hospitals, pharmacies and police",
)

/** Everything around you and for travelling: nearby places, tickets and saved places. */
@Composable
fun ExploreScreen(vm: AppViewModel) {
    val c = MaterialTheme.colorScheme
    LaunchedEffect(vm.here) { vm.weatherHere() }
    Page("Explore", null) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Raw(vm.town?.let { tr("Around you in {0}", it) } ?: tr("Around you"), Modifier.padding(horizontal = 22.dp), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
            Label("Tourist routes")
            Group {
                Line(Icons.Rounded.Landscape, "Scenic routes", "Garden Route, Route 62, Panorama Route and more", onClick = { vm.open(Screen.ScenicList) })
                Line(Icons.Rounded.WineBar, "Plan a wine day", "Pick wine farms in any area", onClick = { vm.open(Screen.WineDay) })
            }
            Label("Find nearby")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Kind.FUEL, Kind.FOOD, Kind.SLEEP, Kind.FUN, Kind.TRANSIT, Kind.SHOPS, Kind.CASH, Kind.HELP).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { k ->
                            Surface({ vm.open(Screen.NearbyView(k)) }, Modifier.weight(1f).height(132.dp), shape = RoundedCornerShape(20.dp), color = c.surfaceContainer, border = Hairline()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                    Badge(icon(k), size = 38)
                                    Column {
                                        Text(k.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(about[k].orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Label("Travelling")
            Group {
                Line(Icons.Rounded.DocumentScanner, "Scan a ticket or booking", "Flights, trains, buses and stays become booked stops", onClick = { vm.open(Screen.Scan()) })
                Line(Icons.Rounded.ConfirmationNumber, "Tickets and costs", "Fares, stays and slips you saved", onClick = { vm.open(Screen.Slips) })
                Line(Icons.Rounded.Bookmarks, "Saved places", "Clients and places you use often", onClick = { vm.open(Screen.PlacesView) })
            }
        }
    }
}
