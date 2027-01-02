package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A phone that root looks for, and its last place. The place is the observatory of Greenwich. */
class SearchTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }.apply { phones.knows = SimulatedPhones.Knows.REQUESTS; phones.trusted = true }
    private val phones get() = station.phones
    private val finder = MadeUpFinder(clock)
    private var offers = Offers(find = true)
    private val client = StationClient(station.url, station.owner.secret, timeoutMs = 400)
    private val part = Participation(client, "phone-1", "My phone", MadeUpSenses(clock), clock, version = "0.7.0", offers = offers)
    private var kept: Instant? = null
    private var refuses = false
    private var placed: Instant? = null
    private fun search(before: Instant? = null) = Search(client, finder, clock, { offers.find }, { part.state.value.trusted == true }, before, { refuses }, { placed = it }) { kept = it }
    private var search = search()
    private var requests = Requests(client, part, clock, { offers }, { emptySet() }, { true }, search)
    private val reports get() = station.sources["phone-1"]?.reports.orEmpty().toString()

    private fun turn(time: Duration = Duration.ofSeconds(1), inSight: Boolean = false) = runBlocking { clock.pass(time); part.round(inSight); requests.fetch(); requests.work(inSight); search.low() }

    @AfterTest fun close() = station.close()

    @Test fun `it shows that it is looked for before it asks where it is, and sends the exact place once a minute`() {
        turn()
        assertTrue(finder.order.isEmpty())
        val one = phones.search()
        turn()
        assertEquals(listOf("shown", "place"), finder.order.take(2))
        assertEquals("51.4779", phones.found.single()["latitude"]!!.jsonPrimitive.content)
        assertEquals("34", phones.found.single()["battery_percent"]!!.jsonPrimitive.content)
        assertEquals(clock.instant(), search.state.value?.sentAt)
        repeat(3) { turn(Duration.ofSeconds(10)) }
        assertEquals(1, phones.found.size)
        turn(Duration.ofSeconds(40))
        assertEquals(2, phones.found.size)
        assertTrue(one.open)
        assertFalse("51.4779" in reports) // A report has only the square.
        assertTrue("51.48" in reports)
    }

    @Test fun `it ends by itself half an hour after the first place`() {
        turn()
        val one = phones.search()
        turn()
        one.until += Duration.ofMinutes(5) // The clocks differ.
        repeat(29) { turn(Duration.ofMinutes(1)) }
        assertEquals("taken", one.state)
        turn(Duration.ofMinutes(1))
        assertEquals("done", one.state)
        assertNull(finder.shown)
        val places = phones.found.size
        repeat(3) { turn(Duration.ofMinutes(1)) }
        assertEquals(places, phones.found.size)
    }

    @Test fun `the person ends it, also without a network, and no place leaves after that`() {
        turn()
        val one = phones.search()
        turn()
        station.silent = true
        search.stop()
        assertNull(finder.shown)
        turn(Duration.ofMinutes(2))
        station.silent = false
        turn(Duration.ofMinutes(2))
        assertEquals("refused", one.state)
        assertEquals(1, phones.found.size)
    }

    @Test fun `ended while Android still looks, the place is thrown away`() {
        turn()
        val one = phones.search()
        val usual = finder.says
        finder.says = { search.stop(); usual() }
        turn()
        assertTrue(phones.found.isEmpty())
        turn()
        assertEquals("refused", one.state)
    }

    @Test fun `turned off, or without notifications, it says so and stops`() {
        turn()
        val one = phones.search()
        turn()
        finder.shows = false
        turn(Duration.ofMinutes(1))
        assertEquals("cannot" to "no_permission", one.state to one.reason)
        finder.shows = true
        val two = phones.search()
        turn()
        offers = Offers() // It was the only thing that was on.
        turn(Duration.ofMinutes(1))
        assertEquals("cannot" to "not_offered", two.state to two.reason)
        assertNull(finder.shown)
        assertEquals(2, phones.found.size)
    }

    @Test fun `root or lost trust ends it at once`() {
        turn()
        val one = phones.search(ring = true)
        turn()
        assertTrue(finder.ringing)
        one.open = false
        turn()
        assertNull(finder.shown)
        assertFalse(finder.ringing)
    }

    @Test fun `it rings once for each time that root presses, and says when that was over`() {
        turn()
        val one = phones.search(ring = true)
        turn()
        assertEquals(1, finder.rings)
        assertEquals(true, finder.shown?.ringing)
        turn()
        assertEquals(1, finder.rings)
        search.hush() // Someone found it.
        turn()
        assertEquals(1, one.rang)
        turn()
        assertEquals(1, finder.rings)
        phones.search(ring = true)
        turn()
        assertEquals(2, finder.rings)
    }

    @Test fun `without a place it says why, and goes on trying`() {
        turn()
        val one = phones.search()
        val usual = finder.says
        finder.says = { Exact.Not("location_off") }
        turn()
        assertEquals("cannot" to "location_off", one.state to one.reason)
        assertTrue(one.open)
        assertNotNull(finder.shown)
        finder.says = usual
        turn(Duration.ofMinutes(1))
        assertEquals("taken", one.state)
    }

    @Test fun `a paused phone can be lost too`() {
        phones.less = """{"paused":true,"off":["place"]}"""
        turn()
        phones.search()
        turn()
        assertEquals(1, phones.found.size)
    }

    @Test fun `the last place is sent once when the battery runs low, and again only after it was charged`() {
        turn()
        finder.percent = 11
        turn(Duration.ofMinutes(5))
        assertTrue(phones.lastPlaces.isEmpty())
        finder.percent = 10
        repeat(3) { turn(Duration.ofMinutes(5)) }
        assertEquals("10", phones.lastPlaces.single()["battery_percent"]!!.jsonPrimitive.content)
        assertNotNull(finder.lastSent)
        assertEquals(kept, finder.lastSent)
        search = search(before = kept) // The app was closed and opened.
        requests = Requests(client, part, clock, { offers }, { emptySet() }, { true }, search)
        turn(Duration.ofMinutes(5))
        assertEquals(1, phones.lastPlaces.size)
        finder.percent = 80; turn(Duration.ofHours(2))
        finder.percent = 9; turn(Duration.ofHours(2))
        assertEquals(2, phones.lastPlaces.size)
    }

    @Test fun `the last place is not even asked for if it is off, not trusted or not seen`() {
        turn()
        finder.percent = 5
        phones.trusted = false; turn(Duration.ofMinutes(5))
        phones.trusted = true; offers = Offers(ask = true); turn(Duration.ofMinutes(5))
        offers = Offers(find = true); finder.shows = false; turn(Duration.ofMinutes(5))
        assertTrue(finder.order.isEmpty())
        assertTrue(phones.lastPlaces.isEmpty())
    }

    @Test fun `a last place whose answer got lost is the same one again`() {
        turn()
        finder.percent = 8
        station.loseReply += "PUT /v1/me/device/last-place"
        turn(Duration.ofMinutes(5))
        assertNull(kept)
        station.loseReply.clear()
        turn(Duration.ofMinutes(5))
        assertEquals(1, phones.lastPlaces.size)
        assertNotNull(kept)
    }

    @Test fun `while root is off at the station the last place is refused, and tried again later`() {
        turn()
        finder.percent = 8
        phones.root = false
        repeat(5) { turn(Duration.ofMinutes(1)) }
        assertEquals(1, station.requests.count { "last-place" in it })
        phones.root = true
        turn(Duration.ofMinutes(10))
        assertEquals(1, phones.lastPlaces.size)
    }

    @Test fun `after the person ended one, a new search is refused until they allow it again`() {
        turn()
        phones.search()
        turn()
        search.stop()
        refuses = true // The app keeps this, and shows it.
        turn()
        val two = phones.search(ring = true)
        turn()
        assertEquals("refused", two.state)
        assertEquals(1, phones.found.size)
        assertEquals(0, finder.rings)
        assertNull(finder.shown)
        refuses = false
        phones.search()
        turn()
        assertEquals(2, phones.found.size)
    }

    @Test fun `no place leaves a phone that the station does not trust any more`() {
        turn()
        phones.search()
        turn()
        phones.trusted = false
        repeat(3) { turn(Duration.ofMinutes(2)) }
        assertEquals(1, phones.found.size)
        assertNull(finder.shown)
    }

    @Test fun `it is known when an exact place may have left the phone`() {
        turn()
        assertNull(placed)
        phones.search()
        turn()
        assertEquals(clock.instant(), placed)
        phones.asked.values.forEach { it.open = false }
        finder.percent = 9
        turn(Duration.ofMinutes(5))
        assertEquals(clock.instant(), placed)
        assertEquals(placed, kept)
    }
}
