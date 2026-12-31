package aetherrf.app

import aetherrf.core.Ended
import aetherrf.core.HowOften
import aetherrf.core.Network
import aetherrf.core.Via
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration

/** Taking part while the app is out of sight. Android is made up here: AndroidKeeperTest has what is asked of it. */
@RunWith(RobolectricTestRunner::class)
class BackgroundModelTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var it: Setup
    private val shown get() = it.model.shown.value

    @Before fun start() { it = Setup(folder.root); it.keeper.allows = true }
    @After fun close() { it.model.takePart(false); it.close() }

    private fun takesPart() { it.joined(takePart = true); it.until("a report") { shown.phone.sentAt != null } }
    private fun away() { it.model.inSight(false); it.until("it sleeps") { it.keeper.wakes != null && !it.keeper.awake } }

    /** The alarm rings, as Android would let it. */
    private fun wake(after: Duration) { it.keeper.wakes = null; it.clock.pass(after); it.model.changed(); it.until("it sleeps again") { it.keeper.wakes != null && !it.keeper.awake } }

    @Test fun `it goes on out of sight, and sleeps until the next report is due`() {
        takesPart()
        assertTrue(it.keeper.running && shown.kept)
        away()
        assertTrue(it.sensing)
        assertEquals(HowOften.USUAL.places, it.placesEvery)
        assertTrue(it.keeper.wakes!! <= Duration.ofMinutes(5))
        val looks = it.senses.looks
        it.pass(Duration.ofMinutes(4))
        assertEquals("the phone looked while it should sleep", looks, it.senses.looks)
        wake(Duration.ofMinutes(5))
        assertEquals(2, it.source.reports.size)
    }

    @Test fun `out of sight the station is not read, and in sight it is again`() {
        takesPart()
        it.until("the station was read") { shown.reach == Reach.ONLINE }
        away()
        val reads = it.station.requests.count { one -> one == "GET /v1/station" }
        it.pass(Duration.ofMinutes(10))
        assertEquals(reads, it.station.requests.count { one -> one == "GET /v1/station" })
        it.model.inSight(true)
        it.until("it is read again") { it.station.requests.count { one -> one == "GET /v1/station" } > reads }
        assertEquals(1, it.keeper.starts)
    }

    @Test fun `a network that goes and comes back is noticed before the time is over`() {
        takesPart()
        away()
        it.senses.network = Network.None
        wake(Duration.ofSeconds(20))
        assertEquals(1, shown.phone.waiting)
        assertEquals(1, runBlocking { it.outbox.read() }.size)
        it.senses.network = Network.Has(Via.CELLULAR, null)
        wake(Duration.ofMinutes(1))
        assertEquals(0, shown.phone.waiting)
        assertEquals(3, it.source.reports.size)
    }

    @Test fun `without the background it pauses out of sight, and Android is not asked`() {
        it.joined(takePart = false)
        it.model.inBackground(false)
        it.model.takePart(true)
        it.until("a report") { shown.phone.sentAt != null }
        assertEquals(0, it.keeper.starts)
        it.model.inSight(false)
        assertFalse(it.sensing)
        assertFalse(it.open().shown.value.background)
    }

    @Test fun `the background can be switched while it takes part`() {
        takesPart()
        it.model.inBackground(false)
        assertFalse(it.keeper.running || shown.kept)
        assertTrue(shown.phone.on)
        it.model.inBackground(true)
        assertTrue(it.keeper.running && shown.kept)
    }

    @Test fun `when Android allows it later, it is asked again`() {
        it.keeper.allows = false
        takesPart()
        assertFalse(shown.kept)
        it.keeper.allows = true
        it.until("it is kept", { it.pass(Duration.ofSeconds(2)) }) { shown.kept }
    }

    @Test fun `off ends everything at once, and deletes what waited`() {
        takesPart()
        it.senses.network = Network.None
        away()
        wake(Duration.ofMinutes(5))
        assertFalse(runBlocking { it.outbox.read() }.isEmpty())
        it.model.takePart(false) // As the button of the notification does it.
        assertFalse(it.sensing || it.keeper.running || shown.kept)
        it.until("nothing waits") { runBlocking { it.outbox.read() }.isEmpty() }
        it.senses.network = Network.Has(Via.WIFI, null)
        it.model.inSight(true)
        it.pass(Duration.ofMinutes(10))
        assertEquals(1, it.source.reports.size)
    }

    @Test fun `disconnecting deletes what waited`() {
        takesPart()
        it.senses.network = Network.None
        it.pass(Duration.ofSeconds(10))
        it.until("one waits") { shown.phone.waiting == 1 }
        it.model.disconnect()
        it.until("nothing waits") { runBlocking { it.outbox.read() }.isEmpty() }
        assertFalse(it.keeper.running)
    }

    @Test fun `if the station ends it out of sight, a notification says why`() {
        takesPart()
        away()
        it.station.sources.clear()
        it.clock.pass(Duration.ofMinutes(5))
        it.model.changed()
        it.until("it ended") { it.keeper.ended != null }
        assertEquals(Ended.REMOVED.words, it.keeper.ended)
        assertFalse(it.sensing || it.keeper.running || it.keeper.awake)
        assertFalse(it.store.read()!!.takesPart)
    }

    @Test fun `if it ends in sight, the screen says so, and no notification`() {
        takesPart()
        it.station.sources.clear()
        it.pass(Duration.ofMinutes(6))
        it.until("it ended") { shown.phone.ended != null }
        assertNull(it.keeper.ended)
    }

    @Test fun `if Android refuses after all, it pauses out of sight`() {
        takesPart()
        away()
        it.model.notKept()
        assertFalse(it.sensing || shown.kept)
    }

    @Test fun `how often is remembered and counts at once`() {
        takesPart()
        it.model.howOften(HowOften.OFTEN)
        away()
        assertTrue(it.keeper.wakes!! <= Duration.ofMinutes(2))
        assertEquals(HowOften.OFTEN.places, it.placesEvery)
        assertEquals(HowOften.OFTEN, it.open().shown.value.often)
    }

    @Test fun `what waited is sent after the app was ended and opened again`() {
        takesPart()
        it.senses.network = Network.None
        away()
        wake(Duration.ofMinutes(5))
        val waited = runBlocking { it.outbox.read() }.size
        assertTrue(waited > 0)
        it.end()
        it.senses.network = Network.Has(Via.WIFI, null)
        val again = it.open()
        assertTrue(again.goesOn)
        again.inSight(true)
        it.until("all were sent") { it.source.reports.size >= waited + 1 && runBlocking { it.outbox.read() }.isEmpty() }
        assertNotNull(again.shown.value.phone.sentAt)
        again.inSight(false)
    }
}
