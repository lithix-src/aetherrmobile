package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the station asks a phone for, and what becomes of it. */
class RequestsTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }.apply { phones.knows = SimulatedPhones.Knows.REQUESTS }
    private val phones get() = station.phones
    private val senses = MadeUpSenses(clock)
    private var maySay = true
    private var offers = Offers(look = LookAgain.ITSELF, show = true, ask = true)
    private val client = StationClient(station.url, station.owner.secret, timeoutMs = 400)
    private val part = Participation(client, "phone-1", "My phone", senses, clock, version = "0.7.0", offers = offers)
    private val requests = Requests(client, part, clock, { offers }, { setOf(Screen.NOW, Screen.SIGNALS) }, { maySay })
    private val sent get() = station.sources["phone-1"]?.reports.orEmpty()
    private val cards get() = requests.state.value

    /** One turn of the app, as AppModel does it. */
    private fun turn(time: Duration = Duration.ofSeconds(1), inSight: Boolean = true) = runBlocking { clock.pass(time); part.round(inSight); requests.fetch(); requests.work(inSight) }
    private fun trusted() { phones.trusted = true; turn() }

    @AfterTest fun close() = station.close()

    @Test fun `a trusted phone looks again by itself, reports, and then says when it looked`() {
        trusted()
        clock.pass(Duration.ofMinutes(3)) // What arrived before is too old for it now.
        val one = phones.ask("look")
        turn(Duration.ofSeconds(20), inSight = false)
        assertEquals("done", one.state)
        assertEquals(listOf("req_1 taken", "req_1 done"), phones.replies)
        assertEquals(2, sent.size)
        assertFalse(one.lookedAt!!.isBefore(one.newerThan))
        assertTrue(cards.isEmpty())
    }

    @Test fun `a report that is new enough is the answer already`() {
        turn()
        val at = clock.instant()
        phones.trusted = true
        turn(Duration.ofSeconds(30))
        val one = phones.ask("look")
        turn(Duration.ofSeconds(10))
        assertEquals("done", one.state)
        assertEquals(at, one.lookedAt)
        assertEquals(1, sent.size)
    }

    @Test fun `without trust it waits for the tap, and says so once`() {
        turn()
        val one = phones.ask("look", by = "agent")
        repeat(3) { turn() }
        assertEquals(listOf("req_1 taken"), phones.replies)
        val card = cards.single()
        assertEquals(listOf(Wish.Kind.LOOK, true, false), listOf(card.kind, card.agent, card.busy))
        requests.press(card.id, Press.YES)
        assertTrue(cards.single().busy)
        turn()
        assertEquals("done", one.state)
        assertTrue(cards.isEmpty())
    }

    @Test fun `the person's own choice of a tap counts, also if the station needs none`() {
        trusted()
        offers = offers.copy(look = LookAgain.TAP)
        val one = phones.ask("look")
        assertFalse(one.tap)
        turn()
        assertEquals("taken", one.state)
        requests.press(cards.single().id, Press.NO)
        turn()
        assertEquals("refused", one.state)
    }

    @Test fun `a look without a network is not done until its report arrived`() {
        trusted()
        clock.pass(Duration.ofMinutes(3)) // What arrived before is too old for it now.
        val one = phones.ask("look")
        station.refuse["POST /v1/mesh"] = SimulatedStation.Refusal(503, "shutting_down")
        turn(Duration.ofMinutes(3))
        val waits = part.state.value.waiting
        repeat(3) { turn() }
        assertEquals("taken", one.state)
        assertEquals(waits, part.state.value.waiting) // It does not make a new report each time.
        station.refuse.clear()
        turn()
        assertEquals("done", one.state)
    }

    @Test fun `if one sense looked it is done, and if none did it says why, after the report`() {
        trusted()
        senses.nearby[Nearby.WIFI] = NearbyLook.NotLooked(WhyNot.REFUSED)
        senses.nearby[Nearby.BLUETOOTH] = NearbyLook.NotLooked(WhyNot.SCREEN_OFF)
        turn(Duration.ofMinutes(3))
        fun look(vararg of: String) = phones.ask("look", """{"senses":[${of.joinToString(",") { "\"$it\"" }}],"newer_than":"NEWER"}""")
        val both = look("cellular", "wifi")
        val wifi = look("wifi")
        val bluetooth = look("bluetooth")
        turn(Duration.ofMinutes(3))
        assertEquals(listOf("done" to null, "cannot" to "try_later", "cannot" to "screen_off"), listOf(both, wifi, bluetooth).map { it.state to it.reason })
        assertTrue(sent.last()["findings"]!!.jsonArray.any { """"wifi","state":"not_looked"""" in it.toString() })
    }

    @Test fun `senses that are off stay off`() {
        trusted()
        part.switch(setOf(Sense.WIFI))
        val one = phones.ask("look", """{"senses":["wifi"],"newer_than":"NEWER"}""")
        turn()
        assertEquals("cannot" to "sense_off", one.state to one.reason)
    }

    @Test fun `what is not offered, not known, or not for this login is answered so`() {
        trusted()
        val answers = listOf("find" to """{"every_seconds":60,"ring":1}""", "dance" to "{}", "show" to """{"screen":"record","observation_id":"obs_1"}""", "show" to """{"screen":"map"}""",
            "ask" to """{"question":"what_is_that","frequency_hz":98500000}""").map { (kind, details) -> phones.ask(kind, details) }
        offers = offers.copy(look = LookAgain.OFF)
        val look = phones.ask("look")
        turn()
        assertEquals(listOf("not_offered", "not_known", "not_known", "not_known", "not_known", "not_offered"), (answers + look).map { it.reason })
        assertTrue(cards.isEmpty())
    }

    @Test fun `a question becomes a finding of a person, and then an answer`() {
        turn()
        fun asks(hz: Long) = phones.ask("ask", """{"question":"receive_here","frequency_hz":$hz}""")
        val yes = asks(98_500_000); val no = asks(94_900_000); val unsure = asks(162_550_000)
        turn()
        val before = sent.size
        cards.zip(listOf(Press.YES, Press.NO, Press.UNSURE)).forEach { (card, press) -> requests.press(card.id, press) }
        turn()
        assertEquals(listOf("yes", "no", "unsure"), listOf(yes, no, unsure).map { it.answer })
        val said = sent.drop(before)
        assertEquals(listOf("found", "nothing"), said.map { it["findings"]!!.jsonArray.single().jsonObject["state"].toString().trim('"') })
        assertTrue(said.all { "place" in it && """"basis":"person"""" in it.toString() })
        assertEquals(1, station.requests.count { it.endsWith("/req_3") } - 1) // taken, and done.
    }

    @Test fun `a card that opens a screen is done once it was pressed`() {
        turn()
        val one = phones.ask("show", """{"screen":"signals","frequency_hz":98500000}""")
        turn()
        assertEquals(listOf(Screen.SIGNALS, 98_500_000L), cards.single().let { listOf(it.screen, it.frequencyHz) })
        requests.press(cards.single().id, Press.YES)
        turn()
        assertEquals("done", one.state)
    }

    @Test fun `out of sight and without notifications nobody could see it`() {
        turn()
        maySay = false
        val one = phones.ask("show", """{"screen":"now"}""")
        turn(inSight = false)
        assertEquals("cannot" to "not_open", one.state to one.reason)
        maySay = true
        val two = phones.ask("show", """{"screen":"now"}""")
        turn(inSight = false)
        assertEquals("taken", two.state)
        assertEquals(1, cards.size)
    }

    @Test fun `paused, looks and questions wait`() {
        turn()
        val one = phones.ask("ask", """{"question":"receive_here","frequency_hz":98500000}""")
        phones.less = """{"paused":true,"off":[]}"""
        turn(Duration.ofMinutes(1))
        assertEquals("waiting" to 0, one.state to cards.size)
        phones.less = """{"paused":false,"off":[]}"""
        turn(Duration.ofMinutes(1))
        assertEquals("taken" to 1, one.state to cards.size)
    }

    @Test fun `what is over disappears, whoever ended it`() {
        turn()
        val one = phones.ask("show", """{"screen":"now"}""")
        phones.ask("show", """{"screen":"signals"}""")
        turn()
        assertEquals(2, cards.size)
        one.open = false // Someone took it back.
        requests.press("req_1", Press.YES)
        runBlocking { requests.work(true) }
        assertEquals(listOf("req_2"), cards.map { it.id })
        station.silent = true
        turn(Duration.ofHours(1))
        assertTrue(cards.isEmpty())
    }

    @Test fun `an answer that got lost is sent again`() {
        turn()
        val one = phones.ask("show", """{"screen":"now"}""")
        turn()
        station.loseReply += "POST /v1/me/device/requests"
        requests.press("req_1", Press.YES)
        turn()
        station.loseReply.clear()
        turn()
        assertEquals("done", one.state)
        assertTrue(cards.isEmpty())
    }

    @Test fun `it looks by itself only for a station that trusts it, whatever the request says`() {
        turn()
        phones.trusted = true
        val one = phones.ask("look") // Made while the phone was trusted, and read after that ended.
        phones.trusted = false
        repeat(2) { turn() }
        assertEquals("taken", one.state)
        assertEquals(1, cards.size)
    }
}
