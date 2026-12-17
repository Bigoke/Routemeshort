package za.co.houtenhuiz.routemeshort

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import za.co.houtenhuiz.routemeshort.core.Turn
import za.co.houtenhuiz.routemeshort.ui.TurnArrow

/** One picture with every arrow. */
class ArrowTest {
    @get:Rule val rule = createComposeRule()

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun arrows() {
        rule.setContent {
            FlowRow(Modifier.fillMaxSize().background(Color.Black).padding(top = 60.dp, start = 8.dp)) { Turn.entries.forEach { TurnArrow(it, 2, Color.White, Modifier.padding(10.dp).size(110.dp)) } }
        }
        rule.waitForIdle(); Thread.sleep(1500)
        for (c in listOf("mkdir -p /data/local/tmp/shots", "screencap -p /data/local/tmp/shots/00-arrows.png"))
            ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    }
}
