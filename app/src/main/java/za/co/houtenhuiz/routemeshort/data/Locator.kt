package za.co.houtenhuiz.routemeshort.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import za.co.houtenhuiz.routemeshort.core.LatLng

object Locator {
    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun last(c: Context): LatLng? = if (!allowed(c)) null else withTimeoutOrNull(3000) {
        runCatching { LocationServices.getFusedLocationProviderClient(c).lastLocation.await() }.getOrNull()
    }?.let { LatLng(it.latitude, it.longitude) }

    @SuppressLint("MissingPermission")
    suspend fun now(c: Context): LatLng? {
        if (!allowed(c)) return null
        val stop = CancellationTokenSource()
        val l = withTimeoutOrNull(12_000) {
            runCatching { LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, stop.token).await() }.getOrNull()
        }
        stop.cancel()
        return l?.let { LatLng(it.latitude, it.longitude) } ?: last(c)
    }
}
