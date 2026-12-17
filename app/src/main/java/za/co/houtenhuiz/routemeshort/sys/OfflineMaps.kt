package za.co.houtenhuiz.routemeshort.sys

import android.content.Context
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.*
import za.co.houtenhuiz.routemeshort.core.LatLng
import kotlin.math.*

/** Saves the map around a route on the phone, for areas without signal. */
object OfflineMaps {
    data class Saved(val id: Long, val name: String, val bytes: Long)
    private const val LIMIT = 5500

    /** Map squares needed for an area, so a very long route gets less detail instead of failing. */
    fun tiles(n: Double, s: Double, e: Double, w: Double, zoom: Int): Long = (5..zoom).sumOf { z ->
        val k = 1 shl z
        fun x(l: Double) = floor((l + 180) / 360 * k).toLong()
        fun y(l: Double) = floor((1 - ln(tan(Math.toRadians(l)) + 1 / cos(Math.toRadians(l))) / PI) / 2 * k).toLong()
        (x(e) - x(w) + 1) * (y(s) - y(n) + 1)
    }

    fun save(c: Context, name: String, points: List<LatLng>, dark: Boolean, progress: (Float) -> Unit, done: (Boolean) -> Unit) {
        MapLibre.getInstance(c)
        val pad = 0.03
        val n = points.maxOf { it.lat } + pad; val s = points.minOf { it.lat } - pad; val e = points.maxOf { it.lng } + pad; val w = points.minOf { it.lng } - pad
        val zoom = (14 downTo 8).firstOrNull { tiles(n, s, e, w, it) <= LIMIT } ?: 8
        val style = "https://tiles.openfreemap.org/styles/" + if (dark) "fiord" else "liberty"
        val def = OfflineTilePyramidRegionDefinition(style, LatLngBounds.from(n, e, s, w), 5.0, zoom.toDouble(), c.resources.displayMetrics.density)
        OfflineManager.getInstance(c).createOfflineRegion(def, name.encodeToByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                var over = false
                fun end(ok: Boolean) { if (!over) { over = true; offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE); if (!ok) offlineRegion.delete(Quiet); done(ok) } }
                offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        if (status.requiredResourceCount > 0) progress(status.completedResourceCount / status.requiredResourceCount.toFloat())
                        if (status.isComplete) end(true)
                    }
                    override fun onError(error: OfflineRegionError) { android.util.Log.w("Offline", error.message) }
                    override fun mapboxTileCountLimitExceeded(limit: Long) = end(false)
                })
                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }
            override fun onError(error: String) = done(false)
        })
    }

    fun list(c: Context, f: (List<OfflineRegion>) -> Unit) {
        MapLibre.getInstance(c)
        OfflineManager.getInstance(c).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) = f(offlineRegions?.toList() ?: emptyList())
            override fun onError(error: String) = f(emptyList())
        })
    }

    fun clear(c: Context, then: () -> Unit) = list(c) { l -> l.forEach { it.delete(Quiet) }; then() }

    private object Quiet : OfflineRegion.OfflineRegionDeleteCallback { override fun onDelete() {}; override fun onError(error: String) {} }
}
