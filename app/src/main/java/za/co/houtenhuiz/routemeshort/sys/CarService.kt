package za.co.houtenhuiz.routemeshort.sys

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import androidx.car.app.*
import androidx.car.app.model.*
import androidx.car.app.model.Row
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.*
import androidx.car.app.navigation.model.Step
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.*
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Store
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.nav.NavState
import za.co.houtenhuiz.routemeshort.ui.Lang
import za.co.houtenhuiz.routemeshort.ui.tr
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Android Auto: pick today's route and follow the same arrow on the car's screen. */
class CarService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = CarScreen(carContext)
    }
}

class CarScreen(c: CarContext) : Screen(c) {
    private val store = Store.get(c)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var told = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                runCatching {
                    carContext.getCarService(AppManager::class.java).setSurfaceCallback(object : SurfaceCallback {
                        // A plain dark background: the arrow is the whole point
                        override fun onSurfaceAvailable(s: SurfaceContainer) { s.surface?.let { f -> runCatching { val k = f.lockCanvas(null); k.drawColor(Color.BLACK); f.unlockCanvasAndPost(k) } } }
                    })
                    carContext.getCarService(NavigationManager::class.java).setNavigationManagerCallback(object : NavigationManagerCallback { override fun onStopNavigation() = NavSession.stop() })
                }
                scope.launch {
                    // The car limits how often a screen may change, so follow the rounded values only
                    var last: Any? = null
                    NavSession.state.collect { s ->
                        val now = s?.let { listOf(it.stopId, it.arrived, it.progress?.turn, it.progress?.let { p -> Fmt.nav(p.toTurn) }, it.late) }
                        if (now != last) { last = now; tell(s != null); invalidate() }
                    }
                }
            }
            override fun onDestroy(owner: LifecycleOwner) { tell(false); scope.cancel() }
        })
    }

    private fun tell(on: Boolean) {
        if (on == told) return
        runCatching { carContext.getCarService(NavigationManager::class.java).let { if (on) it.navigationStarted() else it.navigationEnded() }; told = on }
    }

    override fun onGetTemplate(): Template = build(NavSession.state.value)

    internal fun build(st: NavState?): Template {
        Lang.use(store.settings.value.lang)
        if (st == null) return routes()
        val stop = store.trip(st.tripId)?.stops?.firstOrNull { it.id == st.stopId }
        val strip = ActionStrip.Builder().addAction(button(if (st.arrived) "Done" else "I'm here") { if (st.arrived) NavSession.done() else NavSession.arrive() }).addAction(button("End") { NavSession.stop() }).build()
        val b = NavigationTemplate.Builder().setActionStrip(strip).setBackgroundColor(CarColor.GREEN)
        val p = st.progress
        if (st.arrived) b.setNavigationInfo(MessageInfo.Builder(stop?.name ?: tr("You have arrived")).setText(tr("You have arrived")).build())
        else if (p == null) b.setNavigationInfo(RoutingInfo.Builder().setLoading(true).build())
        else {
            val m = Maneuver.Builder(type(p.turn)).apply { if (p.turn == Turn.ROUNDABOUT) setRoundaboutExitNumber(p.exit.coerceAtLeast(1)) }.build()
            b.setNavigationInfo(RoutingInfo.Builder().setCurrentStep(Step.Builder(p.street.ifBlank { stop?.name ?: "" }).setManeuver(m).build(), distance(p.toTurn)).build())
            st.arriveAt?.let { t ->
                b.setDestinationTravelEstimate(TravelEstimate.Builder(distance(p.remaining), ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(t), ZoneId.systemDefault())).setRemainingTimeSeconds(((t - System.currentTimeMillis()) / 1000).coerceAtLeast(0)).build())
            }
        }
        return b.build()
    }

    private fun routes(): Template {
        val today = LocalDate.now().toEpochDay()
        val l = store.trips.value.filter { t -> today in t.days() && today in t.optimised && t.stopsOn(today).any { it.active && !it.closed } }
        val items = ItemList.Builder().setNoItemsMessage(tr("No route is ready for today. Plan one on your phone first."))
        l.take(6).forEach { t ->
            val open = t.stopsOn(today).filter { it.active && !it.closed }
            items.addItem(Row.Builder().setTitle(t.name).addText(tr(if (open.size == 1) "1 stop left" else "${open.size} stops left") + ", " + open.first().name).setOnClickListener {
                runCatching { NavSession.start(carContext, t.id, today) }.onFailure { CarToast.makeText(carContext, tr("Start this route on your phone first."), CarToast.LENGTH_LONG).show() }
            }.build())
        }
        return ListTemplate.Builder().setTitle("Route Me Short").setHeaderAction(Action.APP_ICON).setSingleList(items.build()).build()
    }

    private fun button(t: String, f: () -> Unit) = Action.Builder().setTitle(tr(t)).setOnClickListener { f() }.build()

    companion object {
        fun distance(m: Double): Distance = if (m < 1000) Distance.create((Math.round(m / 10) * 10).toDouble(), Distance.UNIT_METERS) else Distance.create(Math.round(m / 100) / 10.0, if (m < 10_000) Distance.UNIT_KILOMETERS_P1 else Distance.UNIT_KILOMETERS)

        fun type(t: Turn) = when (t) {
            Turn.LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT; Turn.RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            Turn.SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT; Turn.SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            Turn.SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT; Turn.SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT
            Turn.UTURN -> Maneuver.TYPE_U_TURN_RIGHT; Turn.ROUNDABOUT -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW
            Turn.DEPART -> Maneuver.TYPE_DEPART; Turn.ARRIVE -> Maneuver.TYPE_DESTINATION; Turn.STRAIGHT -> Maneuver.TYPE_STRAIGHT
        }
    }
}
