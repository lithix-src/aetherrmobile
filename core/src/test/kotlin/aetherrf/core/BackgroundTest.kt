package aetherrf.core

import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Taking part while nobody looks at the app, and reports that outlive it. */
class BackgroundTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val senses = MadeUpSenses(clock)
    private val outbox = Outbox.InMemory()
    private fun part(often: HowOften = HowOften.USUAL, of: Senses = senses) =
        Participation(StationClient(station.url, station.owner.secret, timeoutMs = 400), "phone-1", "My phone", of, clock, outbox = outbox, often = often)
    private val sent get() = station.reports("phone-1")

    @AfterTest fun close() = station.close()
    private fun Participation.away(time: Duration = Duration.ZERO) = runBlocking { clock.pass(time); round(inSight = false) }

    @Test fun `reports that waited are sent by the next start of the app, with the time of then`() {
        senses.network = Network.None
        val then = clock.instant()
        part().away()
        assertEquals(1, runBlocking { outbox.read() }.size)
        senses.network = Network.Has(Via.CELLULAR, null)
        val again = part()
        again.away(Duration.ofHours(3))
        assertEquals(listOf(then, clock.instant()), sent.map { Instant.parse(it["found_at"].toString().trim('"')) })
        assertEquals(0, again.state.value.waiting)
        assertTrue(runBlocking { outbox.read() }.isEmpty())
    }

    @Test fun `a report that nobody can take any more is deleted, also without a network`() {
        senses.network = Network.None
        val part = part()
        part.away()
        part.away(Duration.ofHours(25))
        assertEquals(1, part.state.value.dropped)
        assertEquals(listOf(clock.instant()), runBlocking { outbox.read() }.map { it.foundAt })
    }

    @Test fun `a whole day without a network fits at the usual pace`() {
        senses.network = Network.None
        val part = part()
        repeat(280) { part.away(Duration.ofMinutes(5)) }
        assertEquals(0, part.state.value.dropped)
        assertEquals(280, part.state.value.waiting)
    }

    @Test fun `nothing waits any more when the station ended it`() {
        senses.network = Network.None
        val part = part()
        part.away()
        senses.network = Network.Has(Via.WIFI, null)
        station.refuse["PUT /v1/mesh"] = SimulatedStation.Refusal(401, "unauthenticated")
        part.away(Duration.ofMinutes(5))
        assertEquals(Ended.LOGIN_ENDED, part.state.value.ended)
        assertTrue(runBlocking { outbox.read() }.isEmpty())
    }

    @Test fun `how often it reports is a choice, and it says when the next one is due`() {
        for ((often, minutes) in listOf(HowOften.SPARING to 15L, HowOften.USUAL to 5L, HowOften.OFTEN to 2L)) {
            station.sources.clear()
            val part = part(often)
            part.away()
            assertEquals(Duration.ofMinutes(minutes), part.next())
            part.away(Duration.ofMinutes(minutes).minusSeconds(1))
            assertEquals(1, sent.size)
            assertEquals(Duration.ofSeconds(1), part.next())
            part.away(Duration.ofSeconds(1))
            assertEquals(2, sent.size)
        }
    }

    @Test fun `another choice counts at once`() {
        val part = part(HowOften.SPARING)
        part.away()
        part.often(HowOften.OFTEN)
        part.away(Duration.ofMinutes(2))
        assertEquals(2, sent.size)
    }

    @Test fun `out of sight it asks for a fresh place, and leaves the magnetic field alone`() {
        val part = part()
        part.away()
        assertEquals(1, senses.located())
        assertEquals(0, senses.fieldLooks)
        assertNull(part.state.value.field)
        runBlocking { part.round() }
        assertEquals(1, senses.located())
        assertEquals(1, senses.fieldLooks)
    }

    @Test fun `with the screen off Bluetooth is not looked for, which is not none`() {
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.SCREEN_OFF)
        part().away()
        assertTrue(""""kind":"bluetooth","state":"not_looked"""" in sent.single().toString())
    }
}
