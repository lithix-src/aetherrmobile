package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Counting Wi-Fi networks and Bluetooth devices, and when the phone looks for them and says so. */
class NearbyTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val senses = MadeUpSenses(clock)
    private val part = Participation(StationClient(station.url, station.owner.secret, timeoutMs = 400), "phone-1", "My phone", senses, clock)
    private val sent get() = station.reports("phone-1")

    @AfterTest fun close() = station.close()
    private fun round(after: Duration = Duration.ZERO) = runBlocking { clock.pass(after); part.round() }
    private fun looks(kind: Nearby) = senses.nearbyLooks[kind] ?: 0
    private fun JsonObject.of(kind: String) = this["findings"]!!.jsonArray.map { it.jsonObject }.filter { it["kind"]!!.jsonPrimitive.content == kind }
    private fun JsonObject.state(kind: String) = of(kind).single()["state"]!!.jsonPrimitive.content

    @Test fun `each is counted once, and the strongest level stays`() =
        assertEquals(NearbyLook.Found(2, -48), Nearby.summarize(listOf(Heard(-60, 0, "a"), Heard(-48, 0, "a"), Heard(-71, 900, "b"))))

    @Test fun `none, and only old ones, are two answers`() {
        assertEquals(NearbyLook.Nothing, Nearby.summarize(emptyList()))
        assertEquals(NearbyLook.NotLooked(WhyNot.TOO_OLD), Nearby.summarize(listOf(Heard(-60, 60_001, "a"))))
        assertEquals(NearbyLook.Found(1, -70), Nearby.summarize(listOf(Heard(-60, 60_001, "a"), Heard(-70, 10, "b"))))
    }

    @Test fun `a level that Android does not know is no level`() =
        assertEquals(NearbyLook.Found(1, null), Nearby.summarize(listOf(Heard(127, 0, "a"))))

    @Test fun `what tells two apart is not in the result`() =
        assertFalse("a-made-up-name" in Nearby.summarize(listOf(Heard(-60, 0, "a-made-up-name"))).toString())

    @Test fun `a report has the count and the strongest, and nothing else`() {
        round()
        assertEquals(setOf("kind", "state", "basis", "count", "level_dbm"), sent.single().of("wifi").single().keys)
        assertEquals("14 -48", sent.single().of("wifi").single().let { "${it["count"]} ${it["level_dbm"]}" })
        assertEquals("9 -62", sent.single().of("bluetooth").single().let { "${it["count"]} ${it["level_dbm"]}" })
    }

    @Test fun `none and could not look are reported apart`() {
        senses.nearby[Nearby.WIFI] = NearbyLook.Nothing
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.BLUETOOTH_OFF)
        round()
        assertEquals("nothing", sent.single().state("wifi"))
        assertEquals("not_looked", sent.single().state("bluetooth"))
    }

    @Test fun `it looks once a minute, because Android allows only a few looks`() {
        round()
        repeat(5) { round(Duration.ofSeconds(10)) }
        assertEquals(1, looks(Nearby.WIFI))
        round(Duration.ofSeconds(10))
        assertEquals(2, looks(Nearby.WIFI))
        assertEquals(2, looks(Nearby.BLUETOOTH))
        assertEquals(7, senses.looks)
    }

    @Test fun `it looks again at once after something was allowed or turned on`() {
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.NEARBY_NOT_ALLOWED)
        round()
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.Found(3, -80)
        round(Duration.ofSeconds(10))
        assertEquals(NearbyLook.Found(3, -80), part.state.value.nearby[Nearby.BLUETOOTH])
        assertEquals(1, looks(Nearby.WIFI))
    }

    @Test fun `it does not press Android after a refusal`() {
        senses.nearby[Nearby.WIFI] = NearbyLook.NotLooked(WhyNot.REFUSED)
        round()
        round(Duration.ofSeconds(10))
        assertEquals(1, looks(Nearby.WIFI))
    }

    @Test fun `in another square it looks again sooner`() {
        round()
        senses.latitude += 0.01
        round(Duration.ofSeconds(20))
        assertEquals(1, looks(Nearby.WIFI))
        round(Duration.ofSeconds(10))
        assertEquals(2, looks(Nearby.WIFI))
    }

    @Test fun `a count from one square is never reported in another`() {
        round()
        round(Duration.ofSeconds(60))
        senses.latitude += 0.01
        round(Duration.ofSeconds(10)) // The last look was 10 seconds ago and over there. A report is due, because the last one is older.
        assertEquals(2, sent.size)
        assertEquals(emptyList(), sent.last().of("wifi") + sent.last().of("bluetooth"))
        assertEquals("found", sent.first().state("wifi"))
    }

    @Test fun `a place that becomes known during the first look does not lose it`() {
        senses.located = false
        val late = object : Senses by senses { override suspend fun nearby(kind: Nearby) = senses.nearby(kind).also { senses.located = true } }
        runBlocking { Participation(StationClient(station.url, station.owner.secret), "phone-2", "My phone", late, clock).round() }
        assertEquals("found", station.reports("phone-2").single().state("wifi"))
    }
}
