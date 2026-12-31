package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JoinTest {
    private val station = SimulatedStation()
    private val joiner = Joiner { base, secret -> StationClient(base, secret, timeoutMs = 400) }
    private val kept = mutableListOf<Login>()
    private fun join(secret: String = station.owner.secret) = runBlocking { joiner.join(JoinLink(station.url, secret)) { kept += it } }
    @AfterTest fun close() = station.close()

    @Test fun `only an encrypted link of a station is taken`() {
        assertEquals(JoinLink("https://station.example.ts.net", "rfc_abc"), JoinLink.parse(" https://station.example.ts.net/#sign-in=rfc_abc\n"))
        assertEquals(JoinLink("https://station.example.ts.net:10443", "rfc_abc"), JoinLink.parse("https://station.example.ts.net:10443/#sign-in=rfc_abc&to=map"))
        assertEquals("a b", JoinLink.parse("https://s.example/#sign-in=a%20b")?.secret)
        for (bad in listOf("", "hello", "https://s.example/", "https://s.example/#sign-in=", "http://s.example/#sign-in=rfc_abc",
            "https://me:pw@s.example/#sign-in=rfc_abc", "https://s.example/x?sign-in=rfc_abc", "https://s.example/#sign-in=%zz", "https://s.example/#sign-in=a%0Ab")) {
            assertNull(JoinLink.parse(bad), bad)
        }
    }

    @Test fun `a link never shows its secret in words`() {
        assertFalse("rfc_abc" in JoinLink("https://s.example", "rfc_abc").toString())
        assertFalse("rfc_abc" in Login("https://s.example", "rfc_abc", "phone-1").toString())
    }

    @Test fun `the new login is kept before the owner's ends`() {
        val done = runBlocking {
            joiner.join(JoinLink(station.url, station.owner.secret)) { kept += it; assertTrue(station.owner.active) }
        }
        assertTrue(assertIs<Joined.Done>(done).ownerEnded)
        assertFalse(station.owner.active)
        assertEquals(1, kept.size)
    }

    @Test fun `a code that was used up says so`() {
        station.owner.active = false
        assertEquals(JoinProblem.CODE_ENDED, assertIs<Joined.Failed>(join()).problem)
        assertTrue(kept.isEmpty())
    }

    @Test fun `a station that does not answer changes nothing`() {
        station.silent = true
        assertEquals(JoinProblem.NO_ANSWER, assertIs<Joined.Failed>(join()).problem)
        assertTrue(kept.isEmpty())
    }

    @Test fun `an owner's login that could not be ended is said, and ended later`() {
        station.refuse["POST /v1/admin/clients/cli_owner/revoke"] = SimulatedStation.Refusal(503, "shutting_down")
        val done = assertIs<Joined.Done>(join())
        assertFalse(done.ownerEnded)
        assertEquals(station.owner.name, done.ownerName)
        station.refuse.clear()
        assertTrue(runBlocking { joiner.endOwner(JoinLink(station.url, station.owner.secret)) })
        assertFalse(station.owner.active)
    }

    @Test fun `ending the owner's login works although the reply was lost`() {
        station.loseReply += "POST /v1/admin/clients/cli_owner/revoke"
        assertTrue(assertIs<Joined.Done>(join()).ownerEnded)
    }

    @Test fun `a new login whose reply was lost does not stay behind`() {
        station.loseReply += "POST /v1/admin/clients"
        assertEquals(JoinProblem.NO_ANSWER, assertIs<Joined.Failed>(join()).problem)
        assertEquals(listOf(station.owner.id), station.logins.filter { it.active }.map { it.id })
    }

    @Test fun `a station without the mesh is too old, and its owner's login stays`() {
        station.refuse["POST /v1/admin/clients"] = SimulatedStation.Refusal(400, "invalid_parameter")
        assertEquals(JoinProblem.STATION_TOO_OLD, assertIs<Joined.Failed>(join()).problem)
        assertTrue(station.owner.active)
    }

    @Test fun `a code that is only for the app is taken as it is`() {
        val small = SimulatedStation.Login("cli_app", "phone-app", "rfc_app", "standalone", Joiner.SCOPES)
        station.logins += small
        assertEquals("rfc_app", assertIs<Joined.Done>(join("rfc_app")).login.secret)
        assertTrue(small.active)
        assertEquals(2, station.logins.size)
    }

    @Test fun `any other login is refused`() {
        station.logins += SimulatedStation.Login("cli_x", "program", "rfc_x", "standalone", setOf("observe", "submit"))
        assertEquals(JoinProblem.WRONG_LOGIN, assertIs<Joined.Failed>(join("rfc_x")).problem)
    }
}
