package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Who found what: the station, this phone, and other devices that report to it. */
class FoundTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    @AfterTest fun close() = station.close()

    private fun reports(id: String, name: String, vararg findings: String) = runBlocking {
        val login = SimulatedStation.Login("cli_$id", id, "rfc_$id", "standalone", setOf("report"))
        station.logins += login
        val client = StationClient(station.url, login.secret)
        client.takePart(id, name)
        client.post("/v1/mesh/sources/$id/reports", """{"found_at":"${clock.instant()}","place":{"latitude":51.48,"longitude":0,"accuracy_m":800},"findings":[${findings.joinToString(",")}]}""")
    }
    private fun signal(hz: Long, state: String = "found", basis: String = "person") = """{"kind":"signal","state":"$state","basis":"$basis","frequency_hz":$hz}"""
    private fun read(secret: String = station.owner.secret) = runBlocking { StationReader(StationClient(station.url, secret)).read() }
    private fun fm(view: StationView = read()) = view.broadcasts("fm_broadcast").associateBy { it.channel.frequency_hz }

    @Test fun `a station that both found names both`() {
        reports("garden", "Garden receiver", signal(98_500_000, basis = "measured"))
        val one = fm().getValue(98_500_000)
        assertEquals("here", one.station)
        assertEquals(listOf("Garden receiver" to Seen.FOUND), one.others.map { it.name to it.state })
        assertFalse(one.others.single().person)
    }

    @Test fun `what only another device found is in the list too, after what the station found`() {
        reports("tablet", "Tablet", signal(101_100_000), signal(162_550_000), signal(539_000_000))
        val view = read()
        val one = view.broadcasts("fm_broadcast").last()
        assertEquals(101_100_000, one.channel.frequency_hz)
        assertEquals("101.1 MHz", one.channel.title)
        assertEquals("nothing", one.station)
        assertTrue(one.others.single().person)
        // Nobody looked for weather radio at the station. That is not the same as nothing.
        assertEquals("not_looked", view.broadcasts("weather_radio").single().station)
        assertEquals(3, view.broadcasts("tv_broadcast").size)
    }

    @Test fun `a measured line belongs to its channel, and any part of a television channel to that one`() {
        reports("garden", "Garden receiver", signal(98_492_877, basis = "measured"), signal(536_300_000, basis = "measured"))
        val view = read()
        assertEquals(1, view.broadcasts("fm_broadcast").single { it.channel.frequency_hz == 98_500_000L }.others.size)
        assertEquals(1, view.broadcasts("tv_broadcast").single { it.channel.frequency_hz == 539_000_000L }.others.size)
    }

    @Test fun `what does not come in elsewhere is said, and adds nothing to the list`() {
        reports("tablet", "Tablet", signal(98_500_000, "nothing"), signal(101_100_000, "nothing"), signal(92_500_000, "not_looked"))
        val all = fm()
        assertEquals(Seen.NOTHING, all.getValue(98_500_000).others.single().state)
        assertEquals(Seen.NOT_LOOKED, all.getValue(92_500_000).others.single().state)
        assertNull(all[101_100_000])
    }

    @Test fun `what is no broadcast is apart, and cannot be played`() {
        reports("garden", "Garden receiver", signal(433_920_000, basis = "measured"))
        val view = read()
        assertTrue(view.channels.all { kind -> view.broadcasts(kind.type).none { it.channel.frequency_hz == 433_920_000L } })
        assertEquals(433_920_000, view.elsewhere!!.others.single().frequencyHz)
    }

    @Test fun `counts of other devices have their name and no place`() {
        reports("tablet", "Tablet", """{"kind":"wifi","state":"found","basis":"measured","count":7,"level_dbm":-50}""", """{"kind":"cellular","state":"found","basis":"measured","technology":"4g","count":3,"level_dbm":-91}""", """{"kind":"bluetooth","state":"not_looked","basis":"measured"}""")
        val one = read().elsewhere!!.devices.single()
        assertEquals("Tablet", one.name)
        assertEquals(listOf("cellular", "wifi", "bluetooth"), one.findings.map { it.kind })
        assertEquals(listOf(3, 7, null), one.findings.map { it.count })
        assertFalse("51.48" in "$one")
    }

    @Test fun `only the newest count of a device counts`() {
        reports("tablet", "Tablet", """{"kind":"wifi","state":"found","basis":"measured","count":7}""")
        clock.pass(java.time.Duration.ofMinutes(3))
        runBlocking { StationClient(station.url, "rfc_tablet").report("tablet", Report(clock.instant(), listOf(Finding.nearby(Nearby.WIFI, NearbyLook.Nothing)), Place.of(51.6, 0.2, 12.0))) }
        assertEquals("nothing", read().elsewhere!!.devices.single().findings.single().state)
    }

    @Test fun `a login that may not see places still sees who found a station`() {
        reports("tablet", "Tablet", signal(98_500_000), """{"kind":"wifi","state":"found","basis":"measured","count":7}""")
        station.logins += SimulatedStation.Login("cli_view", "view", "rfc_view", "standalone", setOf("observe"))
        val view = read("rfc_view")
        assertEquals(1, fm(view).getValue(98_500_000).others.size)
        assertTrue(view.elsewhere!!.devices.isEmpty())
    }

    @Test fun `the whole list is asked for, and what could not be received comes last`() {
        station.radio = SimulatedRadio(shows = SimulatedShows(moreFm = 20))
        val all = read().broadcasts("fm_broadcast")
        assertEquals(25, all.size)
        assertEquals("unreadable", all.last().station)
        assertTrue(station.queries.any { it == "/v1/channels?limit=50" }, "${station.queries}")
    }

    @Test fun `what the station had to leave out is counted`() {
        station.radio = SimulatedRadio(shows = SimulatedShows(moreFm = 60))
        assertEquals(14, read().channels.first { it.type == Dial.FM }.more)
        assertEquals(0, read().channels.first { it.type == Dial.TELEVISION }.more)
    }

    @Test fun `a station that lists what only others found has it once, as found by them`() {
        reports("tablet", "Tablet", signal(101_100_000))
        val kind = ChannelKind(Dial.FM, "FM radio", "", listOf(Channel(101_100_000, "101.1 MHz", state = "gone"), Channel(92_500_000, "92.5 MHz", state = "gone")))
        val (one, kept) = read().copy(channels = listOf(kind)).broadcasts(Dial.FM)
        assertTrue(one.onlyOthers)
        assertFalse(kept.onlyOthers)
    }

    @Test fun `an older station without other sources still has its list`() {
        station.refuse["GET /v1/mesh"] = SimulatedStation.Refusal(404, "not_found")
        val view = read()
        assertNull(view.elsewhere)
        assertEquals(4, view.broadcasts("fm_broadcast").size)
    }

    @Test fun `a station that says itself who found a broadcast is believed, also about last week`() {
        val list = json.decodeFromString<ChannelKind>("""{"type":"fm_broadcast","title":"FM radio","summary":"","channels":[{"frequency_hz":101100000,"title":"101.1 MHz","state":"not_checked","detected_by":[
            {"by":"station","name":"This station","state":"not_looked"},{"by":"source","source_id":"tablet","name":"Tablet","state":"found","basis":"person","found_at":"2026-12-28T12:00:00Z"}]}]}""")
        val one = read().copy(channels = listOf(list)).broadcasts("fm_broadcast").single()
        assertEquals(listOf(Triple("Tablet", Seen.FOUND, true)), one.others.map { Triple(it.name, it.state, it.person) })
        assertTrue(one.onlyOthers)
    }
}
