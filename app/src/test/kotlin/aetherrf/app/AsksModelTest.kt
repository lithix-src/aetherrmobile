package aetherrf.app

import aetherrf.core.LookAgain
import aetherrf.core.Offers
import aetherrf.core.Press
import aetherrf.core.Searches
import aetherrf.core.Sense
import aetherrf.core.SimulatedPhones
import aetherrf.core.Wish
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration

/** A station that asks this phone for something, or to do less, in sight and out of it. */
@RunWith(RobolectricTestRunner::class)
class AsksModelTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var it: Setup
    private val shown get() = it.model.shown.value
    private val phones get() = it.station.phones

    @Before fun start() { it = Setup(folder.root); it.keeper.allows = true; phones.knows = SimulatedPhones.Knows.REQUESTS }
    @After fun close() { it.model.takePart(false); it.close() }

    private fun takesPart(offers: Offers = Offers()) {
        it.joined(takePart = true)
        it.model.offer(offers)
        it.until("the station knows what is offered") { shown.phone.trusted != null && shown.phone.sentAt != null && phones.offers().isNotEmpty() == offers.any }
    }
    private fun away() { it.keeper.wakes = null; it.model.inSight(false); it.until("it sleeps") { it.keeper.wakes != null && !it.keeper.awake } }
    private fun wake(after: Duration) { it.keeper.wakes = null; it.clock.pass(after); it.model.changed(); it.until("it sleeps again") { it.keeper.wakes != null && !it.keeper.awake } }
    private fun asks(hz: Long = 98_500_000) = phones.ask("ask", """{"question":"receive_here","frequency_hz":$hz}""")

    @Test fun `nothing is on until the person turns it on, and then it stays so`() {
        takesPart()
        assertFalse(shown.offers.any)
        assertTrue(phones.waits.isEmpty())
        val all = Offers(look = LookAgain.TAP, ask = true)
        it.model.offer(all)
        it.until("the station knows") { phones.offers() == mapOf("look" to "tap", "ask" to "tap") }
        assertEquals("0.7.0", phones.said.last()["version"].toString().trim('"'))
        assertEquals(all, it.open().shown.value.offers)
    }

    @Test fun `in sight a card comes at once, and the answer goes with the next look`() {
        takesPart(Offers(ask = true))
        it.until("it waits for the station") { phones.waits.lastOrNull() == 60 }
        val one = asks()
        it.until("the card is there") { shown.asks.isNotEmpty() }
        assertEquals(98_500_000L, shown.asks.single().frequencyHz)
        assertNull(it.keeper.asked)
        it.model.answer(one.id, Press.YES)
        it.until("the station has the answer") { one.answer == "yes" }
        it.until("the card is gone") { shown.asks.isEmpty() }
    }

    @Test fun `out of sight a notification says so once, and goes when it is over`() {
        takesPart(Offers(ask = true))
        away()
        val one = asks()
        wake(Duration.ofMinutes(5))
        assertEquals("taken", one.state)
        assertEquals(Wish.Kind.ASK, it.keeper.asked?.kind)
        wake(Duration.ofMinutes(5))
        assertEquals(1, it.keeper.tells)
        one.open = false
        wake(Duration.ofMinutes(5))
        assertNull(it.keeper.asked)
    }

    @Test fun `without notifications it says that nobody would see it`() {
        it.keeper.mayTell = false
        takesPart(Offers(show = true))
        away()
        val one = phones.ask("show", """{"screen":"map"}""")
        wake(Duration.ofMinutes(5))
        assertEquals("cannot" to "not_open", one.state to one.reason)
    }

    @Test fun `out of sight it waits for the station only if the person wants an answer at once`() {
        phones.trusted = true
        takesPart(Offers(look = LookAgain.ITSELF, atOnce = true))
        away()
        it.clock.pass(Duration.ofMinutes(4))
        val one = phones.ask("look")
        it.until("it looked again without an alarm") { one.state == "done" }
        it.model.offer(Offers(look = LookAgain.ITSELF))
        it.until("the wait is over") { !it.keeper.awake }
        it.clock.pass(Duration.ofMinutes(4))
        val two = phones.ask("look")
        it.pass(Duration.ofSeconds(30))
        assertEquals("waiting", two.state)
        wake(Duration.ofMinutes(1))
        assertEquals("done", two.state)
    }

    @Test fun `what an owner asked to leave out counts beside the person's own switches, also after a new start`() {
        phones.less = """{"paused":false,"pace_seconds":1800,"off":["wifi"]}"""
        takesPart()
        it.until("it heard of it") { shown.phone.less.senses == setOf(Sense.WIFI) }
        assertTrue(shown.off.isEmpty())
        assertEquals(1800L, it.store.read()!!.less.paceSeconds)
        assertTrue(it.store.read()!!.off.isEmpty())
    }

    @Test fun `off is off, also for what waited for an answer`() {
        takesPart(Offers(ask = true))
        asks()
        it.until("the card is there") { shown.asks.isNotEmpty() }
        it.model.takePart(false)
        assertTrue(shown.asks.isEmpty())
        val calls = phones.waits.size
        it.pass(Duration.ofMinutes(5))
        assertEquals(calls, phones.waits.size)
    }

    private fun findable() { phones.trusted = true; takesPart(Offers(find = true)) }

    @Test fun `out of sight it wakes each minute while root looks for it, and ends when the person says so`() {
        findable()
        away()
        val one = phones.search()
        wake(Duration.ofMinutes(5))
        assertEquals("51.4779", phones.found.single()["latitude"].toString())
        assertTrue(it.keeper.wakes!! <= Duration.ofMinutes(1))
        assertEquals(one.id, shown.search?.id)
        it.model.endSearch()
        it.until("the station knows") { one.state == "refused" }
        assertNull(shown.search)
        assertNull(it.finder.shown)
        it.until("it sleeps as usual") { it.keeper.wakes!! > Duration.ofMinutes(1) }
    }

    @Test fun `it offers to be found only while a search could be seen`() {
        it.finder.shows = false
        it.joined(takePart = true)
        it.model.offer(Offers(ask = true, find = true))
        it.until("the station knows") { phones.offers() == mapOf("ask" to "tap") }
        assertFalse(shown.searchable)
        it.finder.shows = true
        it.until("now it can be found", { it.pass(Duration.ofSeconds(2)) }) { "find" in phones.offers() }
        assertTrue(shown.searchable)
    }

    @Test fun `with the main switch off nothing looks for it any more`() {
        findable()
        phones.search(ring = true)
        it.until("it rings") { it.finder.ringing && phones.found.isNotEmpty() }
        it.model.takePart(false)
        assertFalse(it.finder.ringing)
        assertNull(it.finder.shown)
        assertNull(shown.search)
        val places = phones.found.size
        it.pass(Duration.ofMinutes(5))
        assertEquals(places, phones.found.size)
    }

    @Test fun `it remembers that it sent its last place, and never where that was`() {
        findable()
        away()
        it.finder.percent = 9
        wake(Duration.ofMinutes(5))
        assertEquals(1, phones.lastPlaces.size)
        assertEquals(it.finder.lastSent!!.epochSecond, it.open().shown.value.lastPlaceAt!!.epochSecond)
        assertFalse("51.4" in kotlinx.serialization.json.Json.encodeToString(it.store.read()!!))
    }

    @Test fun `a station that cannot ask is not asked for requests`() {
        phones.knows = SimulatedPhones.Knows.NOTHING
        it.joined(takePart = true)
        it.model.offer(Offers(look = LookAgain.ITSELF, show = true, ask = true, atOnce = true))
        it.until("a report") { shown.phone.sentAt != null }
        it.pass(Duration.ofMinutes(2))
        assertEquals(0, it.station.requests.count { one -> "/device/requests" in one })
    }

    private fun offered() = phones.said.map { said -> "find" in said["offers"].toString() }

    @Test fun `who ended a search is asked for no other, until they allow it again`() {
        findable()
        phones.search()
        it.until("it is looked for") { phones.found.isNotEmpty() && shown.search != null }
        it.model.endSearch()
        it.until("the station knows") { phones.asked.values.all { one -> one.state == "refused" } }
        assertEquals(Searches.REFUSED, it.open().shown.value.offers.searches)
        val places = phones.found.size
        val two = phones.search(ring = true)
        it.until("it is refused too", { it.pass(Duration.ofSeconds(2)) }) { two.state == "refused" }
        assertEquals(places, phones.found.size)
        assertEquals(0, it.finder.rings)
        assertTrue("find" in phones.offers()) // The last place still comes, whoever ended the search.
        val before = phones.said.size
        it.model.offer(shown.offers.anew())
        it.until("the station heard no and yes", { it.pass(Duration.ofSeconds(2)) }) { offered().drop(before).let { all -> all.indexOf(false) in 0..all.lastIndexOf(true) } }
        assertEquals(Searches.ALLOWED, it.store.read()!!.offers.searches)
        phones.search()
        it.until("it can be found", { it.pass(Duration.ofSeconds(2)) }) { phones.found.size > places }
    }

    @Test fun `turning it off and on again allows it too, and off is said at once`() {
        findable()
        it.model.endSearch()
        it.model.offer(shown.offers.copy(find = false))
        it.until("the station knows") { "find" !in phones.offers() }
        it.model.offer(shown.offers.copy(find = true))
        assertEquals(Searches.ANEW, shown.offers.searches)
        it.until("it can be found again", { it.pass(Duration.ofSeconds(2)) }) { shown.offers.searches == Searches.ALLOWED && "find" in phones.offers() }
    }

    @Test fun `what is deleted is said so that it is true at an older station too`() {
        findable()
        phones.search()
        it.until("it is looked for") { phones.found.isNotEmpty() }
        assertEquals(shown.exactAt!!.epochSecond, it.open().shown.value.exactAt!!.epochSecond)
        it.model.deleteReports()
        it.until("the answer") { shown.said?.contains("may keep the exact place") == true }
        it.clock.pass(Duration.ofHours(25))
        it.model.deleteReports()
        it.until("the answer") { shown.said == "The station deleted what this phone reported." }
    }
}
