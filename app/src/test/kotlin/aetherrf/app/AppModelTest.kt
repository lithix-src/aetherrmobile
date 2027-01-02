package aetherrf.app

import aetherrf.core.Ended
import aetherrf.core.Nearby
import aetherrf.core.Network
import aetherrf.core.Sense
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

@RunWith(RobolectricTestRunner::class)
class AppModelTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var it: Setup
    private val shown get() = it.model.shown.value

    @Before fun start() { it = Setup(folder.root) }
    @After fun close() = it.close()

    @Test fun `joining ends the owner's login and measures nothing`() {
        it.joined(takePart = false)
        assertFalse(it.station.owner.active)
        assertEquals(0, it.senses.looks)
        assertFalse(it.sensing)
        assertTrue(it.station.sources.isEmpty())
    }

    @Test fun `any other text is no station`() {
        it.model.scanned("https://example.com/")
        assertNotNull((shown.stage as Stage.Scan).problem)
        assertTrue(it.station.requests.isEmpty())
    }

    @Test fun `asking whether the station is there sends no login`() {
        it.model.scanned(it.link)
        it.until("it answers") { (shown.stage as? Stage.Confirm)?.ready == true }
        assertEquals(listOf("GET /v1/health"), it.station.requests)
    }

    @Test fun `it reports while it is in sight, and pauses when it is not`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        assertTrue(it.sensing)
        it.model.inSight(false)
        assertFalse(it.sensing)
        val before = it.senses.looks
        it.pass(Duration.ofMinutes(10))
        assertEquals(before, it.senses.looks)
        it.model.inSight(true)
        it.until("another report") { it.source.reports.size == 2 }
    }

    @Test fun `off stops the sensors at once and sends nothing more`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.model.takePart(false)
        assertFalse(it.sensing)
        assertFalse(shown.phone.on)
        val looks = it.senses.looks
        it.pass(Duration.ofMinutes(30))
        assertEquals(looks, it.senses.looks)
        assertEquals(1, it.source.reports.size)
    }

    @Test fun `it remembers the login and the switch, and not the place`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        val again = it.open().shown.value
        assertEquals(Stage.Home, again.stage)
        assertEquals("station.example.ts.net", again.host)
        assertTrue(it.store.read()!!.takesPart)
        assertNull(again.phone.place)
    }

    @Test fun `reports of a time without a network arrive when there is one again`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.senses.network = Network.None
        it.pass(Duration.ofSeconds(10))
        it.until("it waits") { shown.phone.waiting == 1 }
        it.senses.network = Network.Has(aetherrf.core.Via.CELLULAR, null)
        it.pass(Duration.ofSeconds(10))
        it.until("it was sent") { shown.phone.waiting == 0 && it.source.reports.size == 3 }
    }

    @Test fun `deleting leaves nothing at the station and turns the phone off`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.model.deleteReports()
        it.until("it is gone") { it.station.sources.isEmpty() && shown.said != null }
        assertFalse(shown.phone.on)
        assertNull(shown.phone.lastSent)
    }

    @Test fun `deleting without an answer says that nothing was deleted`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.station.silent = true
        it.model.deleteReports()
        it.until("it says so") { shown.said?.contains("nothing was deleted") == true }
    }

    @Test fun `the switch goes off when the station removed the phone, and says why`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.station.sources.clear()
        it.pass(Duration.ofMinutes(6))
        it.until("it ended") { shown.phone.ended == Ended.REMOVED }
        it.until("it rests") { !it.sensing }
        assertFalse(it.store.read()!!.takesPart)
        it.model.takePart(true)
        it.until("it takes part again") { it.station.sources.size == 1 && it.source.reports.isNotEmpty() }
    }

    @Test fun `the station is read again, and an old look says that it is old`() {
        it.joined(takePart = false)
        it.until("the station was read") { shown.reach == Reach.ONLINE }
        it.station.silent = true
        it.pass(Duration.ofMinutes(1))
        it.until("it is silent") { shown.reach == Reach.SILENT }
        assertNotNull(shown.station)
        it.station.silent = false
        it.pass(Duration.ofSeconds(10))
        it.until("it is back") { shown.reach == Reach.ONLINE }
    }

    @Test fun `a sense that is switched off stays off, also after a new start`() {
        it.joined(takePart = true)
        it.until("a report") { shown.phone.sentAt != null }
        it.model.switchSense(Sense.WIFI, false)
        assertEquals(setOf(Sense.WIFI), shown.off)
        assertNull(shown.phone.nearby[Nearby.WIFI])
        val looks = it.senses.nearbyLooks[Nearby.WIFI]
        it.pass(Duration.ofMinutes(6))
        it.until("another report") { it.source.reports.size >= 2 }
        assertEquals(looks, it.senses.nearbyLooks[Nearby.WIFI])
        assertFalse("wifi" in it.source.reports.last().toString())
        assertEquals(setOf(Sense.WIFI), it.open().shown.value.off)
        it.model.switchSense(Sense.WIFI, true)
        // The last round may still wait for the station, so time passes until the next one.
        it.until("it looks again", { it.pass(Duration.ofSeconds(1)) }) { shown.phone.nearby[Nearby.WIFI] != null }
    }

    @Test fun `a sense can be switched off while the phone does not take part`() {
        it.joined(takePart = false)
        it.model.switchSense(Sense.MAGNETIC, false)
        it.model.takePart(true)
        it.until("a report") { shown.phone.sentAt != null }
        assertEquals(0, it.senses.fieldLooks)
    }

    @Test fun `disconnecting forgets the login`() {
        it.joined(takePart = true)
        it.model.disconnect()
        it.until("the station ended it") { it.store.read() == null }
        assertTrue(shown.stage is Stage.Scan)
        assertFalse(it.sensing)
        assertEquals("", shown.host)
    }

    @Test fun `an owner's login that stays is shown until it ended`() {
        it.station.refuse["POST /v1/admin/clients/cli_owner/revoke"] = aetherrf.core.SimulatedStation.Refusal(503, "shutting_down")
        it.joined(takePart = false)
        assertEquals(it.station.owner.name, shown.ownerStays)
        it.station.refuse.clear()
        it.model.endOwner()
        it.until("it ended") { shown.ownerStays == null }
        assertFalse(it.station.owner.active)
    }

    @Test fun `it still says so after the app was closed, without having kept that login`() {
        it.station.refuse["POST /v1/admin/clients/cli_owner/revoke"] = aetherrf.core.SimulatedStation.Refusal(503, "shutting_down")
        it.joined(takePart = false)
        assertTrue(shown.ownerHere)
        assertFalse(it.station.owner.secret in kotlinx.serialization.json.Json.encodeToString(it.store.read()!!))
        it.end()
        val again = it.open()
        assertEquals(it.station.owner.name, again.shown.value.ownerStays)
        assertFalse(again.shown.value.ownerHere)
        again.endOwner() // The person ended it at the station.
        assertNull(again.shown.value.ownerStays)
        assertNull(it.open().shown.value.ownerStays)
    }
}
