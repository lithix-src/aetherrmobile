package aetherrf.app

import aetherrf.app.ui.App
import aetherrf.core.LookAgain
import aetherrf.core.Offers
import aetherrf.core.SimulatedPhones
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

/** The cards of what the station asks for, and where someone turns that on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class AsksScreensTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup
    private val phones get() = it.station.phones

    @Before fun start() { it = Setup(folder.root); it.keeper.allows = true; phones.knows = SimulatedPhones.Knows.REQUESTS }
    @After fun close() = it.close()

    private fun ready(offers: Offers = Offers()) {
        it.joined(takePart = true)
        it.model.offer(offers)
        it.until("the station knows it") { it.model.shown.value.phone.trusted != null && it.model.shown.value.phone.sentAt != null && phones.offers().isNotEmpty() == offers.any }
        rule.setContent { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } }
    }
    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { val one = rule.onAllNodes(hasText(text) and hasClickAction()).onFirst(); runCatching { one.performScrollTo() }; one.performClick() }
    private fun picture(name: String) {
        rule.waitForIdle()
        val file = File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    @Test fun `someone turns it on, and the station learns how`() {
        ready()
        press("Phone")
        sees("WHEN YOUR STATION ASKS")
        sees("only as often as you chose above")
        rule.onNodeWithText("Answer at once").assertDoesNotExist()
        press("By itself")
        sees("Until then a card asks you")
        press("Show me something")
        press("Ask me what I receive")
        sees("Answer at once")
        it.until("the station knows") { phones.offers() == mapOf("look" to "itself", "show" to "tap", "ask" to "tap") }
        rule.onNodeWithText("WHEN YOUR STATION ASKS").performScrollTo()
        picture("40-asks-settings")
    }

    @Test fun `a question on every screen, answered with one press`() {
        ready(Offers(ask = true))
        val one = phones.ask("ask", """{"question":"receive_here","frequency_hz":98500000}""", by = "agent")
        sees("Does 98.5 MHz come in where you are?")
        sees("YOUR STATION’S AGENT ASKS")
        picture("41-asks-question")
        press("Phone")
        sees("Does 98.5 MHz come in where you are?")
        press("Not sure")
        it.until("the answer arrived", rule::waitForIdle) { one.answer == "unsure" }
        rule.waitForIdle()
        rule.onNodeWithText("Does 98.5 MHz come in where you are?").assertDoesNotExist()
    }

    @Test fun `a card that opens a screen`() {
        ready(Offers(show = true))
        val one = phones.ask("show", """{"screen":"signals","frequency_hz":98500000}""")
        sees("Open “Signals”?")
        sees("AN OWNER OF YOUR STATION ASKS")
        press("Open")
        sees("Listen and watch")
        it.until("the station knows", rule::waitForIdle) { one.state == "done" }
    }

    @Test fun `what an owner asked to leave out is said, and whose choice it is`() {
        phones.less = """{"paused":false,"pace_seconds":1800,"off":["wifi"]}"""
        ready()
        sees("An owner of your station asked this phone to report at most every 30 minutes and leave out Wi-Fi.")
        picture("42-asked-for-less")
        press("Phone")
        sees("Your station asked to leave this out")
        phones.less = """{"paused":true,"off":[]}"""
        it.pass(java.time.Duration.ofMinutes(2))
        press("Now")
        sees("Paused, because your station asked")
        picture("43-asked-to-pause")
    }

    @Test fun `someone lets the phone be found, and every screen says when it is looked for`() {
        phones.trusted = true
        ready()
        press("Phone")
        press("Can be found")
        sees("The phone shows it each time, and you can end it")
        it.until("the station knows") { phones.offers() == mapOf("find" to "itself") }
        rule.onNodeWithText("Can be found").performScrollTo()
        picture("44-can-be-found")
        val one = phones.search(ring = true)
        sees("THIS PHONE IS BEING LOOKED FOR")
        press("Now")
        sees("The exact place is sent only to find this phone")
        sees("Stop ringing")
        picture("45-looked-for")
        press("Stop ringing")
        it.until("it is quiet", rule::waitForIdle) { !it.finder.ringing && one.rang == 1 }
        press("End the search")
        it.until("the station knows", rule::waitForIdle) { one.state == "refused" }
        rule.waitForIdle()
        rule.onNodeWithText("THIS PHONE IS BEING LOOKED FOR").assertDoesNotExist()
        it.finder.percent = 9
        it.pass(java.time.Duration.ofSeconds(20))
        sees("this phone sent its exact place to your station at")
    }

    @Test fun `with a station from before, it says that it cannot ask yet`() {
        phones.knows = SimulatedPhones.Knows.NOTHING
        it.joined(takePart = true)
        it.model.offer(Offers(look = LookAgain.TAP))
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        rule.setContent { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } }
        press("Phone")
        sees("Your station cannot ask yet")
        assertEquals(LookAgain.TAP, it.model.shown.value.offers.look)
    }

    @Test fun `after someone ended a search a card says that no other can begin, and allows it again`() {
        phones.trusted = true
        ready(Offers(find = true))
        phones.search()
        sees("THIS PHONE IS BEING LOOKED FOR")
        press("End the search")
        sees("NOBODY CAN LOOK FOR THIS PHONE")
        picture("46-not-searched")
        press("Allow searches again")
        it.until("it is allowed", { it.pass(java.time.Duration.ofSeconds(2)); rule.waitForIdle() }) { it.model.shown.value.offers.searches == aetherrf.core.Searches.ALLOWED }
        rule.onNodeWithText("NOBODY CAN LOOK FOR THIS PHONE").assertDoesNotExist()
    }
}
