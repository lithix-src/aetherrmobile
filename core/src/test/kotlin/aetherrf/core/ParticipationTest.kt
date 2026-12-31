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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParticipationTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val senses = MadeUpSenses(clock)
    private val login = SimulatedStation.Login("cli_app", "phone-app", "rfc_app", "standalone", Joiner.SCOPES).also { station.logins += it }
    private val part = Participation(StationClient(station.url, login.secret, timeoutMs = 400), "phone-1", "My phone", senses, clock)
    private val now get() = part.state.value
    private val sent get() = station.reports("phone-1")

    private fun round(after: Duration = Duration.ZERO) = runBlocking { clock.pass(after); part.round() }
    private fun kinds(report: JsonObject) = report["findings"]!!.jsonArray.map { it.jsonObject.values.take(2).joinToString(":") { v -> v.jsonPrimitive.content } }
    @AfterTest fun close() = station.close()

    @Test fun `nothing happens before the first round`() {
        assertTrue(station.requests.isEmpty())
        assertEquals(0, senses.looks)
    }

    @Test fun `the first round takes part and reports`() {
        round()
        assertEquals(listOf("connection:found", "wifi:found", "bluetooth:found", "cellular:found", "cellular:found"), kinds(sent.single()))
        assertEquals("51.48", sent.single()["place"]!!.jsonObject["latitude"].toString())
        assertEquals(clock.instant(), now.sentAt)
        assertEquals(0, now.waiting)
        assertIs<ConnectionLook.Reached>(now.connection)
    }

    @Test fun `it says the same again only after five minutes`() {
        round()
        repeat(29) { round(Duration.ofSeconds(10)) }
        assertEquals(1, sent.size)
        round(Duration.ofSeconds(10))
        assertEquals(2, sent.size)
    }

    @Test fun `another square is reported sooner, but not at every step along its edge`() {
        round()
        senses.latitude += 0.01
        round(Duration.ofSeconds(10))
        assertEquals(1, sent.size)
        round(Duration.ofSeconds(50))
        assertEquals(2, sent.size)
    }

    @Test fun `no place is reported if none is known`() {
        senses.located = false
        round()
        assertNull(sent.single()["place"])
        assertNull(now.place)
    }

    @Test fun `a place that is too old is not used`() {
        val old = object : Senses by senses { override fun fix() = Fix(51.4779, 0.0, 5.0, clock.instant().minusSeconds(121)) }
        val late = Participation(StationClient(station.url, login.secret), "phone-2", "My phone", old, clock)
        runBlocking { late.round() }
        assertNull(station.reports("phone-2").single()["place"])
    }

    @Test fun `nothing and could not look stay apart`() {
        senses.cells = CellLook.Nothing
        round()
        senses.cells = CellLook.NotLooked(WhyNot.NOT_ALLOWED)
        round(Duration.ofMinutes(5))
        assertEquals(listOf("cellular:nothing", "cellular:not_looked"), sent.map { kinds(it).last() })
    }

    @Test fun `a technology that is gone is reported as gone`() {
        round()
        senses.cells = Cells.summarize(MadeUpSenses.FOUR_TOWERS.filter { it.technology == "4g" })
        round(Duration.ofMinutes(5))
        val gone = sent.last()["findings"]!!.jsonArray.map { it.jsonObject }.single { it["technology"]?.jsonPrimitive?.content == "5g" }
        assertEquals("nothing", gone["state"]!!.jsonPrimitive.content)
    }

    @Test fun `without a network reports wait, with the time and place of then`() {
        round()
        senses.network = Network.None
        round(Duration.ofSeconds(10))
        val then = clock.instant()
        assertEquals(ConnectionLook.None(then), now.connection)
        assertEquals(1, now.waiting)
        round(Duration.ofMinutes(5))
        assertEquals(2, now.waiting)
        assertEquals(ConnectionLook.None(then), now.connection)
        senses.network = Network.Has(Via.WIFI, null)
        round(Duration.ofSeconds(10))
        assertEquals(4, sent.size)
        assertEquals("connection:nothing", kinds(sent[1]).first())
        assertEquals(then.toString(), sent[1]["found_at"]!!.jsonPrimitive.content)
        assertEquals(0, now.waiting)
    }

    @Test fun `a station that does not answer is no dead spot`() {
        station.silent = true
        round()
        assertIs<ConnectionLook.Silent>(now.connection)
        assertEquals(1, now.waiting)
        station.silent = false
        round(Duration.ofSeconds(10))
        assertTrue(sent.none { r -> "connection:nothing" in kinds(r) })
        assertEquals(0, now.waiting)
    }

    @Test fun `an answer that comes late counts as none, and the report is not lost`() {
        round()
        station.lateMs = 1_000
        round(Duration.ofMinutes(5))
        assertEquals(1, now.waiting)
        station.lateMs = 0
        round(Duration.ofSeconds(10))
        assertEquals(0, now.waiting)
    }

    @Test fun `reports that are too old are dropped and counted`() {
        senses.network = Network.None
        round()
        clock.pass(Duration.ofHours(25))
        senses.network = Network.Has(Via.CELLULAR, null)
        round()
        assertEquals(1, now.dropped)
        assertEquals(1, sent.size)
    }

    @Test fun `a report that the station refuses does not block the next ones`() {
        round()
        station.refuse["POST /v1/mesh"] = SimulatedStation.Refusal(400, "invalid_parameter")
        round(Duration.ofMinutes(5))
        assertNotNull(now.problem)
        assertEquals(0, now.waiting)
        station.refuse.clear()
        round(Duration.ofMinutes(5))
        assertNull(now.problem)
        assertEquals(2, sent.size)
    }

    @Test fun `a station that is starting again gets the report later`() {
        station.refuse["POST /v1/mesh"] = SimulatedStation.Refusal(503, "shutting_down")
        round()
        assertEquals(1, now.waiting)
        station.refuse.clear()
        round(Duration.ofSeconds(10))
        assertEquals(1, sent.size)
    }

    @Test fun `it ends when the station removed the phone or its login`() {
        round()
        station.sources.clear()
        round(Duration.ofMinutes(5))
        assertEquals(Ended.REMOVED, now.ended)
        val looks = senses.looks
        round(Duration.ofMinutes(5))
        assertEquals(looks, senses.looks)
    }

    @Test fun `it ends when its login ended`() {
        round()
        login.active = false
        round(Duration.ofMinutes(5))
        assertEquals(Ended.LOGIN_ENDED, now.ended)
        assertFalse(now.on)
    }

    @Test fun `the curve has gaps where the phone could not look`() {
        round()
        senses.cells = CellLook.NotLooked(WhyNot.TOO_OLD)
        round(Duration.ofSeconds(10))
        assertEquals(listOf<Int?>(-91, null), now.history.map { it.strongestDbm })
        round(Duration.ofHours(1))
        assertEquals(2, now.history.size)
    }

    @Test fun `no report has a field for a name or an address`() {
        round()
        val fields = sent.flatMap { r -> r.keys + r["place"]!!.jsonObject.keys + r["findings"]!!.jsonArray.flatMap { it.jsonObject.keys } }.toSet()
        assertEquals(setOf("found_at", "place", "latitude", "longitude", "accuracy_m", "findings", "kind", "state", "basis", "via", "delay_ms", "speed_kbps", "technology", "count", "level_dbm"), fields)
    }
}
