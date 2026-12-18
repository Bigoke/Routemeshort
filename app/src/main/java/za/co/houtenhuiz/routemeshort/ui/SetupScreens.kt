package za.co.houtenhuiz.routemeshort.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.Purpose
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.Screen
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*

private val Pale = Color(0xFFBFE6D6)

/** The first thing a new user sees: set the app up, or go straight to planning. */
@Composable
fun Welcome(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(SignFill)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                Row(Modifier.background(Color.White.copy(alpha = .12f), CircleShape).padding(4.dp)) {
                    for ((l, t) in listOf(AppLang.ENGLISH to "English", AppLang.AFRIKAANS to "Afrikaans")) {
                        val on = s.lang == l
                        Raw(t, Modifier.background(if (on) Color.White else Color.Transparent, CircleShape).clickable { vm.store.editSettings { it.copy(lang = l, voice = if (l == AppLang.AFRIKAANS) Voice.AFRIKAANS else Voice.ENGLISH) } }.padding(16.dp, 8.dp),
                            color = if (on) Color(0xFF00513B) else Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
            Box(Modifier.size(112.dp).shadow(24.dp, RoundedCornerShape(32.dp)).background(Color(0xFF00694B), RoundedCornerShape(32.dp)).border(1.dp, Color.White.copy(alpha = .25f), RoundedCornerShape(32.dp)), Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(150.dp))
            }
            Spacer(Modifier.height(30.dp))
            Text("Welcome to", color = Pale, style = MaterialTheme.typography.titleMedium)
            Raw("Route Me Short", color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Every stop of your day, the shortest way round.", color = Pale, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(32.dp))
            for ((i, t) in listOf(
                Icons.Rounded.Route to "Any number of stops, put in the best order",
                Icons.Rounded.Navigation to "Calm navigation with a time for every stop",
                Icons.AutoMirrored.Rounded.MenuBook to "Logbook, reports and invoices made for you",
            )) Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Color.White.copy(alpha = .14f), CircleShape), Alignment.Center) { Icon(i, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(16.dp)); Text(t, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.weight(1f).heightIn(min = 32.dp))
            Button({ vm.startSetup() }, Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(Color.White, Color(0xFF00513B))) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Set up the app", fontSize = 18.sp, fontWeight = FontWeight.Bold); Text("About two minutes", style = MaterialTheme.typography.labelMedium) }
            }
            TextButton({ vm.justPlan() }, Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp)) { Text("Just plan for now", color = Color.White, fontSize = 17.sp) }
            Text("You can set everything up later in Settings.", Modifier.fillMaxWidth(), color = Pale, style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.studio_logo), "Houtenhuiz Development Studio logo", Modifier.size(22.dp)); Spacer(Modifier.width(10.dp))
                Raw("Houtenhuiz Development Studio", color = Pale, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private class Step(val icon: ImageVector, val title: String, val text: String)
private val steps = listOf(
    Step(Icons.Rounded.WavingHand, "About you", "Your name appears on reports, logbooks and messages to clients."),
    Step(Icons.Rounded.Home, "Where you start", "Routes begin here unless you choose another start point."),
    Step(Icons.Rounded.DirectionsCar, "Your vehicle", "For fuel costs and the SARS logbook. You can add more vehicles later."),
    Step(Icons.Rounded.Navigation, "On the road", "How navigation talks to you while you drive."),
    Step(Icons.Rounded.Business, "Your business", "Only needed if you bill clients for travel and time."),
    Step(Icons.Rounded.VerifiedUser, "Permissions", "Allow what the app needs. You can change this later in the phone's settings."),
)

/** A few short steps, each one can be skipped. */
@Composable
fun SetupScreen(vm: AppViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle(); val c = MaterialTheme.colorScheme; val k = vm.setupStep.coerceIn(steps.indices); val last = k == steps.lastIndex
    Page(tr("Step {0} of {1}", k + 1, steps.size), { if (k > 0) vm.setupStep-- else vm.back() }, actions = { TextButton({ vm.finishSetup(false) }) { Text("Skip setup") } }, bottom = {
        Row(Modifier.navigationBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (last) { Cta("Finish", Modifier.weight(1f), soft = true) { vm.finishSetup(false) }; Cta("Plan a route", Modifier.weight(1f), Icons.Rounded.Add) { vm.finishSetup(true) } }
            else { Cta("Later", Modifier.weight(1f), soft = true) { vm.setupStep++ }; Cta("Next", Modifier.weight(1f), Icons.AutoMirrored.Rounded.ArrowForward) { vm.setupStep++ } }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(20.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.indices.forEach { i -> Box(Modifier.weight(1f).height(5.dp).background(if (i <= k) c.primary else c.surfaceContainerHighest, CircleShape)) }
            }
            AnimatedContent(k, label = "step", transitionSpec = { (slideInHorizontally(tween(260)) { if (targetState > initialState) it / 5 else -it / 5 } + fadeIn(tween(260))) togetherWith fadeOut(tween(120)) }) { i ->
                Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    Row(Modifier.padding(20.dp, 24.dp, 20.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) { Badge(steps[i].icon, size = 52); Spacer(Modifier.width(16.dp)); Text(steps[i].title, style = MaterialTheme.typography.headlineMedium) }
                    Text(steps[i].text, Modifier.padding(24.dp, 4.dp, 24.dp, 16.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    when (i) {
                        0 -> AboutYou(vm, s); 1 -> Start(vm, s); 2 -> Car(vm, s); 3 -> Road(vm, s); 4 -> Firm(vm, s); else -> Allow(vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutYou(vm: AppViewModel, s: Settings) {
    val me = s.me
    fun set(f: (Driver) -> Driver) = if (me == null) { val d = f(Driver()); vm.store.editSettings { it.copy(drivers = it.drivers + d, mainDriver = d.id) } } else vm.store.editDriver(me.id, f)
    Label("Language"); Group { Choice(listOf(AppLang.ENGLISH to "English", AppLang.AFRIKAANS to "Afrikaans"), s.lang) { v -> vm.store.editSettings { it.copy(lang = v, voice = if (v == AppLang.AFRIKAANS) Voice.AFRIKAANS else Voice.ENGLISH) } } }
    Spacer(Modifier.height(10.dp))
    Edit("Name and surname", me?.name.orEmpty(), KeyboardCapitalization.Words) { x -> set { it.copy(name = x.trim()) } }
    Edit("Phone", me?.phone.orEmpty(), type = KeyboardType.Phone) { x -> set { it.copy(phone = x.trim()) } }
    Label("Look"); Group { Choice(listOf(ThemeMode.SYSTEM to "Like the phone", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.theme) { v -> vm.store.editSettings { it.copy(theme = v) } } }
}

@Composable
private fun Start(vm: AppViewModel, s: Settings) {
    val scope = rememberCoroutineScope(); var finding by remember { mutableStateOf(false) }
    Group {
        Line(Icons.Rounded.Home, "Usual start point", s.home?.let { listOf(it.name, it.address).filter { x -> x.isNotBlank() }.joinToString(", ") } ?: "Not set", raw = s.home != null, onClick = { vm.open(Screen.Add(null, Purpose.HOME)) }) { Icon(Icons.Rounded.Search, tr("Search")) }
    }
    vm.here?.let { p ->
        FilledTonalButton({ finding = true; scope.launch { runCatching { vm.pick(null, Purpose.HOME, vm.geocoding.named(p)) }; finding = false } }, Modifier.padding(16.dp, 12.dp), enabled = !finding) {
            Icon(Icons.Rounded.MyLocation, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(if (finding) "Finding the address" else "Use where I am now")
        }
    }
    Label("Usual time at a stop")
    Group { Line(Icons.Rounded.HourglassBottom, "Visit time", "Changes the times of every route") { Stepper(s.defaultVisit, 5, 0..240, { Fmt.duration(it * 60.0) }) { v -> vm.store.editSettings { it.copy(defaultVisit = v) } } } }
}

@Composable
private fun Car(vm: AppViewModel, s: Settings) {
    val v = s.car
    fun set(f: (Vehicle) -> Vehicle) = if (v == null) { val n = f(Vehicle()); vm.store.editSettings { it.copy(vehicles = it.vehicles + n, mainVehicle = n.id) } } else vm.store.editVehicle(v.id, f)
    Edit("Make", v?.make.orEmpty(), KeyboardCapitalization.Words) { x -> set { it.copy(make = x.trim()) } }
    Edit("Model", v?.model.orEmpty(), KeyboardCapitalization.Words) { x -> set { it.copy(model = x.trim()) } }
    Row {
        Box(Modifier.weight(0.8f)) { Edit("Year", v?.year.orEmpty(), type = KeyboardType.Number) { x -> set { it.copy(year = x.filter(Char::isDigit).take(4)) } } }
        Box(Modifier.weight(1.2f)) { Edit("Registration", v?.reg.orEmpty(), KeyboardCapitalization.Characters) { x -> set { it.copy(reg = x.trim().uppercase()) } } }
    }
    Label("Fuel"); Choice(Fuel.entries.map { it to it.label }, v?.fuel ?: Fuel.PETROL) { x -> set { it.copy(fuel = x) } }
    val kwh = v?.fuel == Fuel.ELECTRIC
    key(kwh) { Row {
        Box(Modifier.weight(1f)) { Edit(if (kwh) "kWh per 100 km" else "Litres per 100 km", num(v?.litres), type = KeyboardType.Decimal) { x -> set { it.copy(litres = dec(x) ?: 0.0) } } }
        Box(Modifier.weight(1f)) { Edit(if (kwh) "Price per kWh (R)" else "Price per litre (R)", num(v?.price), type = KeyboardType.Decimal) { x -> set { it.copy(price = dec(x) ?: 0.0) } } }
    } }
    Text("The value, odometer readings and other SARS details are under Settings, Vehicles. Walking only? Tap Later.", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val talk = listOf(Prompt.SOUND to "Sounds", Prompt.VOICE to "Voice", Prompt.BOTH to "Both", Prompt.SILENT to "Silent")

@Composable
private fun Road(vm: AppViewModel, s: Settings) {
    fun set(f: (Settings) -> Settings) = vm.store.editSettings(f)
    Group {
        Line(Icons.Rounded.DirectionsCar, "When driving"); Choice(talk, s.drivePrompt) { v -> set { it.copy(drivePrompt = v) } }
        Line(Icons.AutoMirrored.Rounded.DirectionsWalk, "When walking"); Choice(talk, s.walkPrompt) { v -> set { it.copy(walkPrompt = v) } }
    }
    Spacer(Modifier.height(12.dp))
    Group {
        Toggle(Icons.Rounded.Speed, "Speed limits", "Shown and warned about where the map knows them", s.limits) { v -> set { it.copy(limits = v) } }
        Toggle(Icons.Rounded.Signpost, "Show street names", null, s.showStreet) { v -> set { it.copy(showStreet = v) } }
        Line(Icons.AutoMirrored.Rounded.Send, "Tell the next client", "A ready message when you leave a stop; you press send")
        Choice(listOf(Tell.WHATSAPP to "WhatsApp", Tell.SMS to "SMS", Tell.OFF to "Off"), s.tell) { v -> set { it.copy(tell = v) } }
    }
}

@Composable
private fun Firm(vm: AppViewModel, s: Settings) {
    val b = s.business; fun set(f: (Business) -> Business) = vm.store.editSettings { it.copy(business = f(it.business)) }
    Edit("Business name", b.name, KeyboardCapitalization.Words) { x -> set { it.copy(name = x.trim()) } }
    Edit("VAT number, if registered", b.vatNo, type = KeyboardType.Number) { x -> set { it.copy(vatNo = x.trim()) } }
    Row {
        Box(Modifier.weight(1f)) { Edit("Per km (R)", num(b.perKm), type = KeyboardType.Decimal) { x -> set { it.copy(perKm = dec(x) ?: 0.0) } } }
        Box(Modifier.weight(1f)) { Edit("Per hour (R)", num(b.perHour), type = KeyboardType.Decimal) { x -> set { it.copy(perHour = dec(x) ?: 0.0) } } }
    }
    Text("Rates without VAT. Address, bank details and more are under Settings, Your business.", Modifier.padding(24.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Allow(vm: AppViewModel) {
    val context = LocalContext.current; var tick by remember { mutableIntStateOf(0) }
    fun has(p: String) = tick >= 0 && ContextCompat.checkSelfPermission(context, p) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(life) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }; life.lifecycle.addObserver(o); onDispose { life.lifecycle.removeObserver(o) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++; if (Locator.allowed(context)) vm.locate() }
    Group {
        Permit(Icons.Rounded.LocationOn, "Location", "Needed to plan from where you are and to navigate", Locator.allowed(context) && tick >= 0) { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
        Permit(Icons.Rounded.BatteryChargingFull, "Run with the screen off", "Keeps navigation and drive recording going when the screen is off", KeepAlive.on(context) && tick >= 0) { KeepAlive.ask(context); tick++ }
        if (Build.VERSION.SDK_INT >= 33) Permit(Icons.Rounded.Notifications, "Notifications", "For navigation in the background and reminders for licence discs and services", has(Manifest.permission.POST_NOTIFICATIONS)) { ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
    }
    Text("The camera and contacts are only asked for when you first use them. Noticing forgotten drives can be switched on later in Settings.", Modifier.padding(24.dp, 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Permit(icon: ImageVector, title: String, text: String, on: Boolean, ask: () -> Unit) =
    Line(icon, title, text) { if (on) Icon(Icons.Rounded.CheckCircle, tr("Allowed"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp)) else FilledTonalButton(ask) { Text("Allow") } }

/** Battery saving on many phones, OnePlus too, closes apps soon after the screen goes off. Being left out of it keeps navigation going. */
object KeepAlive {
    fun on(c: android.content.Context) = c.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    @android.annotation.SuppressLint("BatteryLife")
    fun ask(c: android.content.Context) {
        if (on(c)) return
        val i = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + c.packageName))
        runCatching { c.startActivity(i) }.onFailure { runCatching { c.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
    }
}

@Composable
fun KeepAliveDialog(vm: AppViewModel, onClose: () -> Unit, onGo: () -> Unit) {
    val context = LocalContext.current
    AlertDialog({ vm.store.editSettings { it.copy(askedBattery = true) }; onClose() },
        icon = { Icon(Icons.Rounded.BatteryChargingFull, null) },
        title = { Text("Keep going with the screen off?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("To save battery, the phone may close the app once the screen is off, and navigation stops. Allow Route Me Short to keep running while you navigate. It uses battery only during a route.") },
        confirmButton = { TextButton({ vm.store.editSettings { it.copy(askedBattery = true) }; KeepAlive.ask(context); onGo() }) { Text("Allow") } },
        dismissButton = { TextButton({ vm.store.editSettings { it.copy(askedBattery = true) }; onGo() }) { Text("Not now") } })
}
