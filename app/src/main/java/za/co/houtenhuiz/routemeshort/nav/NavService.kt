package za.co.houtenhuiz.routemeshort.nav

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import za.co.houtenhuiz.routemeshort.MainActivity
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.Fmt
import za.co.houtenhuiz.routemeshort.core.target
import za.co.houtenhuiz.routemeshort.data.Locator
import za.co.houtenhuiz.routemeshort.data.Store
import za.co.houtenhuiz.routemeshort.ui.tr

/** Keeps GPS and sounds going while the screen is off. */
class NavService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { NavSession.onLocation(it) } }
    }

    private var newest = 0

    /** Ends the service, unless a newer start is already on its way. */
    private fun finish() = stopSelfResult(newest)

    override fun onBind(i: Intent?): IBinder? = null

    @SuppressLint("MissingPermission", "WakelockTimeout")
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        newest = id
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CH, "Navigation", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
        try {
            ServiceCompat.startForeground(this, 1, note(tr("Finding your position")), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: Exception) {
            // Android may refuse to restart GPS in the background. The drive is kept, and opening the app continues it.
            if (NavSession.state.value != null) NavSession.stop()
            else if (Store.get(this).driving != null) runCatching { getSystemService(NotificationManager::class.java).notify(2, note(tr("Navigation was interrupted. Tap to continue."), false)) }
            finish(); return START_NOT_STICKY
        }
        if (!Locator.allowed(this) || (NavSession.state.value == null && !NavSession.resume(this))) { finish(); return START_NOT_STICKY }
        if (wake == null) {
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RouteMeShort:nav").apply { acquire() }
            client.requestLocationUpdates(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000).setMinUpdateIntervalMillis(800).setWaitForAccurateLocation(false).build(),
                callback, Looper.getMainLooper(),
            )
            scope.launch {
                NavSession.state.map { s -> s?.let { text(it) } }.distinctUntilChanged().collect { t ->
                    if (t == null) finish() else getSystemService(NotificationManager::class.java).notify(1, note(t))
                }
            }
        }
        return START_STICKY
    }

    private fun text(s: NavState): String {
        val name = Store.get(this).trip(s.tripId)?.target(s.stopId, s.day)?.name.orEmpty()
        return if (s.arrived) tr("At {0}", name) else s.progress?.let { tr("{0}, {1} to go", name, Fmt.km(it.remaining)) } ?: tr("On the way to {0}", name)
    }

    private fun note(text: String, running: Boolean = true): Notification = NotificationCompat.Builder(this, CH)
        .setSmallIcon(R.drawable.ic_nav).setContentTitle("Route Me Short").setContentText(text)
        .setOngoing(running).setAutoCancel(!running).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_NAVIGATION)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    override fun onTaskRemoved(i: Intent?) {}

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        wake?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    private companion object { const val CH = "nav" }
}
