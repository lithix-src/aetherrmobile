package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.time.Clock
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A phone that says what it is and does what it is asked. It runs against the simulated station, and against the station's own program. */
abstract class PhoneContract {
    abstract val url: String
    abstract val ownerSecret: String
    private val owner get() = StationClient(url, ownerSecret)
    private val clock: Clock = Clock.systemUTC()
    private val offers = Offers(look = LookAgain.ITSELF, show = true, ask = true, find = true)

    private lateinit var id: String
    private lateinit var phone: StationClient
    private lateinit var part: Participation
    private lateinit var requests: Requests
    private lateinit var search: Search
    private val finder = MadeUpFinder(clock)

    private fun text(name: String, of: String) = Regex(""""$name":\s*"([^"]+)"""").find(of)!!.groupValues[1]
    private suspend fun start() {
        val made = owner.post("/v1/admin/clients", """{"name":"phone-made-up","kind":"standalone","scopes":["report"],"profiles":[]}""")
        id = text("id", made)
        phone = StationClient(url, text("secret", made))
        part = Participation(phone, "phone-1", "My phone", MadeUpSenses(clock), clock, version = numbers("0.7.0-beta.1"), offers = offers)
        search = Search(phone, finder, clock, { offers.find }, { part.state.value.trusted == true }, null) {}
        requests = Requests(phone, part, clock, { offers }, { setOf(Screen.NOW) }, { true }, search)
    }
    private suspend fun turn() { part.round(); requests.fetch(); requests.work(true) }

    /** What the owner does, and what the owner sees of the newest request. */
    protected abstract suspend fun ask(id: String, body: String)
    protected abstract suspend fun newest(id: String): String
    protected abstract suspend fun trust(id: String)
    protected abstract suspend fun less(id: String, body: String)

    /** Turns root on, and what only root does and sees. */
    protected abstract suspend fun rootOn()
    protected abstract suspend fun find(id: String, ring: Boolean)
    protected abstract suspend fun found(id: String): String

    /** Whether the station keeps to a no, and whether it has no exact place any more. */
    protected abstract suspend fun holds(id: String): Boolean
    protected abstract suspend fun forgot(id: String): Boolean

    @Test fun `root finds it and lets it ring, and it ends that itself`() = runBlocking<Unit> {
        start()
        turn()
        trust(id)
        rootOn()
        turn()
        find(id, ring = false)
        turn()
        found(id).let { assertTrue("51.4779" in it && "34" in it, it) }
        find(id, ring = true)
        turn()
        assertEquals(1, finder.rings)
        search.hush()
        turn()
        search.stop()
        turn()
        newest(id).let { assertTrue("refused" in it, it) }
        assertTrue("51.4779" !in owner.get("/v1/mesh?hours=1"))
    }

    @Test fun `after the person ended a search none begins until they allow it again, and then it does`() = runBlocking<Unit> {
        start()
        turn()
        trust(id)
        rootOn()
        turn()
        find(id, ring = false)
        turn()
        search.stop()
        turn()
        assumeTrue(holds(id), "This station lets another search begin at once. The phone refuses it")
        assertFailsWith<Exception> { find(id, ring = false) }
        part.offer(offers.refused())
        turn()
        assertFailsWith<Exception> { find(id, ring = false) }
        part.offer(offers.anew())
        turn()
        assertEquals(Searches.ANEW, part.offered?.searches)
        assertTrue(forgot(id))
        part.offer(offers)
        turn()
        find(id, ring = false)
        turn()
        assertTrue("51.4779" in found(id), found(id))
    }

    @Test fun `it says where it is before its battery is empty`() = runBlocking<Unit> {
        start()
        turn()
        trust(id)
        rootOn()
        part.offer(offers.copy(show = false)) // A change is said at once, and the answer tells of the trust.
        turn()
        finder.percent = 9
        search.low()
        assertTrue(finder.lastSent != null)
        found(id).let { assertTrue("51.4779" in it && "low_battery" in it, it) }
    }

    @Test fun `it looks again, asks its person, and says what became of it`() = runBlocking<Unit> {
        start()
        turn()
        assertEquals(false, part.state.value.trusted)
        trust(id)
        ask(id, """{"kind":"look"}""")
        turn()
        assertTrue("done" in newest(id), newest(id))
        ask(id, """{"kind":"ask","ask":{"question":"receive_here","frequency_hz":98500000}}""")
        turn()
        requests.press(requests.state.value.single().id, Press.YES)
        turn()
        newest(id).let { assertTrue("done" in it && "yes" in it, it) }
        ask(id, """{"kind":"show","show":{"screen":"map"}}""")
        turn()
        newest(id).let { assertTrue("cannot" in it && "not_known" in it, it) }
        assertTrue("98500000" in owner.get("/v1/mesh?hours=1"))
    }

    @Test fun `it does less while the station asks for that`() = runBlocking<Unit> {
        start()
        turn()
        less(id, """{"paused":true,"pace_seconds":1800,"off":["wifi"]}""")
        val again = Participation(phone, "phone-1", "My phone", MadeUpSenses(clock), clock, version = "0.7.0")
        again.round()
        assertEquals(Less(paused = true, paceSeconds = 1800, off = setOf("wifi")), again.state.value.less)
        assertEquals(null, again.state.value.sentAt)
    }

    @Test fun `waiting ends when something is asked`() = runBlocking<Unit> {
        start()
        turn()
        ask(id, """{"kind":"show","show":{"screen":"now"}}""")
        requests.fetch(waitSeconds = 60)
        requests.work(true)
        assertEquals(Screen.NOW, requests.state.value.single().screen)
        phone.endOwnLogin()
        assertEquals(401, assertFailsWith<Refused> { requests.fetch() }.status)
    }
}

class SimulatedPhoneContract : PhoneContract() {
    private val station = SimulatedStation().apply { phones.knows = SimulatedPhones.Knows.REQUESTS; phones.holds = true }
    override val url get() = station.url
    override val ownerSecret get() = station.owner.secret
    override suspend fun ask(id: String, body: String) { val kind = Regex(""""kind":"(\w+)"""").find(body)!!.groupValues[1]; station.phones.ask(kind, body.substringAfter(""""$kind":""", "").dropLast(1)) }
    override suspend fun newest(id: String) = station.phones.asked.values.maxBy { it.id }.let { "${it.state} ${it.reason} ${it.answer}" }
    override suspend fun trust(id: String) { station.phones.trusted = true }
    override suspend fun less(id: String, body: String) { station.phones.less = body }
    override suspend fun rootOn() { station.phones.root = true }
    override suspend fun find(id: String, ring: Boolean) { station.phones.search(ring) }
    override suspend fun holds(id: String) = true
    override suspend fun forgot(id: String) = station.phones.refusedAt == null
    override suspend fun found(id: String) = station.phones.run { "$found ${if (lastPlaces.isEmpty()) "" else "low_battery $lastPlaces"}" }
    @AfterTest fun close() = station.close()
}

class RealPhoneContract : PhoneContract() {
    private var station: RealStation? = null
    override val url get() = station!!.url
    override val ownerSecret get() = station!!.ownerSecret
    private val owner get() = StationClient(url, ownerSecret)
    override suspend fun ask(id: String, body: String) { owner.post("/v1/device-logins/$id/requests", body) }
    override suspend fun newest(id: String) = Json.parseToJsonElement(owner.get("/v1/device-logins/$id/requests")).jsonObject.getValue("requests").jsonArray.first().toString()
    override suspend fun trust(id: String) { owner.put("/v1/admin/device-logins/$id/trust", """{"trusted":true}""") }
    override suspend fun less(id: String, body: String) { owner.put("/v1/admin/device-logins/$id/asked", body) }
    override suspend fun rootOn() { station!!.ownComputer.run { post("/v1/admin/root/recovery-codes", """{"replace":true}"""); post("/v1/admin/root") } }
    override suspend fun find(id: String, ring: Boolean) { station!!.ownComputer.put("/v1/admin/device-logins/$id/find", """{"ring":$ring}""") }
    override suspend fun found(id: String) = station!!.ownComputer.get("/v1/admin/device-logins/$id/find")
    override suspend fun holds(id: String) = "refused_at" in found(id)
    override suspend fun forgot(id: String) = "51.4779" !in found(id)

    @BeforeTest fun start() {
        assumeTrue(RealStation.program != null, "AETHERRF_TEST_STATION is not set, so the station's own program was not tried")
        station = RealStation(RealStation.program!!)
        // Until the station that can ask is on its main, the program may be one from before. Then there is nothing to try.
        val knows = runBlocking { try { StationClient(url, ownerSecret).get("/v1/admin/device-logins"); true } catch (_: Refused) { false } }
        assumeTrue(knows, "This station cannot ask a phone for anything yet")
    }
    @AfterTest fun close() { station?.close() }
}
