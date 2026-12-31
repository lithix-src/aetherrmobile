package aetherrf.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The magnetic field, which stays on the phone, and the switch of each sense. */
class SwitchesTest {
    private val clock = HandClock()
    private val station = SimulatedStation { clock.instant() }
    private val senses = MadeUpSenses(clock)
    private fun part(of: Senses = senses, off: Set<Sense> = emptySet()) =
        Participation(StationClient(station.url, station.owner.secret, timeoutMs = 400), "phone-1", "My phone", of, clock, off)
    private val sent get() = station.reports("phone-1").map { it.toString() }

    @AfterTest fun close() = station.close()
    private fun Participation.after(time: Duration = Duration.ZERO) = runBlocking { clock.pass(time); round() }

    @Test fun `the magnetic field is measured, remembered and never sent`() {
        val part = part()
        part.after()
        senses.field = FieldLook.NotLooked(WhyNot.NO_MAGNETOMETER)
        part.after(Duration.ofMinutes(5))
        assertEquals(listOf<Double?>(48.2, null), part.state.value.fields.map { it.microtesla })
        assertEquals(2, sent.size)
        assertTrue(sent.none { "magnetic" in it || "48.2" in it })
    }

    @Test fun `what is switched off is neither asked for nor reported`() {
        val part = part(off = Sense.entries.toSet())
        part.after()
        assertEquals(0, senses.looks + senses.fieldLooks + senses.nearbyLooks.size)
        assertTrue("connection" in sent.single())
        for (kind in listOf("cellular", "wifi", "bluetooth", "not_looked", "nothing")) assertFalse(kind in sent.single(), kind)
    }

    @Test fun `each switch turns off only its own sense`() {
        val part = part()
        part.after()
        part.switch(setOf(Sense.CELLS, Sense.BLUETOOTH))
        assertNull(part.state.value.cells)
        assertEquals(setOf(Nearby.WIFI), part.state.value.nearby.keys)
        part.after(Duration.ofMinutes(5))
        assertTrue("wifi" in sent.last())
        assertFalse("cellular" in sent.last() || "bluetooth" in sent.last())
        assertNull(part.state.value.history.last().strongestDbm)
        part.switch(emptySet())
        part.after(Duration.ofSeconds(10))
        assertEquals(NearbyLook.Found(9, -62), part.state.value.nearby[Nearby.BLUETOOTH])
    }

    @Test fun `switching off ends a look that is under way`() = runBlocking<Unit> {
        val began = CompletableDeferred<Unit>()
        val slow = object : Senses by senses {
            override suspend fun nearby(kind: Nearby) = if (kind == Nearby.WIFI) senses.nearby(kind) else { began.complete(Unit); awaitCancellation() }
        }
        val part = part(slow)
        val round = launch { part.round() }
        began.await()
        part.switch(setOf(Sense.BLUETOOTH))
        round.join()
        assertTrue("wifi" in sent.single() && "bluetooth" !in sent.single())
    }

    @Test fun `with nothing to say there is no report, until there is`() {
        val part = part(off = Sense.entries.toSet())
        station.silent = true
        part.after()
        assertEquals(0, part.state.value.waiting)
        station.silent = false
        part.after(Duration.ofSeconds(10))
        assertEquals(1, sent.size)
        assertNull(part.state.value.problem)
    }
}
