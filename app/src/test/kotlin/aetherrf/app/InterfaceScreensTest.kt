package aetherrf.app

import aetherrf.app.ui.App
import aetherrf.core.Phase
import aetherrf.core.SimulatedRadio
import aetherrf.core.SimulatedShows
import aetherrf.core.SimulatedStation
import aetherrf.core.StationClient
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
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

/** The screens that follow the station's new interface. Pictures go to build/shots, as in ScreensTest. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1500dp-xhdpi")
class InterfaceScreensTest {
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

    @Test fun `the first screen says what arrives here, what is new and how things are`() {
        ready(); show()
        sees("Channel 25")
        sees("usually 5 in the same time")
        sees("Looked 4 min ago, looks by itself every 30 min")
        sees("Strongest signals")
        sees("The station was off for 65 minutes")
        sees("Look here")
        // Nobody looked for weather radio, which is not none.
        rule.onNodeWithContentDescription("Weather radio: nobody looked", substring = true).assertExists()
        rule.onNodeWithContentDescription("Aircraft: 14", substring = true).assertExists()
        picture("10-now")
    }

    @Test fun `a refresh shows how far it is, and can be stopped`() {
        ready(); show()
        sees("Channel 25")
        press("Refresh")
        sees("2 of 9 looks done")
        picture("11-refresh")
        press("Stop looking")
        it.until("it ended") { "DELETE /v1/refresh" in it.station.requests }
        sees("Refresh")
    }

    @Test fun `a phone that joined before sees everything and is told how to get the buttons`() {
        it.joinedBefore()
        val old = it.open()
        old.inSight(true)
        it.until("the rights were read") { old.desk.value!!.state.value.known && old.shown.value.station != null }
        show(old)
        sees("Strongest signals")
        for (text in listOf("Refresh", "Listen", "Watch", "Ask")) rule.onNode(hasClickAction() and hasText(text)).assertDoesNotExist()
        press("Phone")
        sees("join again once")
        old.inSight(false)
    }

    @Test fun `all signals can be filtered by kind`() {
        ready(); show()
        press("All 5 detected signals")
        sees("Detected signals")
        sees("Every kind 5")
        sees("92.5 MHz")
        sees("14 heard")
        sees("Nobody listened")
        picture("12-signals")
    }

    @Test fun `listening says what is heard, and can be recorded and stopped`() {
        ready(); show()
        press("Signals"); press("Listen and watch")
        sees("FM stations that arrive")
        press("98.5")
        sees("Heard, in stereo")
        sees("MADE-UP")
        sees("A song, by An artist")
        sees("the station’s other scans wait")
        picture("13-listen")
        press("Record")
        sees("Recording")
        press("Now")
        sees("Stop") // What plays stays in reach on every screen.
        press("Stop")
        it.until("it is kept") { it.station.controls.jobs.single().state == "succeeded" }
        gone("Recording")
    }

    @Test fun `a television channel shows its programs, and never offers a closed one`() {
        ready(); show()
        press("Watch")
        sees("9.1 MADE-UP")
        sees("9.2 KIDS")
        sees("9.3 CLOSED, encrypted")
        rule.onNode(hasClickAction() and hasText("9.3 CLOSED, encrypted")).assertDoesNotExist()
        picture("14-watch")
        press("9.2 KIDS")
        it.until("the other program") { it.desk.tuner.state.value?.broadcast?.program == 4 }
        press("Stop")
        it.until("the end") { it.station.controls.jobs.none { j -> j.state == "running" } }
    }

    private fun typed(text: String) = rule.onNodeWithContentDescription("Frequency or channel").performTextReplacement(text)
    private fun listening() { ready(); show(); press("Signals"); press("Listen and watch"); sees("Type a frequency or a channel") }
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
        rule.onNodeWithContentDescription("101.1 MHz, found by Tablet").assertExists()
        sees("4 cells, strongest −91 dBm")
        sees("14 networks, strongest −48 dBm")
        sees("Wi-Fi: 7, strongest −50 dBm")
        sees("433.92 MHz")
        press("Who found them")
        sees("The station: looked, and did not find it\nTablet: comes in there, somebody says")
        sees("Tablet: does not come in there, somebody says")
        picture("18-found")
        press("101.1 MHz, found by Tablet")
        it.until("it plays") { it.desk.tuner.state.value?.broadcast?.frequencyHz == 101_100_000L }
    }

    @Test fun `a long list opens`() {
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(moreFm = 60))
        listening()
        gone("on the air, but could not be received")
        press("All 51, and who found them")
        sees("107.1 MHz")
        sees("14 weaker ones")
        sees("on the air, but could not be received")
    }

    @Test fun `a phone that is switched off says so, and not that nothing is there`() {
        it.joined(takePart = false)
        it.until("the rights") { it.desk.state.value.rights.refresh }
        show(); press("Signals"); press("Listen and watch")
        sees("Switched off, under Phone")
        gone("found none")
    }

    @Test fun `static is said to be static`() {
        it.station.controls.heard = false
        ready(); show()
        press("Signals"); press("Listen and watch"); press("98.5")
        sees("Probably only static")
    }

    @Test fun `asking shows the answer, its sources, and that a model wrote it`() {
        ready(); show()
        press("Ask")
        sees("Ask Maxwell")
        rule.onNodeWithContentDescription("Your question").performTextInput("What is on the air right now?")
        press("Ask the question")
        sees("WRITTEN BY A MODEL, NO EVIDENCE")
        sees("1 Scan")
        sees("12 km")
        sees("in none of its sources")
        picture("15-ask")
    }

    @Test fun `what the agent offers to play starts with a press`() {
        ready(); show()
        press("Ask")
        press("Play 94.9 MHz")
        sees("Listen to MADE-UP, 94.9 MHz")
        assertTrue(it.station.controls.jobs.isEmpty())
        press("Listen to MADE-UP, 94.9 MHz")
        it.until("it plays") { it.desk.tuner.state.value?.phase == Phase.PLAYING }
    }

    @Test fun `without a model it says who can add one`() {
        it.station.controls.agent = null
        ready(); show()
        press("Ask")
        sees("no model to ask")
    }

    @Test fun `the map shows who said where, and where this phone had no network`() {
        it.joined(takePart = false)
        it.until("the rights") { it.desk.state.value.rights.refresh }
        it.station.radio = SimulatedRadio(signals, mode = "hackrf", shows = SimulatedShows(sourceId = it.store.read()!!.sourceId, places = listOf(Triple(51.48, 0.0, true), Triple(52.1, 0.3, false))))
        show()
        press("Map")
        sees("1 place")
        sees("does not say where it is itself")
        it.until("the map itself") { "world" in it.desk.tiles.value }
        rule.mainClock.advanceTimeBy(500)
        it.until("the near piece of it") { "45_0" in it.desk.tiles.value }
        picture("16-map")
        press("Heard 2")
        sees("KLM1023")
        sees("38,000 ft, descending")
        press("Key")
        sees("An aircraft")
        press("Aircraft and ships")
        press("Heard 0")
        sees("switched off above")
        assertEquals(0, it.station.requests.count { r -> r.startsWith("POST /v1/jobs") || r == "POST /v1/refresh" })
    }

    @Test fun `a map on which nobody listened says so`() {
        it.station.radio = SimulatedRadio(signals, shows = SimulatedShows(listened = false))
        ready(); show()
        press("Map")
        press("Heard 0")
        sees("Nobody listened for aircraft")
    }

    @Test fun `buoys and stations on land are drawn and named as such`() {
        it.station.radio = SimulatedRadio(signals, shows = SimulatedShows(others = true))
        ready(); show()
        press("Map")
        it.until("the map says what is on it", rule::waitForIdle) { rule.onAllNodes(hasContentDescription("1 aircraft, 2 ships, 4 others", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        press("Heard 7")
        sees("Buoy or beacon, only on charts")
        press("Key")
        sees("A buoy or beacon")
        picture("17-map-others")
    }

    /** Out of sight Android may cut the network. What failed then would stand on the map when someone comes back. */
    @Test fun `out of sight the map is not read, and back in sight it is read at once`() {
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        fun reads() = it.station.requests.count { r -> r == "GET /v1/positions" }
        ready()
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        rule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } } }
        press("Map")
        it.until("it was read", rule::waitForIdle) { reads() == 1 && it.desk.state.value.map != null }
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        it.station.silent = true
        rule.mainClock.advanceTimeBy(120_000)
        rule.waitForIdle()
        assertEquals(1, reads())
        it.station.silent = false
        rule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        it.until("it was read again", rule::waitForIdle) { reads() == 2 }
        gone("could not be read")
    }

    @Test fun `a map that could not be read says only that, and tries again soon`() {
        ready(); show()
        press("Map")
        it.until("it was read", rule::waitForIdle) { it.desk.state.value.map != null }
        it.station.loseReply += "GET /v1/mesh"
        rule.mainClock.advanceTimeBy(31_000)
        sees("could not be read just now, so this is as it was")
        gone("does not answer") // The line on top says how the station is.
        it.station.loseReply.clear()
        rule.mainClock.advanceTimeBy(6_000)
        it.until("it is read again", rule::waitForIdle) { it.desk.state.value.mapProblem == null }
    }

    @Test @Config(qualifiers = "w360dp-h640dp-hdpi")
    fun `every screen fits a small phone`() {
        ready(); show()
        for (tab in listOf("Signals", "Map", "Ask", "Phone", "Now")) { press(tab); picture("small-$tab") }
    }
}
