package za.co.houtenhuiz.routemeshort.ui

import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import android.graphics.Bitmap
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import za.co.houtenhuiz.routemeshort.AppViewModel
import za.co.houtenhuiz.routemeshort.core.Parcel
import za.co.houtenhuiz.routemeshort.core.Stop
import java.io.File

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
/** Full-screen signing area. Saves a black-on-white picture and the signer's name. */
@Composable
fun SignDialog(vm: AppViewModel, name: String, onDismiss: () -> Unit, onSigned: (String, String) -> Unit) {
    val lines = remember { mutableStateListOf<List<Offset>>() }; var now by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var who by remember { mutableStateOf(name) }; var size by remember { mutableStateOf(IntSize.Zero) }; val scope = rememberCoroutineScope()
    fun path(l: List<Offset>) = Path().apply {
        if (l.isEmpty()) return@apply
        moveTo(l[0].x, l[0].y); if (l.size == 1) lineTo(l[0].x + 0.1f, l[0].y)
        for (i in 1 until l.size) { val a = l[i - 1]; val b = l[i]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        // Read inside the dialog: it is a window of its own, with its own focus and keyboard
        val area = remember { androidx.compose.ui.focus.FocusRequester() }; val keys = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
                Text("Sign here", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(who, { who = it }, Modifier.fillMaxWidth().padding(vertical = 12.dp), label = { Text("Name of the person signing") }, singleLine = true, shape = MaterialTheme.shapes.medium, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(KeyboardCapitalization.Words))
                Box(Modifier.weight(1f).fillMaxWidth().background(Color.White, MaterialTheme.shapes.large).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)) {
                    Canvas(Modifier.fillMaxSize().testTag("sign").onSizeChanged { size = it }.focusRequester(area).focusable().pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown(); d.consume(); runCatching { area.requestFocus() }; keys?.hide(); now = listOf(d.position)
                            while (true) { val e = awaitPointerEvent(); val p = e.changes.firstOrNull { it.id == d.id } ?: break; if (!p.pressed) break; now = now + p.historical.map { it.position } + p.position; p.consume() }
                            lines += now; now = emptyList()
                        }
                    }) {
                        drawLine(Color(0xFFCCD3D0), Offset(this.size.width * .08f, this.size.height * .78f), Offset(this.size.width * .92f, this.size.height * .78f), 2f)
                        for (l in lines + listOf(now)) drawPath(path(l), Color(0xFF0B1512), style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Cta("Cancel", Modifier.weight(1f), soft = true) { onDismiss() }
                    Cta("Clear", Modifier.weight(1f), soft = true) { lines.clear() }
                    Cta("Save", Modifier.weight(1f), enabled = lines.isNotEmpty()) {
                        // Keep only the signed part, so it prints at a good size
                        val all = lines.flatten(); val edge = size.width * .04f
                        val l = all.minOf { it.x } - edge; val t = all.minOf { it.y } - edge
                        val w = (all.maxOf { it.x } + edge - l).coerceAtLeast(size.width * .3f); val h = all.maxOf { it.y } + edge - t
                        val k = 900f / maxOf(w, h)
                        val b = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        val cv = android.graphics.Canvas(b); cv.drawColor(android.graphics.Color.WHITE); cv.scale(k, k); cv.translate(-l, -t)
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 9f / k; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
                        lines.forEach { cv.drawPath(path(it).asAndroidPath(), p) }
                        scope.launch { onSigned(vm.saveBitmap(b), who.trim()); onDismiss() }
                    }
                }
            }
        }
    }
}

/** Takes a photo with the phone's camera app, so this app needs no camera permission. */
@Composable
fun rememberCamera(vm: AppViewModel, onPhoto: (String) -> Unit): () -> Unit {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    val file = remember { File(File(c.cacheDir, "share").apply { mkdirs() }, "camera.jpg") }
    val l = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) scope.launch { vm.savePhoto(Uri.fromFile(file))?.let(onPhoto) } }
    return { runCatching { l.launch(FileProvider.getUriForFile(c, c.packageName + ".files", file)) }.onFailure { vm.message = "No camera app was found." } }
}

/** Opens Google's code scanner, which handles barcodes and QR codes. */
@Composable
fun rememberScanner(vm: AppViewModel, onCode: (String) -> Unit): () -> Unit {
    val c = LocalContext.current; val use by rememberUpdatedState(onCode)
    return {
        GmsBarcodeScanning.getClient(c, GmsBarcodeScannerOptions.Builder().enableAutoZoom().build()).startScan()
            .addOnSuccessListener { b -> b.rawValue?.trim()?.takeIf { it.isNotEmpty() }?.let { use(it) } }
            .addOnFailureListener { vm.message = "The scanner isn't ready yet. Google Play downloads it the first time, so try again in a minute. You can also type the code." }
    }
}

/** Ticks off an expected parcel, or adds one that wasn't expected. Returns a message when something is odd. */
fun Stop.scanned(code: String, delivered: Boolean): Pair<Stop, String?> {
    val p = parcels.firstOrNull { it.code.equals(code, true) }
    return when {
        p == null && !delivered -> copy(parcels = parcels + Parcel(code)) to null
        p == null -> copy(parcels = parcels + Parcel(code, true)) to if (parcels.isEmpty()) null else tr("{0} wasn't on the list for this stop. It has been added.", code)
        p.done || !delivered -> this to tr("{0} was already scanned.", code)
        else -> copy(parcels = parcels.map { if (it == p) it.copy(done = true) else it }) to null
    }
}

@Composable
fun Parcels(vm: AppViewModel, s: Stop, delivering: Boolean, set: ((Stop) -> Stop) -> Unit) {
    var type by remember { mutableStateOf(false) }
    val take: (String) -> Unit = { code -> set { x -> val (n, m) = x.scanned(code, delivering); if (m != null) vm.message = m; n } }
    val scan = rememberScanner(vm, take)
    Column {
        Line(Icons.Rounded.Inventory2, "Parcels", if (s.parcels.isEmpty()) "Scan a barcode or QR code" else tr("{0} of {1} delivered", s.parcels.count { it.done }, s.parcels.size)) {
            TextButton({ type = true }) { Text("Type") }; FilledTonalButton(scan) { Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Scan") }
        }
        s.parcels.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { set { x -> x.copy(parcels = x.parcels.map { if (it.code == p.code) it.copy(done = !it.done) else it }) } }.padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(p.done, null, Modifier.padding(10.dp)); Raw(p.code, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton({ set { x -> x.copy(parcels = x.parcels.filter { it.code != p.code }) } }) { Icon(Icons.Rounded.Close, tr("Remove")) }
            }
        }
    }
    if (type) InputDialog("Parcel code", "", "Code on the label", "Add", { type = false }) { take(it) }
}

@Composable
fun Ticks(s: Stop, set: ((Stop) -> Stop) -> Unit) {
    var add by remember { mutableStateOf(false) }
    Column {
        Line(Icons.Rounded.Checklist, "Tick list", if (s.ticks.isEmpty()) "Things to do or bring" else tr("{0} of {1} done", s.ticks.count { it.done }, s.ticks.size)) { FilledTonalButton({ add = true }) { Text("Add") } }
        s.ticks.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().clickable { set { x -> x.copy(ticks = x.ticks.mapIndexed { k, v -> if (k == i) v.copy(done = !v.done) else v }) } }.padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(t.done, null, Modifier.padding(10.dp)); Raw(t.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton({ set { x -> x.copy(ticks = x.ticks.filterIndexed { k, _ -> k != i }) } }) { Icon(Icons.Rounded.Close, tr("Remove")) }
            }
        }
    }
    if (add) InputDialog("Add to the tick list", "", "What must be done?", "Add", { add = false }) { t -> set { it.copy(ticks = it.ticks + za.co.houtenhuiz.routemeshort.core.Tick(t)) } }
}
