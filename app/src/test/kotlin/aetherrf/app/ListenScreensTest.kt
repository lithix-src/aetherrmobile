package aetherrf.app

import aetherrf.app.ui.App
import aetherrf.core.Phase
import aetherrf.core.SimulatedRadio
import aetherrf.core.SimulatedShows
import aetherrf.core.SimulatedStation
import aetherrf.core.StationClient
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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

/** Choosing what to listen to and to watch, and the player above it. Pictures go to build/shots, as in ScreensTest. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1500dp-xhdpi")
class ListenScreensTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup
    private val signals = listOf(94_913_347L to 39.2, 103_691_195L to 32.7, 98_492_877L to 31.2, 92_500_000L to 29.2, 100_700_000L to 23.7)

    @Before fun start() { it = Setup(folder.root); it.station.radio = SimulatedRadio(signals, mode = "hackrf") }
    @After fun close() = it.close()

    private fun show(model: AppModel = it.model) = rule.setContent {
        val shown by model.shown.collectAsState()
        App(shown, model) { it.clock.instant() }
    }

    private fun ready() { it.joined(takePart = true); it.until("the rights") { it.desk.state.value.rights.refresh }; it.until("a report") { it.model.shown.value.phone.sentAt != null } }
    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = rule.onNodeWithText(text, substring = true).assertDoesNotExist()
    private fun press(text: String) { val one = rule.onAllNodes(hasClickAction() and (hasText(text) or hasContentDescription(text))).onFirst(); runCatching { one.performScrollTo() }; one.performClick() }

    private fun picture(name: String) {
        rule.waitForIdle()
        val file = File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    private fun typed(text: String) = rule.onNodeWithContentDescription("Frequency or channel").performTextReplacement(text)
    private fun listening() { ready(); show(); press("Signals"); press("Listen and watch"); sees("Any other: 98.5 or 25") }
    private fun reports(name: String, vararg findings: String) = runBlocking {
        val login = SimulatedStation.Login("cli_$name", name, "rfc_$name", "standalone", setOf("report"))
        it.station.logins += login
        StationClient(it.station.url, login.secret).takePart(name, name)
        it.station.reports(name) += Json.parseToJsonElement("""{"found_at":"${it.clock.instant()}","place":{"latitude":51.48,"longitude":0,"accuracy_m":800},"findings":[${findings.joinToString(",")}]}""").jsonObject
    }

    @Test fun `a frequency that no list has is typed and played`() {
        listening()
        typed("101.1")
        sees("Radio, 101.1 MHz")
        picture("17-typed")
        press("Play what you typed")
        it.until("it plays") { it.desk.tuner.state.value?.let { air -> air.phase == Phase.PLAYING && air.broadcast.frequencyHz == 101_100_000L } == true }
        typed("30")
        sees("Television, Channel 30")
        press("Play what you typed")
        it.until("the channel") { it.desk.tuner.state.value?.broadcast?.frequencyHz == 569_000_000L }
    }

    @Test fun `what cannot be played is said, and nothing is asked of the station`() {
        listening()
        typed("121.5"); press("Play what you typed")
        sees("no public broadcast")
        typed("98.55")
        gone("no public broadcast")
        press("Play what you typed")
        sees("Try 98.5 or 98.6")
        assertTrue(it.station.controls.jobs.isEmpty())
    }

    @Test fun `television is not promised to a login that cannot watch`() {
        it.joined(takePart = true)
        it.station.logins.last().let { mine -> it.station.logins[it.station.logins.size - 1] = SimulatedStation.Login(mine.id, mine.name, mine.secret, mine.kind, mine.scopes, profiles = mine.profiles - "watch") }
        it.pass(Duration.ofMinutes(2))
        it.until("the rights") { it.desk.state.value.rights.let { may -> may.listen != null && may.watch == null } }
        show(); press("Signals"); press("Listen and watch")
        typed("25"); press("Play what you typed")
        sees("this login cannot watch")
        assertTrue(it.station.controls.jobs.isEmpty())
    }

    @Test fun `the list says who found what, and this phone is one of them`() {
        reports("Tablet", """{"kind":"signal","state":"found","basis":"person","frequency_hz":101100000}""", """{"kind":"signal","state":"nothing","basis":"person","frequency_hz":98500000}""",
            """{"kind":"signal","state":"found","basis":"measured","frequency_hz":433920000}""", """{"kind":"wifi","state":"found","basis":"measured","count":7,"level_dbm":-50}""")
        listening()
        press("FM")
        rule.onNodeWithContentDescription("101.1 MHz, found by Tablet").assertExists()
        sees("4 cells, strongest −91 dBm")
        sees("14 networks, strongest −48 dBm")
        sees("Wi-Fi: 7, strongest −50 dBm")
        sees("433.92 MHz")
        press("Who found them")
        sees("The station: looked, and did not find it: 101.1")
        sees("Tablet: comes in there, somebody says")
        sees("Tablet: does not come in there, somebody says")
        picture("18-found")
        press("101.1 MHz, found by Tablet")
        it.until("it plays") { it.desk.tuner.state.value?.broadcast?.frequencyHz == 101_100_000L }
    }

    @Test @Config(qualifiers = "w360dp-h732dp-xxhdpi")
    fun `every channel of a full list can be reached without scrolling`() {
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(manyTv = true, moreFm = 20))
        listening()
        fun tiles() = rule.onAllNodes(hasClickAction() and hasContentDescription("Channel ", substring = true))
        assertEquals(25, tiles().fetchSemanticsNodes().size)
        for (i in 0 until 25) tiles()[i].assertIsDisplayed()
        // In the order of the numbers, and what was not there lately says so.
        assertEquals("Channel 6", tiles()[0].fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single())
        rule.onNodeWithContentDescription("Channel 26, not in the station’s newest look").assertExists()
        picture("19-choose")
        press("FM")
        picture("20-choose-fm")
    }

    @Test @Config(qualifiers = "w360dp-h732dp-xxhdpi")
    fun `the player is in view at once, wherever the list was, and stays there`() {
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(manyTv = true, moreFm = 60))
        it.station.controls.busy = true
        listening()
        press("Channel 36")
        sees("Waiting for the station’s radio")
        rule.onNodeWithText("Waiting for the station’s radio").assertIsDisplayed()
        rule.onAllNodes(hasClickAction() and hasText("Stop")).onFirst().assertIsDisplayed()
        picture("21-starting")
        it.station.controls.busy = false
        sees("9.1 MADE-UP")
        picture("22-watching")
        press("FM"); press("Who found them")
        rule.onNodeWithText("Found, with nothing to play").performScrollTo()
        rule.onNodeWithText("Received").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        rule.onNodeWithContentDescription("98.5 MHz").performScrollTo().performClick()
        sees("Heard, in stereo")
        rule.onNodeWithText("Heard, in stereo").assertIsDisplayed()
        picture("23-listening")
    }

    @Test fun `what cannot be played says why where the picture would be`() {
        it.station.controls.decline = "adapter_unavailable"
        listening()
        press("Channel 25")
        sees("No radio of this station can do this")
        press("Close")
        gone("No radio of this station can do this")
    }

    @Test @Config(qualifiers = "w732dp-h360dp-land-xxhdpi")
    fun `on its side the phone shows the player first`() {
        listening()
        press("Channel 25")
        sees("9.1 MADE-UP")
        rule.onNodeWithContentDescription("Channel 25").performScrollTo().assertIsDisplayed()
        press("Channel 33")
        it.until("the other channel") { it.desk.tuner.state.value?.let { air -> air.broadcast.frequencyHz == 587_000_000L && air.phase == Phase.PLAYING } == true }
        picture("24-on-its-side")
    }

    @Test fun `a list that is longer than the station tells says so`() {
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(moreFm = 60))
        listening()
        press("FM")
        sees("14 weaker ones")
        press("Who found them")
        sees("on the air, but could not be received: 107.1")
    }

    @Test fun `a phone that is switched off says so, and not that nothing is there`() {
        it.joined(takePart = false)
        it.until("the rights") { it.desk.state.value.rights.refresh }
        show(); press("Signals"); press("Listen and watch")
        sees("Switched off, under Phone")
        gone("found none")
    }
}
