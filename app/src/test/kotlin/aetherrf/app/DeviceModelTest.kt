package aetherrf.app

import aetherrf.core.JoinProblem
import aetherrf.core.Joiner
import aetherrf.core.SimulatedStation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration

/** Joining with a code that works once, what each login shows, and leaving the station again. */
@RunWith(RobolectricTestRunner::class)
class DeviceModelTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var it: Setup
    private val shown get() = it.model.shown.value
    private val confirm get() = shown.stage as? Stage.Confirm

    @Before fun start() { it = Setup(folder.root) }
    @After fun close() = it.close()

    private fun scan(link: String) { it.model.scanned(link); it.until("the station answers") { confirm?.ready == true } }

    @Test fun `a phone that only reports takes part, and never asks what it may not know`() {
        it.joined(takePart = true, link = it.invited("report"))
        it.until("a report") { shown.phone.sentAt != null }
        it.until("the station is there") { shown.reach == Reach.ONLINE }
        assertEquals(setOf("report"), shown.scopes)
        it.pass(Duration.ofMinutes(3))
        it.until("it was asked again") { it.station.requests.count { r -> r == "GET /v1/health" } > 3 }
        val calls = it.station.requests.map { r -> r.substringBefore("/phone-") }.toSet()
        assertEquals(setOf("GET /v1/health", "POST /v1/me/secret", "PUT /v1/me/device", "PUT /v1/mesh/sources", "POST /v1/mesh/sources"), calls)
        assertNull(it.store.joining())
    }

    @Test fun `the secret is on the phone before the first try`() {
        scan(it.invited("report"))
        it.station.loseReply += "POST /v1/me/secret"
        it.model.join("My phone")
        assertNotNull(it.store.joining())
        it.until("no answer") { confirm?.problem == JoinProblem.NO_ANSWER.words }
        assertTrue(confirm!!.ready)
        val secret = it.store.joining()!!.secret
        it.station.loseReply.clear()
        it.model.join("My phone")
        it.until("it joined") { shown.stage == Stage.Allow }
        assertEquals(secret, it.store.read()!!.login.secret)
        assertNull(it.store.joining())
    }

    @Test fun `an app that Android ended meanwhile goes on with the same secret`() {
        scan(it.invited("report"))
        it.station.loseReply += "POST /v1/me/secret"
        it.model.join("My phone")
        it.until("no answer") { confirm?.problem != null }
        it.end()
        it.station.loseReply.clear()
        val before = it.station.requests.size
        val again = it.open()
        assertEquals("station.example.ts.net", (again.shown.value.stage as Stage.Confirm).host)
        assertEquals(before, it.station.requests.size)
        again.check()
        it.until("the station answers") { (again.shown.value.stage as? Stage.Confirm)?.ready == true }
        again.join("My phone")
        it.until("it joined") { again.shown.value.stage == Stage.Allow }
    }

    @Test fun `who gives up and scans the same code again gets the login that was meant for this phone`() {
        val link = it.invited("report")
        scan(link)
        it.station.loseReply += "POST /v1/me/secret"
        it.model.join("My phone")
        it.until("no answer") { confirm?.problem != null }
        it.model.cancelJoining()
        assertTrue(it.open().shown.value.stage is Stage.Scan)
        it.station.loseReply.clear()
        scan(link)
        it.model.join("My phone")
        it.until("it joined") { shown.stage == Stage.Allow }
    }

    @Test fun `a used code says what to do, and cannot be tried again`() {
        val link = it.invited("report")
        it.station.logins.last().hash = "somebody else"
        scan(link)
        it.model.join("My phone")
        it.until("it is refused") { confirm?.problem == JoinProblem.CODE_USED.words }
        assertTrue(confirm!!.over)
        assertFalse(confirm!!.ready)
        assertNull(it.store.joining())
        assertNull(it.store.read())
    }

    @Test fun `a one-time code of an owner is not taken, and nothing is sent`() {
        it.model.scanned("https://station.example.ts.net/#sign-in=rfc_once_made_up")
        assertTrue((shown.stage as Stage.Scan).problem!!.contains("Add a device"))
        assertTrue(it.station.requests.isEmpty())
    }

    @Test fun `disconnecting ends the login at the station, and deletes what the phone reported`() {
        it.joined(takePart = true, link = it.invited("report"))
        it.until("a report") { shown.phone.sentAt != null }
        it.model.disconnect()
        assertFalse(it.sensing)
        it.until("it is forgotten") { shown.stage is Stage.Scan }
        assertFalse(it.station.logins.last().active)
        assertTrue(it.station.sources.isEmpty())
        assertNull(it.store.read())
        assertNull((shown.stage as Stage.Scan).problem)
    }

    @Test fun `without an answer the login stays until the person decides`() {
        it.joined(takePart = true, link = it.invited("report"))
        it.until("a report") { shown.phone.sentAt != null }
        it.station.silent = true
        it.model.disconnect()
        it.until("it says so") { (shown.stage as? Stage.Leaving)?.problem?.contains("still valid") == true }
        assertNotNull(it.store.read())
        it.model.stay()
        assertEquals(Stage.Home, shown.stage)
        assertFalse(shown.phone.on)
        assertNotNull(it.model.desk.value)
        it.model.disconnect()
        it.until("it says so again") { (shown.stage as? Stage.Leaving)?.problem != null }
        it.station.silent = false
        it.model.disconnect()
        it.until("it is forgotten") { shown.stage is Stage.Scan }
        assertFalse(it.station.logins.last().active)
    }

    @Test fun `the station can be forgotten without its answer`() {
        it.joined(takePart = false, link = it.invited("report"))
        it.station.silent = true
        it.model.disconnect()
        it.until("it says so") { (shown.stage as? Stage.Leaving)?.problem != null }
        it.model.forget()
        assertTrue(shown.stage is Stage.Scan)
        assertNull(it.store.read())
    }

    @Test fun `a login that the station ended already is just forgotten`() {
        it.joined(takePart = false, link = it.invited("report"))
        it.station.logins.last().active = false
        it.model.disconnect()
        it.until("it is forgotten") { shown.stage is Stage.Scan }
        assertNull((shown.stage as Stage.Scan).problem)
    }

    @Test fun `an older station cannot end it, so the person is told to`() {
        it.station.knowsCodes = false
        it.joined(takePart = false)
        val name = shown.loginName
        it.model.disconnect()
        it.until("it is forgotten") { shown.stage is Stage.Scan }
        assertTrue((shown.stage as Stage.Scan).problem!!.contains(name))
        assertTrue(it.station.logins.last().active)
    }

    @Test fun `what answers with another certificate is not the station`() {
        it.station.close()
        val own = okhttp3.tls.HeldCertificate.Builder().build()
        SimulatedStation(own).use { station ->
            it.use(station.url)
            it.model.inSight(true)
            it.model.scanned("https://192.168.1.20:8443/#device=rfc_once_made_up&cert=${"0f".repeat(32)}")
            it.until("it is refused") { confirm?.problem == JoinProblem.BAD_CERTIFICATE.words }
            assertTrue(station.requests.isEmpty())
        }
    }

    @Test fun `a full login has all of it at once`() {
        it.joined(takePart = false, link = it.invited(*Joiner.WANTED.toTypedArray()))
        it.until("the rights were read") { it.desk.state.value.known }
        assertTrue(it.desk.state.value.rights.refresh)
        assertEquals(Joiner.WANTED, shown.scopes)
    }
}
