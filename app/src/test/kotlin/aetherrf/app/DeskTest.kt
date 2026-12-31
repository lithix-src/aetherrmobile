package aetherrf.app

import aetherrf.core.Broadcast
import aetherrf.core.Joiner
import aetherrf.core.Medium
import aetherrf.core.PageAction
import aetherrf.core.Phase
import aetherrf.core.Rights
import aetherrf.core.SimulatedRadio
import aetherrf.core.SimulatedShows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration

/** What someone does at the station from the phone, without the screens. */
@RunWith(RobolectricTestRunner::class)
class DeskTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var it: Setup
    @Before fun start() { it = Setup(folder.root) }
    @After fun close() = it.close()
    private val shown get() = it.desk.state.value
    private val air get() = it.desk.tuner.state.value
    private val fm = Broadcast(Medium.LISTEN, 98_500_000, "98.5 MHz")

    private fun ready() { it.joined(takePart = false); it.until("the rights") { shown.rights.refresh } }

    @Test fun `a phone that joined before only looks, until it joins again`() {
        it.joinedBefore()
        val old = it.open()
        old.inSight(true)
        it.until("it was read") { old.shown.value.reach == Reach.ONLINE }
        it.until("the rights were read") { old.desk.value!!.state.value.known }
        assertEquals(Rights(), old.desk.value!!.state.value.rights)
        old.desk.value!!.listen(fm)
        old.refresh()
        assertTrue(it.station.controls.jobs.isEmpty() && it.station.requests.none { r -> r == "POST /v1/refresh" })
        old.inSight(false)
    }

    @Test fun `a refresh is followed until it is done`() {
        ready()
        it.model.refresh()
        it.until("the round") { it.model.shown.value.station?.here?.round?.goesOn == true }
        it.station.controls.round = it.station.controls.round(7)
        it.until("its progress", { it.pass(Duration.ofSeconds(1)) }) { it.model.shown.value.station?.here?.round?.done == 7 }
        it.station.controls.round = it.station.controls.round(9, "done")
        it.until("its end", { it.pass(Duration.ofSeconds(1)) }) { it.model.shown.value.station?.here?.round?.state == "done" }
    }

    @Test fun `a refresh that the station refuses says why`() {
        ready()
        it.station.refuse["POST /v1/refresh"] = aetherrf.core.SimulatedStation.Refusal(403, "forbidden")
        it.model.refresh()
        it.until("a problem") { shown.problem != null }
    }

    @Test fun `leaving the app ends listening, and gives the radio back`() {
        ready()
        it.desk.listen(fm)
        it.until("sound") { air?.phase == Phase.PLAYING && it.player.sound > 0 }
        it.model.inSight(false)
        it.until("the end") { it.station.controls.jobs.single().state == "cancelled" }
        assertNull(air)
    }

    @Test fun `what the agent wants to play is played, and its volume can be changed by words`() {
        ready()
        it.desk.carryOut(PageAction("listen", "Listen to 94.9 MHz", starts = true, player = "audio", frequency_hz = 94_900_000))
        it.until("sound") { air?.phase == Phase.PLAYING }
        assertEquals(94_900_000L, it.station.controls.jobs.single().hz)
        it.desk.carryOut(PageAction("control", "Quieter", starts = true, control = "volume", volume = 30))
        assertEquals(0.3f, it.player.volume)
        it.desk.carryOut(PageAction("control", "Pause", starts = true, control = "pause"))
        assertTrue(it.player.paused)
        it.desk.carryOut(PageAction("stop", "Stop", starts = true))
        it.until("the end") { it.station.controls.jobs.single().state == "cancelled" }
    }

    @Test fun `what only the station's page can do is said, and not done`() {
        ready()
        it.desk.carryOut(PageAction("go_live", "Watch the band live", starts = true))
        assertTrue("station’s page" in shown.problem!!)
        assertTrue(it.station.controls.jobs.isEmpty())
    }

    @Test fun `a broadcast becomes quiet while someone talks`() {
        ready()
        it.desk.listen(fm)
        it.until("sound") { air?.phase == Phase.PLAYING }
        it.desk.asker.talk()
        it.until("it is quiet") { it.player.volume < 0.3f }
        it.desk.asker.quiet()
        it.until("it is as before") { it.player.volume == 1f }
    }

    @Test fun `the map has only what this phone reported`() {
        ready()
        val mine = it.store.read()!!.sourceId
        it.station.radio = SimulatedRadio(shows = SimulatedShows(places = listOf(Triple(51.48, 0.0, false)), sourceId = mine))
        it.desk.readMap()
        it.until("the map") { shown.map != null }
        assertEquals(listOf(51.48), shown.map!!.squares.map { s -> s.latitude })
    }

    @Test fun `the map is drawn from the station's own files, each asked for once`() {
        ready()
        repeat(3) { _ -> it.desk.wantTiles(emptyList()) }
        it.until("the world") { "world" in it.desk.tiles.value }
        repeat(3) { _ -> it.desk.wantTiles(emptyList()) }
        assertEquals(1, it.station.requests.count { r -> r == "GET /assets/map/world.json" })
    }

    @Test fun `disconnecting ends what plays, and nothing of it stays`() {
        ready()
        it.desk.listen(fm)
        it.until("sound") { air?.phase == Phase.PLAYING }
        it.model.disconnect()
        it.until("the end") { it.station.controls.jobs.single().state == "cancelled" }
        assertNull(it.model.desk.value)
    }

    @Test fun `the login has the rights, and no right to manage`() {
        ready()
        assertEquals(Joiner.WANTED, it.station.logins.last().scopes)
        assertFalse("manage" in it.station.logins.last().scopes)
        assertTrue(shown.voice)
    }
}
