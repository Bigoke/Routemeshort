package za.co.houtenhuiz.routemeshort

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import za.co.houtenhuiz.routemeshort.data.Locator
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.sys.NextStopWidget
import za.co.houtenhuiz.routemeshort.ui.AppRoot

class MainActivity : ComponentActivity() {
    val vm: AppViewModel by viewModels()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (state == null) handle(intent)
        setContent { AppRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        if (i?.action == NextStopWidget.START) {
            val trip = i.getStringExtra("trip") ?: return; val day = i.getLongExtra("day", 0)
            vm.tab(Screen.Home); vm.open(Screen.TripView(trip))
            if (Locator.allowed(this) && NavSession.state.value == null) NavSession.start(this, trip, day)
            return
        }
        if (i?.action == za.co.houtenhuiz.routemeshort.sys.Notes.LOG) { vm.tab(Screen.LogView); return }
        if (i?.action == za.co.houtenhuiz.routemeshort.sys.Notes.CARE) { vm.tab(Screen.Home); return }
        val text = when (i?.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> i.dataString
            else -> null
        }
        if (!text.isNullOrBlank()) vm.incoming(text)
    }
}
