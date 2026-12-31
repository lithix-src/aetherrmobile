package aetherrf.app

import aetherrf.app.ui.App
import aetherrf.core.SimulatedRadio
import aetherrf.core.SimulatedShows
import aetherrf.core.SimulatedStation
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The pictures of the README, all as one phone shows them. They go to build/shots/readme, and from there to docs/screens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ReadmePicturesTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup
    private val signals = listOf(94_913_347L to 39.2, 103_691_195L to 32.7, 98_492_877L to 31.2, 92_500_000L to 29.2, 100_700_000L to 23.7)

    @Before fun start() { it = Setup(folder.root); it.station.radio = SimulatedRadio(signals, mode = "hackrf") }
    @After fun close() = it.close()

    private fun show() = rule.setContent { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } }
    private fun ready() { it.joined(takePart = true); it.until("the rights") { it.desk.state.value.rights.refresh }; it.until("a report") { it.model.shown.value.phone.sentAt != null }; show() }
    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { val one = rule.onAllNodes(hasClickAction() and (hasText(text) or hasContentDescription(text))).onFirst(); runCatching { one.performScrollTo() }; one.performClick() }

    private fun picture(name: String, top: String? = null) {
        top?.let { rule.onAllNodesWithText(it, substring = true).onFirst().performScrollTo() }
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("780 x 1688", "${bitmap.width} x ${bitmap.height}")
        val file = File(System.getProperty("shots")!!, "readme/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    @Test fun `what is here now, and switched off`() {
        ready()
        sees("Channel 25")
        sees("Strongest signals")
        picture("now")
        rule.onNode(isToggleable()).performClick()
        sees("Off means off")
        picture("off")
    }

    @Test fun `every detected signal`() {
        ready()
        press("Signals")
        sees("Every kind 5")
        sees("92.5 MHz")
        picture("signals")
    }

    @Test fun listening() {
        ready()
        press("Signals"); press("Listen and watch"); press("98.5")
        sees("Heard, in stereo")
        sees("A song, by An artist")
        picture("listen", top = "Listen and watch")
    }

    @Test fun `asking the agent`() {
        ready()
        press("Ask")
        sees("Ask Maxwell")
        rule.onNodeWithContentDescription("Your question").performTextInput("What is on the air right now?")
        press("Ask the question")
        sees("in none of its sources")
        picture("ask", top = "Ask Maxwell")
    }

    @Test fun `the map`() {
        it.joined(takePart = false)
        it.until("the rights") { it.desk.state.value.rights.refresh }
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(sourceId = it.store.read()!!.sourceId, places = listOf(Triple(51.48, 0.0, true), Triple(52.1, 0.3, false))))
        show()
        press("Map")
        press("Show where I am")
        sees("Known to about 12 m")
        sees("1 place")
        it.until("the map itself") { "world" in it.desk.tiles.value }
        rule.mainClock.advanceTimeBy(500)
        it.until("the near piece of it") { "45_0" in it.desk.tiles.value }
        if (SimulatedStation.map == null) return // The tiny made-up map of the tests is no picture for the README.
        it.until("the piece west of Greenwich") { "45_-15" in it.desk.tiles.value }
        repeat(10) { Thread.sleep(100); rule.waitForIdle() } // The pieces are drawn in the background, which no test can see.
        picture("map")
    }

    @Test fun `what the phone senses`() {
        it.keeper.allows = true
        ready()
        press("Phone")
        sees("about every 5 minutes")
        picture("phone")
    }

    @Test fun `joining a station`() {
        it.model.inSight(true)
        val link = it.invited("report")
        show()
        rule.runOnIdle { it.model.scanned(link) }
        sees("Encrypted, certificate checked")
        picture("confirm")
    }

    @Test fun `a phone that only reports`() {
        it.joined(takePart = true, link = it.invited("report"))
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        show()
        sees("This login only reports")
        picture("report-only")
    }
}
