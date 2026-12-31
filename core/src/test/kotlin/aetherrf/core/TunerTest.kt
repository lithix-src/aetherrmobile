package aetherrf.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TunerTest {
    private val station = SimulatedStation()
    private val login = SimulatedStation.Login("cli_app", "phone-app", "rfc_app", "standalone", Joiner.WANTED, profiles = listOf("finder", "listen", "watch"))
        .also { station.logins += it; station.controls.recipes["listen"] = "broadcast_audio"; station.controls.recipes["watch"] = "broadcast_tv" }
    private val player = MadeUpPlayer()
    private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }.asCoroutineDispatcher())
    private val tuner = Tuner(StationClient(station.url, login.secret, timeoutMs = 700), player, scope, againMs = 30, patienceMs = 600)
    private val rights = Rights(refresh = true, scan = true, cancel = true, listen = "listen", watch = "watch", ask = true)
    private val fm = Broadcast(Medium.LISTEN, 98_500_000, "98.5 MHz")
    private val tv = Broadcast(Medium.WATCH, 539_000_000, "Channel 25")
    private val jobs get() = station.controls.jobs
    private val air get() = tuner.state.value

    @AfterTest fun close() { scope.cancel(); station.close() }

    private fun until(what: String, so: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (!so()) { check(System.nanoTime() < end) { "waited in vain for: $what, at $air" }; Thread.sleep(5) }
    }

    @Test fun `listening plays the sound, and says what the station is called`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 && air?.status?.station_text != null }
        assertEquals(Phase.PLAYING, air!!.phase)
        assertEquals(32_000, player.rate)
        assertEquals("MADE-UP", air!!.status!!.station_text!!.name)
        assertEquals("A song" to "An artist", air!!.status!!.station_text!!.texts.last().let { it.title to it.artist })
    }

    @Test fun `stopping keeps nothing, and gives the radio back`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        tuner.stop()
        until("the end") { jobs.single().state == "cancelled" }
        assertNull(air)
        assertTrue(player.stopped)
    }

    @Test fun `what was recorded is kept`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        tuner.record(true)
        until("the recording") { air?.status?.recording == true && air!!.status!!.recorded_seconds > 0 }
        tuner.stop()
        until("the end") { jobs.single().state == "succeeded" }
        assertEquals("live_finished", jobs.single().reason)
    }

    @Test fun `another station ends the first one`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        tuner.start(tv, rights)
        until("the picture") { player.pieces > 1 }
        assertEquals(listOf("cancelled", "running"), jobs.map { it.state })
        assertEquals(tv, air!!.broadcast)
        assertEquals("video/mp4", player.type)
        assertEquals(listOf("9.1", "9.2", "9.3"), air!!.status!!.television!!.programs.map { it.channel })
    }

    @Test fun `it waits for its turn and says so`() {
        station.controls.busy = true
        tuner.start(fm, rights)
        until("it waits") { jobs.size == 1 && air?.phase == Phase.WAITING }
        assertEquals(0, player.sound)
        station.controls.busy = false
        until("sound") { air?.phase == Phase.PLAYING }
        assertEquals(1, jobs.size)
    }

    @Test fun `stopping while it waits takes the request back`() {
        station.controls.busy = true
        tuner.start(fm, rights)
        until("it waits") { jobs.size == 1 }
        tuner.stop()
        until("it is taken back") { jobs.single().state == "cancelled" }
    }

    @Test fun `a refusal says why`() {
        station.controls.decline = "emergency_stop"
        tuner.start(fm, rights)
        until("the end") { air?.phase == Phase.ENDED }
        assertTrue("owner" in air!!.problem!!, air!!.problem)
        assertTrue(player.stopped)
    }

    @Test fun `a session that the station ends says why`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        station.controls.endAll("live_time_limit")
        until("the end") { air?.phase == Phase.ENDED }
        assertTrue("longest time" in air!!.problem!!)
    }

    @Test fun `a short gap in the network goes on with the same session`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        station.controls.cut = true
        until("the gap") { air?.phase == Phase.WAITING }
        station.controls.cut = false
        val before = player.sound
        until("sound again") { player.sound > before }
        assertEquals(1, jobs.size)
    }

    @Test fun `without the station it gives up after a while, and says so`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        station.controls.cut = true
        station.silent = true
        until("the end") { air?.phase == Phase.ENDED }
        assertTrue("does not answer" in air!!.problem!!)
    }

    @Test fun `a request whose reply was lost starts only once`() {
        station.loseReply += "POST /v1/jobs"
        tuner.start(fm, rights)
        until("the request") { station.requests.count { it == "POST /v1/jobs" } >= 1 }
        station.loseReply.clear()
        until("sound") { player.sound > 0 }
        assertEquals(1, jobs.size)
    }

    @Test fun `a login without the right starts nothing`() {
        tuner.start(tv, rights.copy(watch = null))
        assertNull(air)
        assertTrue(jobs.isEmpty())
    }

    @Test fun `static is not called a station`() {
        station.controls.heard = false
        tuner.start(fm, rights)
        until("a status") { air?.status?.station_heard != null }
        assertFalse(air!!.status!!.station_heard!!)
    }

    @Test fun `pausing makes it silent, and the station goes on`() {
        tuner.start(fm, rights)
        until("sound") { player.sound > 0 }
        tuner.pause(true)
        assertTrue(player.paused && air!!.paused)
        tuner.pause(false)
        assertFalse(player.paused || air!!.paused)
        assertEquals("running", jobs.single().state)
    }

    @Test fun `a video that is joined late begins at zero, for picture and sound alike`() {
        val card = SimulatedControls.card
        val late = Fragments().apply { begin(card[0]) }
        val moved = assertNotNull(late.next(card[2]))
        assertEquals(0.0, Fragments.from(card[0], moved)!!, 0.05)
        val next = assertNotNull(late.next(card[3]))
        assertEquals(Fragments.from(card[0], card[3])!! - Fragments.from(card[0], card[2])!!, Fragments.from(card[0], next)!!, 0.05)
        assertEquals(card[2].size, moved.size)
        // From the start nothing is moved.
        assertContentEquals(card[1], Fragments().apply { begin(card[0]) }.next(card[1]))
    }

    @Test fun `a broken piece is left out`() = assertNull(Fragments().apply { begin(SimulatedControls.card[0]) }.next(byteArrayOf(0, 0, 0, 99, 1)))
}
