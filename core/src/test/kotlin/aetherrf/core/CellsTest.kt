package aetherrf.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CellsTest {
    private fun cell(technology: String, dbm: Int?, key: Any, ageMs: Long = 0) = CellReading(technology, dbm, ageMs, key)

    @Test fun `towers are counted by technology, with the strongest`() {
        val look = assertIs<CellLook.Found>(Cells.summarize(MadeUpSenses.FOUR_TOWERS))
        assertEquals(listOf(CellGroup("5g", 1, -103), CellGroup("4g", 3, -91)), look.groups)
        assertEquals(4, look.count)
        assertEquals(-91, look.strongestDbm)
    }

    @Test fun `a tower that two SIM cards see counts once`() {
        val look = assertIs<CellLook.Found>(Cells.summarize(listOf(cell("4g", -95, 1), cell("4g", -91, 1))))
        assertEquals(listOf(CellGroup("4g", 1, -91)), look.groups)
    }

    @Test fun `no towers is an answer, and old values are none`() {
        assertEquals(CellLook.Nothing, Cells.summarize(emptyList()))
        assertEquals(CellLook.NotLooked(WhyNot.TOO_OLD), Cells.summarize(listOf(cell("4g", -91, 1, ageMs = 61_000))))
        assertEquals(1, assertIs<CellLook.Found>(Cells.summarize(listOf(cell("4g", -91, 1, 61_000), cell("4g", -99, 2)))).count)
    }

    @Test fun `a level that the phone does not know is absent, never zero`() {
        val look = assertIs<CellLook.Found>(Cells.summarize(listOf(cell("5g", Int.MAX_VALUE, 1), cell("4g", null, 2), cell("4g", 0, 3))))
        assertEquals(listOf(CellGroup("5g", 1, null), CellGroup("4g", 2, null)), look.groups)
        assertEquals(null, look.strongestDbm)
    }
}
