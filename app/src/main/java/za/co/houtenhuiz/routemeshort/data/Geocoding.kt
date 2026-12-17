package za.co.houtenhuiz.routemeshort.data

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import za.co.houtenhuiz.routemeshort.core.*
import java.net.URLEncoder
import java.util.Locale

data class Hit(
    val name: String, val address: String, val pos: LatLng,
    /** true when only the street or area was found, not the exact building */
    val approx: Boolean = false,
    val saved: Place? = null,
)

class SearchFailed : Exception()

class Geocoding(private val context: Context, private val store: Store) {
    private val pace = Pace(300)

    fun saved(q: String): List<Hit> {
        val words = q.lowercase().split(' ', ',').filter { it.isNotBlank() }
        return store.places.value.filter { p -> val t = "${p.name} ${p.address} ${p.contact}".lowercase(); words.all { it in t } }
            .sortedByDescending { it.uses }.take(if (q.isBlank()) 8 else 4)
            .map { Hit(it.name, it.address, it.pos, false, it) }
    }

    /** Coordinates, Google Maps links, the address book, Photon and the phone's own address lookup. */
    suspend fun search(query: String, near: LatLng?): List<Hit> {
        val q = query.trim()
        PlaceParser.coordinates(q)?.let { return listOf(named(it, PlaceParser.link(q)?.let(PlaceParser::nameFromLink))) }
        PlaceParser.link(q)?.let { url ->
            if (!PlaceParser.isMapsLink(url)) return emptyList()
            val full = runCatching { Http.resolve(url) }.getOrElse { throw SearchFailed() }
            val name = PlaceParser.nameFromLink(full)
            PlaceParser.coordinates(full)?.let { return listOf(named(it, name)) }
            return if (name != null) search(name, near) else emptyList()
        }
        if (q.length < 3) return saved(q)
        val house = PlaceParser.houseNumber(q)
        return coroutineScope {
            val phone = async { if (store.settings.value.phoneLookup) phone(q, near) else emptyList() }
            var failed = false
            val photon = try { photon(q, near, house) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true; emptyList() }
            val own = phone.await()
            val exact = photon.filter { !it.approx }; val rough = photon.filter { it.approx }
            val all = saved(q) + (if (house != null) exact + own.filter { !it.approx } + rough + own.filter { it.approx } else photon + own)
            if (all.isEmpty() && failed) throw SearchFailed()
            val out = ArrayList<Hit>()
            for (h in all) if (out.none { Geo.distance(it.pos, h.pos) < 40 || (it.name.equals(h.name, true) && it.address.equals(h.address, true)) }) out += h
            out.take(10)
        }
    }

    private suspend fun photon(q: String, near: LatLng?, house: String?): List<Hit> {
        pace.await()
        val url = buildString {
            append("https://photon.komoot.io/api/?limit=8&lang=en&q=").append(URLEncoder.encode(q, "UTF-8"))
            if (near != null) append(String.format(Locale.US, "&lat=%.4f&lon=%.4f", near.lat, near.lng))
            if (store.settings.value.southAfricaOnly) append("&bbox=16.3,-35.0,33.0,-22.0")
        }
        return parse(Http.get(url, fast = true), house, store.settings.value.southAfricaOnly)
    }

    private suspend fun phone(q: String, near: LatLng?): List<Hit> = withTimeoutOrNull(5000) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (!Geocoder.isPresent()) return@runCatching emptyList()
                val g = Geocoder(context, Locale("en", "ZA"))
                @Suppress("DEPRECATION")
                val l = if (store.settings.value.southAfricaOnly) g.getFromLocationName(q, 5, -35.0, 16.3, -22.0, 33.0)
                else g.getFromLocationName(q, 5)
                l.orEmpty().filter { it.hasLatitude() && (!store.settings.value.southAfricaOnly || it.countryCode in SOUTH) }.map { a ->
                    val line = a.getAddressLine(0).orEmpty()
                    val street = listOfNotNull(a.subThoroughfare, a.thoroughfare).joinToString(" ")
                    val feature = a.featureName?.takeIf { f -> f.any { it.isLetter() } }
                    val title = if (a.subThoroughfare != null) street else feature ?: street.ifBlank { line.substringBefore(',') }
                    Hit(title, line.removePrefix(title).trimStart(',', ' '), LatLng(a.latitude, a.longitude), PlaceParser.houseNumber(q) != null && a.subThoroughfare == null)
                }.sortedBy { h -> near?.let { Geo.distance(it, h.pos) } ?: 0.0 }
            }.getOrDefault(emptyList())
        }
    } ?: emptyList()

    /** The town or suburb a point is in. */
    suspend fun town(p: LatLng): String? = runCatching {
        pace.await()
        JSONObject(Http.get(String.format(Locale.US, "https://photon.komoot.io/reverse?lang=en&lat=%.5f&lon=%.5f", p.lat, p.lng))).getJSONArray("features").getJSONObject(0).getJSONObject("properties")
            .let { o -> listOf("city", "town", "village", "county").firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() } } }
    }.getOrNull()

    /** A hit for an exact spot, named after the nearest address when the service answers. */
    suspend fun named(p: LatLng, name: String? = null): Hit {
        val found = runCatching {
            pace.await()
            parse(Http.get(String.format(Locale.US, "https://photon.komoot.io/reverse?lang=en&lat=%.6f&lon=%.6f", p.lat, p.lng)), null, false).firstOrNull()
        }.getOrNull()
        val spot = String.format(Locale.US, "%.5f, %.5f", p.lat, p.lng)
        val address = found?.let { listOf(it.name, it.address).filter { s -> s.isNotBlank() }.joinToString(", ") }
        return if (name != null) Hit(name, address ?: spot, p) else Hit(found?.name ?: spot, found?.address ?: "", p)
    }

    companion object {
        private val ward = Regex("""\bWard \d+""")
        private val SOUTH = setOf("ZA", "LS", "SZ")

        fun parse(json: String, house: String?, south: Boolean): List<Hit> {
            val f = JSONObject(json).getJSONArray("features")
            return (0 until f.length()).mapNotNull { i ->
                val o = f.getJSONObject(i); val p = o.getJSONObject("properties")
                val c = o.getJSONObject("geometry").getJSONArray("coordinates")
                if (south && p.optString("countrycode").let { it.isNotEmpty() && it !in SOUTH }) return@mapNotNull null
                // Election wards mean nothing to someone looking for an address
                fun s(k: String) = p.optString(k).takeIf { it.isNotBlank() && !ward.containsMatchIn(it) }
                val no = s("housenumber"); val street = s("street")
                val line = if (street != null) listOfNotNull(no, street).joinToString(" ") else null
                val name = s("name") ?: line ?: s("district") ?: s("city") ?: return@mapNotNull null
                val rest = listOfNotNull(line.takeIf { it != name }, s("district") ?: s("locality"), s("city"), s("state"))
                    .filter { it != name }.distinct().take(3).joinToString(", ")
                Hit(name, rest, LatLng(c.getDouble(1), c.getDouble(0)), house != null && !house.equals(no, true))
            }
        }
    }
}
