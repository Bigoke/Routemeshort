package za.co.houtenhuiz.routemeshort.sys

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import za.co.houtenhuiz.routemeshort.MainActivity
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.*
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.ui.Lang
import za.co.houtenhuiz.routemeshort.ui.tr

/** Small messages outside the app: reminders and drives that were noticed. */
object Notes {
    const val LOG = "za.co.houtenhuiz.routemeshort.LOG"
    const val CARE = "za.co.houtenhuiz.routemeshort.CARE"
    private const val CH = "notes"

    fun open(c: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getActivity(c, code, Intent(c, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Returns false when notifications are switched off, so it can be tried again later. */
    @SuppressLint("MissingPermission")
    fun show(c: Context, id: Int, title: String, text: String, action: String): Boolean {
        val m = androidx.core.app.NotificationManagerCompat.from(c)
        if (!m.areNotificationsEnabled()) return false
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CH, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        return runCatching { m.notify(id, NotificationCompat.Builder(c, CH).setSmallIcon(R.drawable.ic_nav).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open(c, action, id)).build()) }.isSuccess
    }

    /** Licence discs, services and licences that are nearly due; each step is told once. */
    fun remind(c: Context, s: Store) {
        Lang.use(s.settings.value.lang)
        val due = s.due(); val old = s.settings.value.reminded
        val told = due.filter { it.key !in old && show(c, 100 + (it.kind.name + it.id).hashCode().mod(10_000), tr(it.kind.label) + ", " + it.who, za.co.houtenhuiz.routemeshort.ui.Say.due(it), CARE) }.map { it.key }
        val keep = old.filter { k -> due.any { it.key == k } }.toSet() + told
        if (keep != old) s.editSettings { it.copy(reminded = keep) }
    }
}

/** Switches the phone's own "in a vehicle" signal on and off. */
object Detect {
    fun needed(): List<String> = listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACTIVITY_RECOGNITION.takeIf { Build.VERSION.SDK_INT >= 29 }, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 })
    private fun has(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    fun always(c: Context) = Build.VERSION.SDK_INT < 29 || has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun allowed(c: Context) = Locator.allowed(c) && always(c) && (Build.VERSION.SDK_INT < 29 || has(c, Manifest.permission.ACTIVITY_RECOGNITION))

    private fun hook(c: Context) = PendingIntent.getBroadcast(c, 7, Intent(c, DetectReceiver::class.java).setAction("transition"), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)

    @SuppressLint("MissingPermission")
    fun sync(c: Context) {
        val client = ActivityRecognition.getClient(c)
        if (!Store.get(c).settings.value.detect || !allowed(c)) { runCatching { client.removeActivityTransitionUpdates(hook(c)) }; return }
        val l = listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map { ActivityTransition.Builder().setActivityType(DetectedActivity.IN_VEHICLE).setActivityTransition(it).build() }
        runCatching { client.requestActivityTransitionUpdates(ActivityTransitionRequest(l), hook(c)).addOnFailureListener { android.util.Log.w("Detect", "$it") } }
    }
}

class DetectReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        // After a restart or an update Android forgets the request
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Detect.sync(c); return }
        val e = ActivityTransitionResult.extractResult(i)?.transitionEvents?.lastOrNull() ?: return
        if (e.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
            if (NavSession.state.value == null && Store.get(c).settings.value.detect && Detect.allowed(c)) runCatching { ContextCompat.startForegroundService(c, Intent(c, DetectService::class.java)) }.onFailure { android.util.Log.w("Detect", "$it") }
        } else DetectService.sense?.exit(System.currentTimeMillis())
    }
}

/** Measures a drive that was noticed, and puts it in the logbook for the user to check. */
class DetectService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var running = false
    private val callback = object : LocationCallback() { override fun onLocationResult(r: LocationResult) { r.locations.forEach { sense?.add(LatLng(it.latitude, it.longitude), it.accuracy.toDouble(), it.time) } } }

    override fun onBind(i: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        Lang.use(Store.get(this).settings.value.lang)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("drive", "Noticed drives", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, "drive").setSmallIcon(R.drawable.ic_nav).setContentTitle("Route Me Short").setContentText(tr("Recording this drive for your logbook")).setOngoing(true).setContentIntent(Notes.open(this, Notes.LOG, 3)).build()
        try { ServiceCompat.startForeground(this, 3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) } catch (e: Exception) { android.util.Log.w("Detect", "$e"); stopSelf(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        if (!Locator.allowed(this)) { stopSelf(); return START_NOT_STICKY }
        running = true; sense = TripSense(System.currentTimeMillis())
        client.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 6000).setMinUpdateIntervalMillis(4000).build(), callback, Looper.getMainLooper())
        scope.launch {
            while (true) {
                delay(20_000); val s = sense ?: break
                // Navigation writes its own drives
                if (NavSession.state.value != null) break
                if (s.over(System.currentTimeMillis())) { withContext(NonCancellable) { keep(applicationContext, s) }; break }
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { client.removeLocationUpdates(callback); sense = null; scope.cancel(); super.onDestroy() }

    companion object {
        @Volatile var sense: TripSense? = null

        suspend fun keep(c: Context, s: TripSense): LogEntry? {
            val store = Store.get(c); val a = s.first; val b = s.last
            if (!s.real || a == null || b == null || store.log.value.any { it.startedAt < s.moved && it.endedAt > s.start }) return null
            val geo = Geocoding(c, store); val set = store.settings.value
            suspend fun name(p: LatLng) = (listOfNotNull(set.home) + store.places.value).filter { Geo.distance(it.pos, p) < 200 }.minByOrNull { Geo.distance(it.pos, p) }?.name ?: withTimeoutOrNull(15_000) { geo.named(p).name } ?: "%.5f, %.5f".format(java.util.Locale.US, p.lat, p.lng)
            val e = LogEntry(startedAt = s.start, endedAt = s.moved, from = name(a), to = name(b), meters = s.meters, trip = "", business = false, vehicle = set.car?.id, driver = set.me?.id, auto = true)
            store.addLog(e)
            Notes.show(c, 50, tr("Drive noticed: {0}", Fmt.km(e.meters)), tr("{0} to {1}", e.from, e.to) + ". " + tr("Was it business or private?"), Notes.LOG)
            return e
        }
    }
}
