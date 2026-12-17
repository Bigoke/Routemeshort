package za.co.houtenhuiz.routemeshort.core

/** Follows a drive the phone noticed by itself, and decides when it is over. */
class TripSense(private val began: Long) {
    var meters = 0.0; private set
    var first: LatLng? = null; private set
    var last: LatLng? = null; private set
    var start = began; private set
    var moved = began; private set
    private var left: Long? = null

    fun add(p: LatLng, accuracy: Double, ms: Long) {
        if (accuracy > 60) return
        val old = last
        if (old == null) { first = p; last = p; start = ms; moved = ms; return }
        val d = Geo.distance(old, p)
        if (d > maxOf(25.0, accuracy) && d < 5000) { meters += d; last = p; moved = ms; if (left != null && d > 60) left = null }
    }
    /** The phone says nobody is in a vehicle any more. */
    fun exit(ms: Long) { left = left ?: ms }
    /** Two minutes still after getting out, or eight minutes still in any case; a petrol stop or a long light is shorter. */
    fun over(ms: Long) = ms - moved > if (left != null) 120_000 else 480_000
    val real get() = meters >= 500 && first != null && moved > start
}
