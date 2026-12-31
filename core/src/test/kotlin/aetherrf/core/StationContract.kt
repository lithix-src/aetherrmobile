package aetherrf.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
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
    private val joiner get() = Joiner { base, secret, _ -> StationClient(base, secret) }

    private fun joined() = runBlocking { assertIs<Joined.Done>(joiner.join(JoinLink(url, ownerSecret)) {}) }
    private fun client(secret: String) = StationClient(url, secret)
    private fun report(vararg findings: Finding, place: Place? = null) = Report(Instant.now(), findings.toList(), place)

    @Test fun `joining makes a smaller login and ends the owner's`() = runBlocking<Unit> {
        val done = joined()
        assertTrue(done.ownerEnded)
        val me = client(done.login.secret).me()
        assertEquals("standalone", me.kind)
        assertEquals(Joiner.WANTED, me.scopes.toSet())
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

    private fun <T> eventually(what: String, read: suspend () -> T?): T = runBlocking {
        repeat(150) { read()?.let { return@runBlocking it }; delay(100) }
        error("waited in vain for: $what")
    }

    @Test fun `a refresh is started, followed and ended`() {
        val phone = client(joined().login.secret)
        assertTrue(runBlocking { phone.rights() }.refresh)
        val round = assertNotNull(runBlocking { phone.refresh() }.round)
        assertTrue(round.total > 3)
        assertNotNull(eventually("the round") { phone.here()?.round })
        runBlocking { phone.endRefresh() }
        assertTrue(eventually("the end") { phone.here()?.round?.takeIf { !it.goesOn } }.state in listOf("ended", "done"))
    }

    @Test fun `an FM station is heard, recorded and kept`() = onAir(Medium.LISTEN, 98_500_000)
    @Test fun `a television channel is seen, recorded and kept`() = onAir(Medium.WATCH, 539_000_000)

    private fun onAir(medium: Medium, hz: Long) {
        val phone = client(joined().login.secret)
        val rights = runBlocking { phone.rights() }
        val live = Live(phone)
        val job = runBlocking { live.request(assertNotNull(if (medium == Medium.LISTEN) rights.listen else rights.watch), hz, null, "key-made-up-$medium") }
        assertEquals("running", eventually("its turn") { live.job(job.id).takeIf { it.state != "queued" } }.state)
        var first: ByteArray? = null
        var pieces = 0
        var status: LiveLine? = null
        runBlocking {
            live.watch(job.id).takeWhile { pieces < 2 || status?.let { it.station_text ?: it.television } == null }.collect {
                if (it.type == "status") status = it
                if (it.type == "audio") { assertTrue(it.bytes().size % 2 == 0); pieces++ }
                if (it.type == "video") if (it.first) first = it.bytes() else { assertNotNull(Fragments().apply { begin(first!!) }.next(it.bytes())); pieces++ }
            }
            live.record(job.id, true)
            live.finish(job.id)
        }
        if (medium == Medium.LISTEN) assertEquals(true, status!!.station_heard) else assertTrue(status!!.television!!.programs.any { it.shown })
        assertEquals("succeeded", eventually("the end") { live.job(job.id).takeIf { it.state !in listOf("running", "stopping") } }.state)
    }

    @Test fun `the agent answers with sources, and what to play is an action`() {
        val phone = client(joined().login.secret)
        assertTrue(runBlocking { phone.rights() }.ask)
        val asking = Asking(phone)
        var talk = runBlocking { asking.ask(null, "What stands out?", scan = false, spoken = false, key = "key-made-up-1") }
        talk = eventually("an answer") { asking.read(talk.id).takeIf { it.state != "answering" } }
        assertEquals("answered", talk.state)
        assertTrue(talk.turns.single().parts.any { it.kind == "source" } && talk.sources.isNotEmpty(), "$talk")
        runBlocking { asking.ask(talk.id, "Play 98.5", scan = false, spoken = false, key = "key-made-up-2") }
        val action = eventually("an answer") { asking.read(talk.id).takeIf { it.state != "answering" } }.turns.last().action
        assertEquals("listen", action?.action)
        assertEquals(false, action?.starts)
    }

    @Test fun `what was said becomes words`() {
        val phone = client(joined().login.secret)
        assertEquals("ready", runBlocking { phone.voice() }?.state)
        assertTrue(runBlocking { phone.transcribe(wav(ByteArray(32_000), 16_000)) }.isNotBlank())
    }

    @Test fun `the station has what the map needs`() = runBlocking<Unit> {
        val phone = client(joined().login.secret)
        phone.takePart("phone-made-up", "My phone")
        phone.report("phone-made-up", report(Finding.connection(Via.CELLULAR, 38, null), place = Place.of(51.4779, -0.0015, 12.0)))
        phone.report("phone-made-up", report(Finding.noNetwork(), place = Place.of(51.5179, -0.0015, 12.0)))
        val view = MapReader(phone, "phone-made-up").read()
        assertEquals(setOf(true, false), view.squares.map { it.network }.toSet())
        val world = phone.mapTile("world", -180.0, -90.0)
        assertTrue(world.land.isNotEmpty() && "45_0" in world.tiles)
        assertTrue(phone.mapTile("45_0", 0.0, 45.0).names.any { it.name == "Paris" })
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
