package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StationReaderTest {
    private val station = HandClock().let { clock -> SimulatedStation { clock.instant() } }
    @AfterTest fun close() = station.close()
    private fun read(radio: SimulatedRadio) = runBlocking { station.radio = radio; StationReader(StationClient(station.url, station.owner.secret)).read() }

    @Test fun `it shows the look in which most stood out`() {
        val look = assertNotNull(read(SimulatedRadio()).look)
        assertEquals("FM radio", look.band)
        assertEquals(listOf(38.5, 33.5, 32.0), look.strongest.map { it.aboveNoiseDb })
        assertEquals(5, look.minutesAgo)
        assertEquals(170, look.curve.size)
    }

    @Test fun `a hole in the spectrum stays a hole`() = assertNull(read(SimulatedRadio()).look!!.curve[60])

    @Test fun `nobody looked, nothing stood out and a fault are three answers`() {
        assertNull(read(SimulatedRadio(looked = false)).look)
        assertEquals(0, read(SimulatedRadio(signals = emptyList())).look!!.signals)
        assertEquals(RadioState.FAULT, read(SimulatedRadio(state = "error")).radio)
        assertEquals(RadioState.UNAVAILABLE, read(SimulatedRadio(state = "unavailable")).radio)
        assertEquals(RadioState.HELD, read(SimulatedRadio(held = true)).radio)
    }

    @Test fun `a spectrum that retention removed leaves the signals`() {
        val look = assertNotNull(read(SimulatedRadio(spectrumGone = true)).look)
        assertTrue(look.curve.isEmpty())
        assertEquals(3, look.signals)
    }

    @Test fun `made-up data says so`() {
        assertTrue(read(SimulatedRadio()).simulated)
        assertFalse(read(SimulatedRadio(mode = "hackrf")).simulated)
    }

    @Test fun `reading asks only with GET`() {
        read(SimulatedRadio())
        assertTrue(station.requests.all { it.startsWith("GET ") }, "${station.requests}")
    }
}
