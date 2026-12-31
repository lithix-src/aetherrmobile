package aetherrf.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DialTest {
    private val list = listOf(
        ChannelKind("tv_broadcast", "Television", "", listOf(Channel(539_000_000, "Channel 25", 25, "Local news", programs = listOf(Channel.Program(3, "9.1", "MADE-UP"), Channel.Program(4, "9.2"))))),
        ChannelKind("fm_broadcast", "FM radio", "", listOf(Channel(98_500_000, "98.5 MHz", name = "MADE-UP"))),
    )

    private fun plays(text: String, channels: List<ChannelKind> = emptyList()) = assertIs<Dialed.Plays>(Dial.read(text, channels), text).broadcast
    private fun cannot(text: String) = assertIs<Dialed.Cannot>(Dial.read(text, list), text).words

    @Test fun `a frequency is an FM station, a weather channel or a television channel`() {
        assertEquals(Broadcast(Medium.LISTEN, 98_500_000, "98.5 MHz"), plays("98.5"))
        assertEquals(Broadcast(Medium.LISTEN, 162_475_000, "162.475 MHz"), plays("162.475"))
        assertEquals(Broadcast(Medium.WATCH, 539_000_000, "Channel 25"), plays("537.4"))
    }

    @Test fun `it is read as people write it`() {
        for (text in listOf("98.5", " 98,5 ", "98.50 MHz", "FM 98.5", "98.5mhz", "98.500")) assertEquals(98_500_000, plays(text).frequencyHz, text)
        assertEquals(99_000_000, plays("99").frequencyHz)
        for (text in listOf("25", "ch 25", "Channel 25", "TV 25")) assertEquals(539_000_000, plays(text).frequencyHz, text)
    }

    @Test fun `every television channel is at its middle`() {
        val middles = (2..36).associateWith { plays("$it").frequencyHz / 1_000_000 }
        assertEquals(listOf(57L, 69L, 79L, 85L, 177L, 213L, 473L, 605L), listOf(2, 4, 5, 6, 7, 13, 14, 36).map(middles::getValue))
        assertEquals(35, middles.values.toSet().size)
        assertTrue(middles.all { (n, mhz) -> plays("$mhz").let { it.medium == Medium.WATCH && it.title == "Channel $n" } })
    }

    @Test fun `what the list knows gives the name, and a number of a television its program`() {
        assertEquals("MADE-UP", plays("98.5", list).title)
        assertEquals("Local news", plays("25", list).title)
        assertEquals(Broadcast(Medium.WATCH, 539_000_000, "Local news", 4), plays("9.2", list))
        assertEquals(4, plays("9-2", list).program)
        assertTrue("on the air" in cannot("9.7"))
    }

    @Test fun `an end of a band is right`() {
        assertEquals(Medium.LISTEN, plays("87.5").medium)
        assertEquals(Medium.WATCH, plays("87.4").medium)
        assertEquals(107_900_000, plays("107.9").frequencyHz)
        for (text in listOf("108", "162.375", "162.575", "608", "75", "216")) cannot(text)
    }

    @Test fun `what is no broadcast is refused here already, and says what works`() {
        assertTrue("98.5 or 98.6" in cannot("98.55"))
        assertTrue("Try 107.9." in cannot("107.95"))
        assertTrue("seven channels" in cannot("162.41"))
        for (text in listOf("121.5", "433.92", "1090", "1", "156.8")) assertTrue("no public broadcast" in cannot(text), text)
        assertTrue("2 to 36" in cannot("47"))
        assertTrue("2 to 36" in cannot("channel 98"))
        for (text in listOf("news", "9.8.5", "-98.5", "1e2", "99999999999999999999", "98.1234567")) assertTrue("such as 98.5" in cannot(text), text)
    }

    @Test fun `nothing typed is no mistake`() = assertNull(Dial.read("  ", list))
}
