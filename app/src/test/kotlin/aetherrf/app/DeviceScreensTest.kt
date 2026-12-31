package aetherrf.app

import aetherrf.app.ui.App
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The screens for each of the three logins that an owner can give a device. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class DeviceScreensTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup

    @Before fun start() { it = Setup(folder.root) }
    @After fun close() = it.close()

    private fun show() = rule.setContent { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } }
    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { val one = rule.onNode(hasText(text) and hasClickAction()); runCatching { one.performScrollTo() }; one.performClick() }
    private fun not(vararg texts: String) = texts.forEach { rule.onNode(hasClickAction() and hasText(it)).assertDoesNotExist() }
    private fun picture(name: String) {
        rule.waitForIdle()
        val file = File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    @Test fun `someone joins with a one-time code, and sees what the login may`() {
        it.model.inSight(true)
        val link = it.invited("report")
        show()
        rule.runOnIdle { it.model.scanned(link) }
        sees("Encrypted, certificate checked")
        sees("chosen at the station")
        picture("20-device-confirm")
        press("Join")
        sees("Android will ask you")
        sees("It may report. Nothing else")
        picture("21-device-allow")
    }

    @Test fun `a login that only reports has two screens, and says why`() {
        it.joined(takePart = true, link = it.invited("report"))
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        show()
        sees("This phone takes part")
        sees("This login only reports")
        not("Signals", "Map", "Ask", "Refresh")
        rule.onNodeWithText("Asking the station").assertDoesNotExist()
        picture("22-report-only")
        press("Phone")
        sees("Report. Nothing else")
        sees("join again once")
        picture("23-report-only-phone")
    }

    @Test fun `a login that reports and views has no button that uses the radio`() {
        it.joined(takePart = false, link = it.invited("report", "observe", "locate"))
        it.until("the rights were read") { it.desk.state.value.known && it.model.shown.value.station != null }
        show()
        sees("Strongest signals")
        not("Refresh", "Listen", "Watch", "Ask")
        rule.onNode(hasText("Map") and isSelectable()).performClick()
        sees("This phone has reported nothing with a place")
    }

    @Test fun `a login that may not report offers no way to take part`() {
        it.joined(takePart = true, link = it.invited("observe", "locate"))
        it.until("the station was read") { it.model.shown.value.station != null }
        show()
        sees("Strongest signals")
        sees("This login does not report")
        not("Take part", "Delete what it reported")
        press("Phone")
        not("Delete what this phone reported")
        assert(it.senses.looks == 0)
    }

    @Test fun `a used code offers only a new one`() {
        val link = it.invited("report")
        it.station.logins.last().hash = "somebody else"
        it.model.inSight(true)
        show()
        rule.runOnIdle { it.model.scanned(link) }
        sees("Encrypted, certificate checked")
        press("Join")
        sees("revoke this login at the station now")
        not("Join", "Try again")
        picture("24-code-used")
        press("Scan a new code")
        sees("Scan the code of your station")
    }

    @Test fun `disconnecting without an answer leaves the choice to the person`() {
        it.joined(takePart = false, link = it.invited("report"))
        it.station.silent = true
        show()
        press("Phone")
        press("Disconnect from the station")
        sees("deletes what this phone reported")
        press("Disconnect now")
        sees("still valid")
        picture("25-leaving")
        press("Forget the station anyway")
        sees("Scan the code of your station")
    }
}
