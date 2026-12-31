package aetherrf.core

import kotlinx.coroutines.runBlocking
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The station takes 60 reports a minute of one login, and 1000 at once. */
class TooManyTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val login = SimulatedStation.Login("cli_app", "phone-app", "rfc_app", "standalone", setOf("report")).also { station.logins += it }
    private val part = Participation(StationClient(station.url, login.secret, timeoutMs = 400), "phone-1", "My phone", MadeUpSenses(clock), clock)
    private val tries get() = station.requests.count { it == "POST /v1/mesh/sources/phone-1/reports" }
    private fun round(after: Long = 0) = runBlocking { clock.pass(Duration.ofSeconds(after)); part.round() }
    @AfterTest fun close() = station.close()

    @Test fun `it waits as long as the station says, and keeps the report`() {
        station.refuse["POST /v1/mesh/sources/phone-1/reports"] = SimulatedStation.Refusal(429, "too_many_reports", retryAfter = 25)
        round()
        assertEquals(1, tries)
        assertEquals(1, part.state.value.waiting)
        assertNull(part.state.value.ended)
        station.refuse.clear()
        repeat(2) { round(10) }
        assertEquals(1, tries)
        round(10)
        assertEquals(1, station.reports("phone-1").size)
        assertEquals(0, part.state.value.waiting)
    }

    @Test fun `without a time it tries again with the next round`() {
        station.refuse["POST /v1/mesh/sources/phone-1/reports"] = SimulatedStation.Refusal(429, "too_many_reports")
        round()
        station.refuse.clear()
        round(10)
        assertEquals(1, station.reports("phone-1").size)
    }

    @Test fun `a login that is another source already says so`() {
        runBlocking { StationClient(station.url, login.secret).takePart("phone-0", "Before") }
        round()
        assertEquals(Ended.FULL, part.state.value.ended)
    }
}
