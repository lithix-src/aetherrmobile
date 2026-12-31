package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the phone says about itself, and doing less when the station asks for it. */
class DeviceSaysTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }.apply { phones.knows = SimulatedPhones.Knows.REQUESTS }
    private val phones get() = station.phones
    private val senses = MadeUpSenses(clock)
    private fun part(offers: Offers = Offers(), less: Less = Less(), often: HowOften = HowOften.USUAL) =
        Participation(StationClient(station.url, station.owner.secret, timeoutMs = 400), "phone-1", "My phone", senses, clock, often = often, version = "0.7.0", offers = offers, less = less)
    private val sent get() = station.sources["phone-1"]?.reports.orEmpty()
    private fun kinds(n: Int = sent.lastIndex) = sent[n]["findings"]!!.jsonArray.map { it.jsonObject["kind"]!!.jsonPrimitive.content }.toSet()
    private fun Participation.go(time: Duration = Duration.ZERO, inSight: Boolean = true) = runBlocking { clock.pass(time); round(inSight) }
    private fun said(name: String) = phones.said.last()[name]?.jsonPrimitive?.content

    @AfterTest fun close() = station.close()

    @Test fun `it says its version, its pace and its senses, and nothing else about the phone`() {
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.SCREEN_OFF)
        val part = part()
        part.switch(setOf(Sense.WIFI))
        part.go()
        assertEquals(setOf("kind", "version", "pace_seconds", "paused", "senses"), phones.said.last().keys)
        assertEquals(listOf("app", "0.7.0", "300", "false"), listOf("kind", "version", "pace_seconds", "paused").map(::said))
        assertEquals(mapOf("connection" to "on", "cellular" to "on", "wifi" to "off", "bluetooth" to "cannot", "place" to "on"), phones.senses())
        assertEquals(false, part.state.value.trusted)
    }

    @Test fun `what the phone does not have is left out, and a place that is not allowed cannot be found`() {
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.NO_BLUETOOTH)
        senses.cells = CellLook.NotLooked(WhyNot.LOCATION_OFF)
        senses.located = false
        part().go()
        assertEquals(mapOf("connection" to "on", "cellular" to "cannot", "wifi" to "on", "place" to "cannot"), phones.senses())
    }

    @Test fun `it says so again only once a minute, or when something changed`() {
        val part = part()
        repeat(4) { part.go(Duration.ofSeconds(10)) }
        assertEquals(1, phones.said.size)
        part.switch(setOf(Sense.BLUETOOTH))
        part.go(Duration.ofSeconds(1))
        assertEquals("off", phones.senses()["bluetooth"])
        part.go(Duration.ofMinutes(1))
        assertEquals(3, phones.said.size)
    }

    @Test fun `a station from before all this is asked once an hour, and gets its reports as ever`() {
        phones.knows = SimulatedPhones.Knows.NOTHING
        val part = part(Offers(look = LookAgain.ITSELF, show = true, ask = true))
        repeat(11) { part.go(Duration.ofMinutes(5)) }
        assertEquals(1, station.requests.count { it == "PUT /v1/me/device" })
        assertEquals(11, sent.size)
        assertNull(part.state.value.ended ?: part.state.value.trusted ?: part.state.value.problem)
        phones.knows = SimulatedPhones.Knows.REQUESTS // Someone updated it.
        part.go(Duration.ofMinutes(10))
        assertEquals(setOf("look", "show", "ask"), phones.offers().keys)
    }

    @Test fun `a station that only lists devices is offered nothing, because it would refuse that`() {
        phones.knows = SimulatedPhones.Knows.DEVICES
        val part = part(Offers(look = LookAgain.TAP))
        part.go()
        assertTrue(phones.said.isNotEmpty() && phones.said.none { "offers" in it })
        assertNull(part.state.value.trusted)
    }

    @Test fun `nothing is offered until the person turns it on, and then it says how`() {
        val part = part()
        part.go()
        assertTrue(phones.said.none { "offers" in it })
        part.offer(Offers(look = LookAgain.ITSELF, ask = true))
        part.go(Duration.ofSeconds(1))
        assertEquals(mapOf("look" to "itself", "ask" to "tap"), phones.offers())
        assertEquals("on", phones.senses()["signal"])
        part.offer(Offers(look = LookAgain.TAP, show = true))
        part.go(Duration.ofSeconds(1))
        assertEquals(mapOf("look" to "tap", "show" to "tap"), phones.offers())
    }

    @Test fun `paused, it reports nothing and keeps on saying so, until it is taken back`() {
        val part = part()
        part.go()
        phones.less = """{"paused":true,"off":[]}"""
        part.go(Duration.ofMinutes(5))
        assertEquals("true", said("paused"))
        assertTrue(part.state.value.less.paused)
        val before = sent.size
        val told = phones.said.size
        repeat(3) { part.go(Duration.ofMinutes(5), inSight = false) }
        assertEquals(before, sent.size)
        assertEquals(told + 3, phones.said.size)
        assertEquals(Duration.ofMinutes(5), part.next()) // It does not wake all the time.
        phones.less = """{"paused":false,"off":[]}"""
        part.go(Duration.ofMinutes(5), inSight = false)
        assertEquals(before + 1, sent.size)
        assertEquals("false", said("paused"))
    }

    @Test fun `a report from before the pause waits for its end`() {
        senses.network = Network.None
        val part = part()
        part.go()
        val then = clock.instant()
        phones.less = """{"paused":true,"off":[]}"""
        senses.network = Network.Has(Via.WIFI, null)
        part.go(Duration.ofMinutes(1))
        assertEquals(1, part.state.value.waiting)
        assertTrue(sent.isEmpty())
        phones.less = """{"paused":false,"off":[]}"""
        part.go(Duration.ofHours(1))
        assertEquals(then, Instant.parse(sent.first()["found_at"]!!.jsonPrimitive.content))
    }

    @Test fun `a slower pace is kept, also after a move, and a quicker one changes nothing`() {
        phones.less = """{"paused":false,"pace_seconds":1800,"off":[]}"""
        val part = part()
        part.go()
        assertEquals("1800", said("pace_seconds"))
        senses.latitude += 0.05
        repeat(5) { part.go(Duration.ofMinutes(5)) }
        assertEquals(1, sent.size)
        assertEquals(Duration.ofMinutes(5), part.next()) // It still comes to hear whether that changed.
        part.go(Duration.ofMinutes(5))
        assertEquals(2, sent.size)
        phones.less = """{"paused":false,"pace_seconds":60,"off":[]}"""
        part.go(Duration.ofMinutes(5))
        assertEquals("300", said("pace_seconds"))
    }

    @Test fun `what the station asks to leave out is left out at once, and the person's own choice comes back`() {
        phones.less = """{"paused":false,"off":["wifi","place","connection","something_new"]}"""
        val part = part()
        part.switch(setOf(Sense.BLUETOOTH))
        part.go()
        assertEquals(setOf("cellular"), kinds())
        assertTrue("place" !in sent.last())
        assertEquals(mapOf("connection" to "off", "cellular" to "on", "wifi" to "off", "bluetooth" to "off", "place" to "off"), phones.senses())
        val looks = senses.nearbyLooks[Nearby.WIFI]
        part.go(Duration.ofMinutes(5))
        assertEquals(looks, senses.nearbyLooks[Nearby.WIFI])
        phones.less = """{"paused":false,"off":[]}"""
        part.go(Duration.ofMinutes(5))
        part.go(Duration.ofMinutes(5))
        assertEquals(setOf("connection", "cellular", "wifi"), kinds())
        assertTrue("place" in sent.last())
    }

    @Test fun `what was asked before is kept over a new start of the app, also without a network`() {
        senses.network = Network.None
        val part = part(less = Less(paused = true))
        part.go()
        assertEquals(0, part.state.value.waiting)
        assertEquals(true, part.state.value.less.paused)
    }

    @Test fun `a login that ended stops everything`() {
        val part = part()
        station.refuse["PUT /v1/me/device"] = SimulatedStation.Refusal(401, "unauthenticated")
        part.go()
        assertEquals(Ended.LOGIN_ENDED, part.state.value.ended)
        assertTrue(sent.isEmpty())
    }

    @Test fun `a version becomes the numbers in front of it`() {
        assertEquals(listOf("0.7.0", "1.2", null), listOf("0.7.0-beta.1-debug", "1.2", "dev").map(::numbers))
    }
}
