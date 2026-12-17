package za.co.houtenhuiz.routemeshort

import androidx.car.app.model.ListTemplate
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Store
import za.co.houtenhuiz.routemeshort.nav.NavState
import za.co.houtenhuiz.routemeshort.sys.CarScreen
import java.time.LocalDate

/** The car refuses templates that break its rules, so build every one of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CarTest {
    @Test fun carAcceptsEveryScreen() {
        val c = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext()); val today = LocalDate.now().toEpochDay(); val p = LatLng(-29.1, 26.2)
        val s = Screen0(c)
        assertTrue(s.build(null) is ListTemplate)
        val t = Trip(name = "Thursday", date = today, start = Place(name = "S", pos = p), stops = listOf(Stop(id = "a", name = "A", pos = p), Stop(name = "B", pos = p)), optimised = setOf(today))
        Store.get(c).putTrip(t)
        assertEquals(1, (s.build(null) as ListTemplate).singleList!!.items.size)
        val st = NavState(t.id, today, "a", false, 1, 2)
        assertTrue(((s.build(st) as NavigationTemplate).navigationInfo as RoutingInfo).isLoading)
        for (turn in Turn.entries) for (m in listOf(0.0, 35.0, 940.0, 999.6, 4200.0, 250000.0)) {
            val g = NavProgress(turn, 0, if (m > 900) "" else "Zastron Street", m, m * 2, 60.0, false, false, emptyList())
            val i = (s.build(st.copy(progress = g, arriveAt = System.currentTimeMillis() - 5000)) as NavigationTemplate).navigationInfo as RoutingInfo
            assertNotNull(i.currentStep)
        }
        assertTrue((s.build(st.copy(arrived = true)) as NavigationTemplate).navigationInfo is MessageInfo)
    }

    private fun Screen0(c: androidx.car.app.CarContext) = CarScreen(c)
}
