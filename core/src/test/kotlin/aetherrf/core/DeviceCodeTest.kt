package aetherrf.core

import kotlinx.coroutines.runBlocking
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Joining with a code that works once, as the station's page prints it under “Add a device”. */
class DeviceCodeTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val joiner = Joiner { base, secret, _ -> StationClient(base, secret, timeoutMs = 400) }
    private val kept = mutableListOf<Login>()
    private val mark = "0f".repeat(32)
    private fun half(code: String) = Joining(JoinLink(station.url, code, once = true))
    private fun use(half: Joining) = runBlocking { joiner.use(half) { kept += it } }
    private fun problem(done: Joined) = assertIs<Joined.Failed>(done).problem
    @AfterTest fun close() = station.close()

    @Test fun `a one-time code is read, with the certificate if it names one`() {
        assertEquals(JoinLink("https://station.example.ts.net", "rfc_once_abc", once = true), JoinLink.parse("https://station.example.ts.net/#device=rfc_once_abc\n"))
        val own = assertNotNull(JoinLink.parse("https://192.168.1.20:8443/#device=rfc_once_abc&cert=$mark"))
        assertEquals(JoinLink("https://192.168.1.20:8443", "rfc_once_abc", mark, once = true), own)
        assertEquals(mark, JoinLink.parse("https://192.168.1.20:8443/#device=rfc_once_abc&cert=${mark.uppercase()}")?.certificate)
        assertFalse(assertNotNull(JoinLink.parse("https://s.example/#sign-in=rfc_abc")).once)
    }

    @Test fun `a certificate that cannot be read is never ignored`() {
        for (bad in listOf("", "00ff", "zz".repeat(32), mark + "00")) assertNull(JoinLink.parse("https://192.168.1.20:8443/#device=rfc_once_abc&cert=$bad"), bad)
        for (bad in listOf("https://s.example/#device=", "http://s.example/#device=rfc_once_abc", "https://s.example/#device=a%0Ab")) assertNull(JoinLink.parse(bad), bad)
    }

    @Test fun `a one-time code of an owner is recognized`() {
        assertTrue(assertNotNull(JoinLink.parse("https://s.example/#sign-in=rfc_once_abc")).ownersOnce)
        assertFalse(assertNotNull(JoinLink.parse("https://s.example/#sign-in=rfc_abc")).ownersOnce)
        assertFalse(assertNotNull(JoinLink.parse("https://s.example/#device=rfc_once_abc")).ownersOnce)
    }

    @Test fun `each joining has a secret of its own with 160 random bits, and never says it`() {
        val (a, b) = half("rfc_once_abc") to half("rfc_once_abc")
        assertNotEquals(a.secret, b.secret)
        assertTrue(Regex("rfc_[0-9a-f]{40}").matches(a.secret))
        assertFalse(a.secret in a.toString() || "rfc_once_abc" in a.toString())
    }

    @Test fun `the code is swapped for the secret, which the station never sees`() {
        val half = half(station.invite("report", "observe", "locate"))
        val login = assertIs<Joined.Done>(use(half)).login
        assertEquals(listOf("POST /v1/me/secret"), station.requests)
        assertEquals(half.secret, login.secret)
        assertEquals(setOf("report", "observe", "locate"), login.scopes)
        assertEquals(station.logins.last().name, login.name)
        assertEquals(1, kept.size)
        assertEquals("standalone", runBlocking { StationClient(station.url, login.secret).me() }.kind)
    }

    @Test fun `a login that only reports is taken, and never asked what it is`() {
        val done = assertIs<Joined.Done>(use(half(station.invite("report"))))
        assertEquals(setOf("report"), done.login.scopes)
        assertTrue(done.ownerEnded)
        assertFalse("GET /v1/me" in station.requests)
    }

    @Test fun `whatever the station allows is taken as it comes`() {
        assertEquals(Joiner.WANTED, assertIs<Joined.Done>(use(half(station.invite(*Joiner.WANTED.toTypedArray())))).login.scopes)
        assertEquals(setOf("report", "something_new"), assertIs<Joined.Done>(use(half(station.invite("report", "something_new")))).login.scopes)
    }

    @Test fun `a lost answer is asked for again with the same secret, also when the code is long over`() {
        val half = half(station.invite("report"))
        station.loseReply += "POST /v1/me/secret"
        assertEquals(JoinProblem.NO_ANSWER, problem(use(half)))
        assertTrue(kept.isEmpty())
        station.loseReply.clear()
        clock.pass(Duration.ofHours(5))
        assertEquals(half.secret, assertIs<Joined.Done>(use(half)).login.secret)
    }

    @Test fun `somebody who was quicker does not go unnoticed`() {
        val code = station.invite("report")
        use(half(code))
        assertEquals(JoinProblem.CODE_USED, problem(use(half(code))))
        assertEquals(1, kept.size)
    }

    @Test fun `a code that is over, and one that the station does not know, need a new one`() {
        val code = station.invite("report")
        clock.pass(Duration.ofMinutes(15))
        assertEquals(JoinProblem.CODE_EXPIRED, problem(use(half(code))))
        assertEquals(JoinProblem.CODE_UNKNOWN, problem(use(half("rfc_once_other"))))
        for (one in listOf(JoinProblem.CODE_USED, JoinProblem.CODE_EXPIRED, JoinProblem.CODE_UNKNOWN)) assertTrue(one.over)
        assertFalse(JoinProblem.NO_ANSWER.over)
    }

    @Test fun `the app never keeps an owner's or a broker's login, and ends it`() {
        for (kind in listOf("owner", "broker")) {
            assertEquals(JoinProblem.WRONG_LOGIN, problem(use(half(station.invite("report", kind = kind)))))
            assertFalse(station.logins.last().active)
        }
        assertTrue(kept.isEmpty())
    }

    @Test fun `the phone ends its own login, and what it reported goes with it`() = runBlocking<Unit> {
        val login = assertIs<Joined.Done>(use(half(station.invite("report")))).login
        val phone = StationClient(station.url, login.secret)
        phone.takePart("phone-1", "My phone")
        phone.endOwnLogin()
        assertFalse(station.logins.last().active)
        assertTrue(station.sources.isEmpty())
    }

    @Test fun `a login that could manage the station is not for a phone, and is ended`() {
        for (more in listOf("manage", "audit", "override_rf_params")) {
            assertEquals(JoinProblem.WRONG_LOGIN, problem(use(half(station.invite("report", "observe", more)))), more)
            assertFalse(station.logins.last().active, more)
        }
        assertTrue(kept.isEmpty())
    }
}
