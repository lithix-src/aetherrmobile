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
    private val joiner = Joiner { base, secret, _ -> StationClient(base, secret, timeoutMs = 400) }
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

    @Test fun `the new login may use the radio and ask, and never manage the station`() {
        join()
        val mine = station.logins.last()
        assertEquals(setOf("observe", "locate", "report", "submit", "cancel", "live", "discuss"), mine.scopes)
        assertEquals("standalone", mine.kind)
        assertEquals(setOf("finder", "listen", "watch"), mine.profiles.toSet())
    }

    @Test fun `what listening and watching need is added only if it is missing`() {
        station.controls.recipes["radio"] = "broadcast_audio"
        join()
        assertEquals(setOf("finder", "radio", "watch"), station.logins.last().profiles.toSet())
        assertEquals(listOf("PUT /v1/admin/profiles/watch"), station.requests.filter { it.startsWith("PUT ") })
    }

    @Test fun `a station that cannot receive television gets no recipe for it`() {
        station.controls.television = false
        join()
        assertEquals(setOf("finder", "listen"), station.logins.last().profiles.toSet())
    }

    @Test fun `a station that takes no recipe can still be joined`() {
        station.refuse["PUT /v1/admin/profiles/"] = SimulatedStation.Refusal(409, "invalid_state")
        assertTrue(assertIs<Joined.Done>(join()).ownerEnded)
        assertEquals(listOf("finder"), station.logins.last().profiles)
    }

    @Test fun `the rights of a login say what the app may offer`() {
        fun rights(secret: String) = runBlocking { StationClient(station.url, secret).rights() }
        join()
        val all = rights(station.logins.last().secret)
        assertTrue(all.refresh && all.ask && all.scan && all.cancel)
        assertEquals("listen" to "watch", all.listen to all.watch)
        assertEquals("Maxwell", all.agent)
        // A phone that joined with an earlier version of the app only looks.
        station.logins += SimulatedStation.Login("cli_old", "phone-old", "rfc_old", "standalone", Joiner.SCOPES)
        assertEquals(Rights(), rights("rfc_old"))
        station.controls.agent = null
        assertFalse(rights(station.logins[1].secret).ask)
    }
}
