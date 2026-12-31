package aetherrf.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the app needs of a station. It runs against the simulated one, and against the station's own program. */
abstract class StationContract {
    abstract val url: String
    abstract val ownerSecret: String
    private val joiner get() = Joiner { base, secret -> StationClient(base, secret) }

    private fun joined() = runBlocking { assertIs<Joined.Done>(joiner.join(JoinLink(url, ownerSecret)) {}) }
    private fun client(secret: String) = StationClient(url, secret)
    private fun report(vararg findings: Finding, place: Place? = null) = Report(Instant.now(), findings.toList(), place)

    @Test fun `joining makes a smaller login and ends the owner's`() = runBlocking<Unit> {
        val done = joined()
        assertTrue(done.ownerEnded)
        val me = client(done.login.secret).me()
        assertEquals("standalone", me.kind)
        assertEquals(Joiner.SCOPES, me.scopes.toSet())
        assertEquals(401, assertFailsWith<Refused> { client(ownerSecret).me() }.status)
        assertEquals(403, assertFailsWith<Refused> { client(done.login.secret).clients() }.status)
    }

    @Test fun `a phone reports cell towers, connection and place, and leaves nothing behind`() = runBlocking<Unit> {
        val phone = client(joined().login.secret)
        phone.takePart("phone-made-up", "My phone")
        phone.report("phone-made-up", report(
            Finding.connection(Via.CELLULAR, 38, 24_000), Finding.cells("4g", 3, -91), Finding.cells("5g", 1, null), Finding.noCells("3g"),
            place = Place.of(51.4779, -0.0015, 12.0),
        ))
        phone.report("phone-made-up", report(Finding.notLooked()))
        phone.report("phone-made-up", report(Finding.noNetwork()))
        phone.leave("phone-made-up")
        assertEquals(404, assertFailsWith<Refused> { phone.report("phone-made-up", report(Finding.notLooked())) }.status)
    }

    @Test fun `a phone reports how many Wi-Fi networks and Bluetooth devices, none, or that it could not look`() = runBlocking<Unit> {
        val phone = client(joined().login.secret)
        phone.takePart("phone-made-up", "My phone")
        for (kind in Nearby.entries) for (look in listOf(NearbyLook.Found(14, -48), NearbyLook.Found(1, null), NearbyLook.Nothing, NearbyLook.NotLooked(WhyNot.REFUSED)))
            phone.report("phone-made-up", report(Finding.nearby(kind, look), place = Place.of(51.4779, -0.0015, 12.0)))
    }

    @Test fun `a report that is too old is refused`() = runBlocking<Unit> {
        val phone = client(joined().login.secret)
        phone.takePart("phone-made-up", "My phone")
        val old = Report(Instant.now().minusSeconds(25 * 3600), listOf(Finding.notLooked()), null)
        assertEquals(400, assertFailsWith<Refused> { phone.report("phone-made-up", old) }.status)
    }

    @Test fun `the phone reads what the station receives`() = runBlocking<Unit> {
        val phone = client(joined().login.secret)
        var view = StationReader(phone).read()
        repeat(50) { if (view.look == null) { delay(100); view = StationReader(phone).read() } }
        assertTrue(view.simulated)
        val look = assertNotNull(view.look)
        assertEquals("FM radio", look.band)
        assertTrue(look.signals >= 3 && look.strongest.size == 3, "$look")
        assertTrue(look.strongest.zipWithNext().all { (a, b) -> a.aboveNoiseDb >= b.aboveNoiseDb })
        assertTrue(look.curve.size > 50)
    }

    @Test fun `the station answers without a login only that it is there`() = runBlocking<Unit> {
        assertTrue(StationClient(url, null).health() >= 0)
        assertEquals(401, assertFailsWith<Refused> { client("rfc_wrong").me() }.status)
    }
}

class SimulatedStationContract : StationContract() {
    private val station = SimulatedStation()
    override val url get() = station.url
    override val ownerSecret get() = station.owner.secret
    @AfterTest fun close() = station.close()
}

class RealStationContract : StationContract() {
    private var station: RealStation? = null
    override val url get() = station!!.url
    override val ownerSecret get() = station!!.ownerSecret

    @BeforeTest fun start() {
        assumeTrue(RealStation.program != null, "AETHERRF_TEST_STATION is not set, so the station's own program was not tried")
        station = RealStation(RealStation.program!!)
    }

    @AfterTest fun close() { station?.close() }
}
