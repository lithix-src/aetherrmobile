package aetherrf.core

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

/** What the app needs of a station that knows one-time codes. It runs against the simulated one, and against the station's own program. */
abstract class DeviceContract {
    abstract val url: String
    abstract val ownerSecret: String
    /** The devices reach the station here. With the station's own program this is its encrypted port. */
    open val link: (String) -> JoinLink = { JoinLink(url, it, once = true) }
    private val joiner = Joiner { base, secret, certificate -> StationClient(base, secret, certificate = certificate) }

    protected fun make(vararg scopes: String, profiles: String = ""): String = runBlocking {
        StationClient(url, ownerSecret).post("/v1/admin/clients",
            """{"name":"phone-made-up","kind":"standalone","scopes":[${scopes.joinToString(",") { "\"$it\"" }}],"profiles":[$profiles],"one_time":true}""")
    }
    private fun code(answer: String) = Regex(""""secret":\s*"([^"]+)"""").find(answer)!!.groupValues[1]
    private fun use(half: Joining) = runBlocking { joiner.use(half) {} }
    private fun join(vararg scopes: String, profiles: String = "") = assertIs<Joined.Done>(use(Joining(link(code(make(*scopes, profiles = profiles)))))).login
    private fun phone(login: Login) = StationClient(login.station, login.secret, certificate = login.certificate)
    private val report get() = Report(Instant.now(), listOf(Finding.noNetwork()), Place.of(51.4779, -0.0015, 12.0))

    @Test fun `a phone that only reports joins, reports, is one source, and leaves nothing behind`() = runBlocking<Unit> {
        val login = join("report")
        assertEquals(setOf("report"), login.scopes)
        val phone = phone(login)
        phone.takePart("phone-made-up", "My phone")
        phone.report("phone-made-up", report)
        assertEquals(409, assertFailsWith<Refused> { phone.takePart("phone-other", "My phone") }.status)
        assertEquals(403, assertFailsWith<Refused> { phone.me() }.status)
        val owner = StationClient(url, ownerSecret)
        assertTrue("phone-made-up" in owner.get("/v1/mesh?hours=1"))
        phone.endOwnLogin()
        assertEquals(401, assertFailsWith<Refused> { phone.endOwnLogin() }.status)
        assertTrue(""""id":"phone-made-up"""" !in owner.get("/v1/mesh?hours=1").replace(": ", ":"))
    }

    @Test fun `the same request again is the same login, and another one comes too late`() {
        val half = Joining(link(code(make("report"))))
        repeat(2) { assertEquals(half.secret, assertIs<Joined.Done>(use(half)).login.secret) }
        assertEquals(JoinProblem.CODE_USED, assertIs<Joined.Failed>(use(Joining(half.link))).problem)
        assertEquals(JoinProblem.CODE_UNKNOWN, assertIs<Joined.Failed>(use(Joining(link("rfc_once_other")))).problem)
    }

    @Test fun `each choice of the owner says what the app may offer`() = runBlocking<Unit> {
        val view = join("report", "observe", "locate")
        assertEquals(Joiner.SCOPES, view.scopes)
        assertEquals(Rights(), phone(view).rights())
        assertNotNull(StationReader(phone(view)).read().here)
        phone(view).endOwnLogin()
        val all = join(*Joiner.WANTED.toTypedArray(), profiles = """"fm_baseline","listen","finder"""")
        assertEquals(Joiner.WANTED, all.scopes)
        val rights = phone(all).rights()
        assertTrue(rights.refresh && rights.scan && rights.cancel && rights.ask && rights.listen == "listen", "$rights")
    }
}

class SimulatedDeviceContract : DeviceContract() {
    private val station = SimulatedStation().apply { controls.recipes["listen"] = "broadcast_audio" }
    override val url get() = station.url
    override val ownerSecret get() = station.owner.secret
    @AfterTest fun close() = station.close()
}

class RealDeviceContract : DeviceContract() {
    private var station: RealStation? = null
    override val url get() = station!!.url
    override val ownerSecret get() = station!!.ownerSecret
    override val link: (String) -> JoinLink = { code -> JoinLink(station!!.direct, code, mark, once = true) }
    private lateinit var mark: String

    @BeforeTest fun start() {
        assumeTrue(RealStation.program != null, "AETHERRF_TEST_STATION is not set, so the station's own program was not tried")
        station = RealStation(RealStation.program!!, "-direct")
        // The code to scan, as the station itself writes it.
        val links = Regex("""https://[^"\s]+#device=[^"\s]+""").findAll(make("report").replace("\\u0026", "&")).map { it.value }.toList()
        assertEquals(2, links.size, "$links")
        assertTrue(links.all { JoinLink.parse(it)?.once == true }, "$links")
        val own = links.mapNotNull(JoinLink::parse).single { it.certificate != null }
        assertEquals(station!!.direct, own.station)
        mark = own.certificate!!
        runBlocking { StationClient(url, ownerSecret).run { clients().filter { it.name == "phone-made-up" }.forEach { revoke(it.id) } } }
    }

    @AfterTest fun close() { station?.close() }
}
