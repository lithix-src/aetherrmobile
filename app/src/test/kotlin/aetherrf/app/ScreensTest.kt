package aetherrf.app

import aetherrf.app.ui.App
import aetherrf.app.ui.Ink
import aetherrf.app.ui.ScanScreen
import aetherrf.app.ui.scale
import aetherrf.core.CellGroup
import aetherrf.core.CellLook
import aetherrf.core.FieldLook
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.Network
import aetherrf.core.SimulatedRadio
import aetherrf.core.WhyNot
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** The screens, with a made-up station. It writes the pictures to build/shots, and those in docs/screens come from ReadmePicturesTest. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup

    @Before fun start() { it = Setup(folder.root) }
    @After fun close() = it.close()

    private fun show() = rule.setContent {
        val shown by it.model.shown.collectAsState()
        App(shown, it.model) { it.clock.instant() }
    }

    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { rule.onNodeWithText(text).performScrollIfNeeded().performClick() }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollIfNeeded() = also { runCatching { it.performScrollTo() } }

    private fun picture(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val file = File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    @Test fun `someone scans the code, joins and takes part`() {
        rule.setContent {
            val shown by it.model.shown.collectAsState()
            if (shown.stage is Stage.Scan) Box(Modifier.background(Ink.ground)) { ScanScreen((shown.stage as Stage.Scan).problem, it.model::scanned) { m, _ -> Box(m.background(Ink.raised)) } }
            else App(shown, it.model) { it.clock.instant() }
        }
        it.model.inSight(true)
        sees("Scan the code of your station")
        picture("1-scan")
        rule.runOnIdle { it.model.scanned(it.link) }
        sees("Encrypted, certificate checked")
        rule.onNodeWithText("station.example.ts.net").assertIsDisplayed()
        picture("2-confirm")
        press("Join")
        sees("Android will ask you")
        sees("Station online")
        picture("3-allow")
        press("Take part")
        sees("Last report")
        rule.onNode(isToggleable()).assertIsOn()
    }

    @Test @Config(qualifiers = "w390dp-h1420dp-xhdpi")
    fun `the live screen shows the phone and the station`() {
        it.station.radio = SimulatedRadio(mode = "hackrf")
        it.joined(takePart = true)
        for (dbm in listOf(-88, -86, -90, -95, null, null, -99, -97, -93, -91)) {
            it.senses.cells = if (dbm == null) CellLook.NotLooked(WhyNot.TOO_OLD) else CellLook.Found(listOf(CellGroup("5g", 1, -103), CellGroup("4g", 3, dbm)))
            it.senses.field = FieldLook.Measured(48 + listOf(0.3, 1.6, -0.8, 0.4)[-(dbm ?: 0) % 4], reliable = true)
            val before = it.senses.looks
            it.until("a look", { it.pass(Duration.ofSeconds(2)) }) { it.senses.looks > before }
        }
        show()
        sees("Strongest of 4")
        press("Show the curves")
        sees("94.9 MHz")
        sees("38.5 dB")
        sees("14 networks")
        sees("9 devices")
        sees("Strongest −62 dBm")
        sees("48 µT")
        sees("Lately 47 to 50 µT")
        sees("To the station over mobile data")
        rule.onNodeWithContentDescription("Strongest cell tower lately", substring = true).assertIsDisplayed()
        picture("4-now")
    }

    @Test @Config(qualifiers = "w390dp-h1420dp-xhdpi")
    fun `without a network it says what waits, and what is old`() {
        it.joined(takePart = true)
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        it.until("the station was read") { it.model.shown.value.reach == Reach.ONLINE }
        it.senses.network = Network.None
        it.senses.cells = CellLook.Nothing
        it.station.silent = true
        it.pass(Duration.ofMinutes(1))
        it.until("it is silent") { it.model.shown.value.reach == Reach.SILENT }
        show()
        sees("1 report waits here")
        sees("Looked, and found none")
        sees("It is not live")
        sees("Made up: the station simulates")
        picture("5-no-network")
    }

    @Test @Config(qualifiers = "w390dp-h1000dp-xhdpi")
    fun `off means off, and the phone's own page says what left it`() {
        it.joined(takePart = true)
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        show()
        press("Phone")
        sees("51.48, 0.00")
        sees("3, −91 dBm")
        sees("14, −48 dBm")
        sees("9, −62 dBm")
        sees("The station cannot take it yet")
        press("Now")
        rule.onNode(isToggleable()).performClick()
        sees("Off means off")
        rule.onNode(isToggleable()).assertIsOff()
        picture("7-off")
    }

    @Test fun `the scale of the curve fits the levels`() {
        assertEquals(-110..-80, scale(emptyList()))
        for (known in listOf(listOf(-91), listOf(-86, -99), listOf(-60, -125), listOf(-140), listOf(-44))) {
            val scale = scale(known)
            assertTrue("$known in $scale", known.all { it in scale } && scale.last - scale.first >= 30)
        }
    }

    @Test fun `could not look is never shown as none`() {
        it.senses.cells = CellLook.NotLooked(WhyNot.NOT_ALLOWED)
        it.joined(takePart = true)
        show()
        sees("Could not look")
        sees("Allow the exact location")
        rule.onNodeWithText("Looked, and found none").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w390dp-h1420dp-xhdpi")
    fun `each of Wi-Fi and Bluetooth says for itself that there was none, or why it could not look`() {
        it.senses.nearby[Nearby.WIFI] = NearbyLook.Nothing
        it.senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.NEARBY_NOT_ALLOWED)
        it.joined(takePart = true)
        show()
        sees("Looked, and found none")
        sees("Could not look")
        sees("Allow nearby devices")
        picture("8-could-not-look")
    }

    @Test @Config(qualifiers = "w390dp-h1420dp-xhdpi")
    fun `a sense that is switched off says so, and never none`() {
        it.joined(takePart = true)
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        show()
        press("Phone")
        for (name in listOf("Cell towers", "Wi-Fi", "Bluetooth", "Magnetic field")) {
            val one = rule.onNode(isToggleable() and hasText(name))
            one.performScrollIfNeeded().assertIsOn().performClick()
            one.assertIsOff()
        }
        press("Now")
        rule.onAllNodesWithText("Switched off", substring = true).assertCountEquals(4)
        rule.onNodeWithText("Looked, and found none").assertDoesNotExist()
        rule.onNodeWithText("Could not look").assertDoesNotExist()
        picture("9-switched-off")
    }

    @Test @Config(qualifiers = "w390dp-h1500dp-xhdpi")
    fun `the background has a switch, and a choice of how often`() {
        it.keeper.allows = true
        it.joined(takePart = true)
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        show()
        press("Phone")
        sees("about every 5 minutes")
        rule.onNodeWithText("only if the location is allowed", substring = true).assertDoesNotExist()
        picture("6-phone")
        press("Sparing")
        sees("often looks quiet there")
        rule.onNode(isToggleable() and hasText("Go on with the screen off")).performScrollIfNeeded().assertIsOn().performClick()
        assertEquals(false, it.model.shown.value.kept)
    }

    @Test @Config(qualifiers = "w390dp-h1500dp-xhdpi")
    fun `it says when Android does not let it go on out of sight`() {
        it.joined(takePart = true)
        show()
        press("Phone")
        sees("only if the location is allowed")
    }

    @Test fun `a magnetic field that the phone does not trust says so`() {
        it.senses.field = FieldLook.Measured(212.0, reliable = false)
        it.joined(takePart = true)
        show()
        sees("212 µT")
        sees("not sure of this value")
    }

    @Test fun `a permission that two senses need is offered once`() {
        it.senses.cells = CellLook.NotLooked(WhyNot.NOT_ALLOWED)
        it.senses.nearby[Nearby.WIFI] = NearbyLook.NotLooked(WhyNot.NOT_ALLOWED)
        it.joined(takePart = true)
        show()
        sees("Allow the exact location")
        rule.onAllNodesWithText("Allow the exact location").assertCountEquals(1)
    }

    @Test fun `disconnecting asks once more`() {
        it.joined(takePart = false)
        show()
        press("Phone")
        press("Disconnect from the station")
        sees("End the login")
        press("Disconnect now")
        sees("Scan the code of your station")
    }
}
