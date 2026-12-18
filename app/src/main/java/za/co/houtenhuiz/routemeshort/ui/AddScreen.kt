package za.co.houtenhuiz.routemeshort.ui

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import za.co.houtenhuiz.routemeshort.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Hit

@Composable
fun AddScreen(vm: AppViewModel, s: Screen.Add) {
    val trips by vm.store.trips.collectAsStateWithLifecycle()
    val added = trips.firstOrNull { it.id == s.tripId }?.stops.orEmpty()
    val c = MaterialTheme.colorScheme; val context = LocalContext.current; val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf(s.query) }
    var hits by remember { mutableStateOf(vm.geocoding.saved("")) }
    var state by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var paste by remember { mutableStateOf(false) }
    val many = s.target == Purpose.STOP
    val focus = remember { FocusRequester() }; val keys = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { delay(150); if (s.query.isBlank()) runCatching { focus.requestFocus() } }
    LaunchedEffect(q, retry) {
        if (q.isBlank()) { hits = vm.geocoding.saved(""); state = ""; return@LaunchedEffect }
        hits = vm.geocoding.saved(q)
        delay(350); state = "busy"
        try { hits = vm.geocoding.search(q, vm.here); state = if (hits.isEmpty()) "none" else "" }
        catch (e: CancellationException) { throw e } catch (e: Exception) { state = "failed" }
    }
    fun choose(h: Hit) { vm.pick(s.tripId, s.target, h); if (many) q = "" else vm.back() }
    fun map() { keys?.hide(); vm.open(Screen.Pin(s.tripId, null, s.target, vm.here)) }

    var sheet by remember { mutableStateOf<List<PlaceParser.Line>>(emptyList()) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch { sheet = vm.readSheet(u); if (sheet.isEmpty()) vm.message = "No addresses were found in that file. Put the addresses in a column called Address." else paste = true }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
    }
    val contact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.data?.let { uri ->
            context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS), null, null, null)?.use {
                if (it.moveToFirst()) q = it.getString(0).orEmpty().replace('\n', ' ').trim()
            }
        }
    }
    val title = when (s.target) { Purpose.STOP -> "Add stops"; Purpose.START -> "Start point"; Purpose.END -> "End point"; Purpose.HOME -> "Usual start point" }
    Page(title, { vm.back() }, bottom = {
        if (many && added.isNotEmpty()) Surface(color = c.surfaceContainer, shadowElevation = 10.dp) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Raw(stops(added.size), style = MaterialTheme.typography.titleMedium)
                    Raw(tr("Last: {0}", added.last().name), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton({ vm.removeStop(s.tripId!!, added.last().id) }) { Text("Undo") }
                Button({ vm.back() }) { Text("Done") }
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            TextField(
                q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).testTag("search"), singleLine = true,
                placeholder = { Text("Address, place or Maps link") }, shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = c.surfaceVariant, unfocusedContainerColor = c.surfaceVariant),
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Rounded.Close, "Clear") }
                    else IconButton({
                        runCatching { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-ZA")) }
                            .onFailure { vm.message = "Voice input isn't available on this phone." }
                    }) { Icon(Icons.Rounded.Mic, "Speak an address") }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keys?.hide() }),
            )
            Box(Modifier.fillMaxWidth().height(8.dp).padding(horizontal = 16.dp), Alignment.Center) { if (state == "busy") LinearProgressIndicator(Modifier.fillMaxWidth()) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (q.isBlank()) {
                    item {
                        Column {
                            Line(Icons.Rounded.Map, "Pick on the map", onClick = { map() })
                            if (many) Line(Icons.Rounded.ContentPaste, "Paste a list", "One address per line", onClick = { paste = true })
                            if (many) Line(Icons.Rounded.TableChart, "Import from Excel or CSV", "Address, name, phone and times in columns", onClick = { runCatching { file.launch(arrayOf("*/*")) } })
                            if (many) Line(Icons.Rounded.LocalGasStation, "Nearby places", "Fuel, food, sleep, things to do, transport", onClick = { vm.open(Screen.NearbyView(za.co.houtenhuiz.routemeshort.data.Kind.FUEL)) })
                            if (s.target == Purpose.STOP) Line(Icons.Rounded.ConfirmationNumber, "Scan a ticket or booking", "A train, bus or flight, a hotel or an appointment, with its booked time", onClick = { vm.open(Screen.Scan(s.tripId)) })
                            Line(Icons.Rounded.Contacts, "From contacts", onClick = {
                                runCatching { contact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI)) }.onFailure { vm.message = "No contacts app was found." }
                            })
                            vm.here?.let { h -> Line(Icons.Rounded.MyLocation, "Where I am now", onClick = { scope.launch { choose(vm.geocoding.named(h)) } }) }
                        }
                    }
                    if (hits.isNotEmpty()) item { Label("Saved places") }
                }
                item { if (hits.isNotEmpty()) Spacer(Modifier.height(4.dp)) }
                items(hits) { h ->
                    val d = vm.here?.let { Geo.distance(it, h.pos) }
                    Line(
                        if (h.saved != null) Icons.Rounded.Bookmark else Icons.Rounded.Place, h.name, raw = true, value =
                        listOfNotNull(h.address.ifBlank { null }, d?.let { Fmt.km(it) }).joinToString("\u2002·\u2002"), tint = if (h.approx) c.tertiary else c.primary, onClick = { choose(h) },
                    ) { if (h.approx) Text("Street only", style = MaterialTheme.typography.bodySmall, color = c.tertiary) }
                }
                if (state == "none") item {
                    Column(Modifier.padding(20.dp)) {
                        Raw(tr("Nothing found for “{0}”", q), style = MaterialTheme.typography.titleMedium)
                        Text("Add the town, or leave out the house number. You can also pick the spot on the map.", color = c.onSurfaceVariant)
                        TextButton({ map() }) { Text("Pick on the map") }
                    }
                }
                if (state == "failed") item {
                    Column(Modifier.padding(20.dp)) { Text("Couldn't reach the address search. Check your connection.", color = c.onSurfaceVariant); TextButton({ retry++ }) { Text("Try again") } }
                }
            }
        }
    }
    if (paste) PasteSheet(vm, s.tripId!!, sheet) { paste = false; sheet = emptyList() }
}

@Composable
private fun PasteSheet(vm: AppViewModel, tripId: String, given: List<PlaceParser.Line>, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var at by remember { mutableStateOf<Int?>(null) }
    var found by remember { mutableStateOf<List<AppViewModel.Pasted>?>(null) }
    val scope = rememberCoroutineScope(); val c = MaterialTheme.colorScheme
    val lines = remember(text, given) { given.ifEmpty { PlaceParser.lines(text) } }
    LaunchedEffect(given) { if (given.isNotEmpty() && at == null) { at = 0; found = vm.lookUp(given) { at = it } } }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(20.dp, 0.dp, 20.dp, 20.dp)) {
            val f = found
            if (f == null) {
                Text(if (given.isEmpty()) "Paste a list" else "Finding your addresses", style = MaterialTheme.typography.titleLarge)
                Text(if (given.isEmpty()) "One address per line. To add a name and phone: address | name | phone" else "This takes about a second for each address.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                if (given.isEmpty()) OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp).testTag("paste"), enabled = at == null)
                Spacer(Modifier.height(14.dp))
                if (at != null) LinearProgressIndicator({ (at ?: 0) / lines.size.coerceAtLeast(1).toFloat() }, Modifier.fillMaxWidth())
                else Button({ at = 0; scope.launch { found = vm.lookUp(lines) { at = it } } }, Modifier.fillMaxWidth().height(52.dp), enabled = lines.isNotEmpty()) {
                    Text(if (lines.isEmpty()) "Find addresses" else if (lines.size == 1) "Find 1 address" else tr("Find {0} addresses", lines.size))
                }
            } else {
                val ok = f.count { it.hit != null }; val doubt = f.count { it.hit?.approx == true }
                Text(tr("Found {0} of {1}", ok, f.size), style = MaterialTheme.typography.titleLarge)
                if (doubt > 0) Text(tr("{0} matched only to the street. Check the pins marked orange.", stops(doubt)), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f, false).heightIn(max = 380.dp)) {
                    items(f) { p ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Raw(p.line.address, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.hit?.let { listOf(it.name, it.address).filter { x -> x.isNotBlank() }.joinToString(", ") } ?: "Not found", style = MaterialTheme.typography.bodySmall,
                                color = if (p.hit == null) c.error else if (p.hit.approx) c.tertiary else c.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button({ vm.addAll(tripId, f); onClose() }, Modifier.fillMaxWidth().height(52.dp), enabled = ok > 0) { Text(tr("Add {0}", stops(ok))) }
                if (ok < f.size && given.isEmpty()) TextButton({ text = f.filter { it.hit == null }.joinToString("\n") { it.line.address }; vm.addAll(tripId, f); found = null; at = null }, Modifier.fillMaxWidth()) { Text("Add these and fix the rest") }
            }
        }
    }
}

@Composable
fun PinScreen(vm: AppViewModel, s: Screen.Pin) {
    var at by remember { mutableStateOf(s.at) }
    Page(if (s.stopId != null) "Move the pin" else "Pick a place", { vm.back() }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            MapPane(Modifier.fillMaxSize(), here = vm.here, center = s.at, zoom = if (s.stopId != null) 17.0 else 14.0, onMove = { at = it })
            // The tip of the pin sits on the middle of the map
            Icon(Icons.Rounded.Place, null, Modifier.align(Alignment.Center).offset(y = (-22).dp).size(52.dp), tint = if (LocalDark.current) Color.White else SignGreen)
            Button({ at?.let { vm.pinDone(s, it) } }, Modifier.align(Alignment.BottomCenter).padding(20.dp, 28.dp).fillMaxWidth().height(52.dp), enabled = at != null) { Text("Use this spot") }
        }
    }
}
