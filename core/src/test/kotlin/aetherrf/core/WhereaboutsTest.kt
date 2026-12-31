package aetherrf.core

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class WhereaboutsTest {
    private fun fix(latitude: Double, longitude: Double, accuracyM: Double = 12.0) = Fix(latitude, longitude, accuracyM, Instant.EPOCH)
    private fun way(from: Fix, latitude: Double, longitude: Double, accuracyM: Double = 50.0) = Way.between(from, StationPlace.At(latitude, longitude, accuracyM))
    private val greenwich = fix(51.4779, -0.0015)

    @Test fun `it says how far the station is, in a straight line`() {
        assertEquals(111_195.0, way(fix(0.0, 0.0), 1.0, 0.0).metres, 1.0)
        assertEquals(107_000.0, way(greenwich, 51.13, 1.31).metres, 10_000.0) // Dover.
        assertEquals(0.0, way(greenwich, 51.4779, -0.0015).metres, 0.01)
    }

    @Test fun `the direction is the one from the phone to the station`() {
        val all = listOf(1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0, -1.0 to 1.0, -1.0 to 0.0, -1.0 to -1.0, 0.0 to -1.0, 1.0 to -1.0).map { (lat, lon) -> way(fix(0.0, 0.0), lat, lon).direction }
        assertEquals(listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"), all)
        assertEquals("north", way(fix(0.0, 0.0), 1.0, -0.01).direction) // Just west of north is not another direction.
    }

    @Test fun `it goes the short way across the date line`() {
        val across = way(fix(0.0, 179.5), 0.0, -179.5)
        assertEquals(111_195.0, across.metres, 1.0)
        assertEquals("east", across.direction)
    }

    @Test fun `nearer than both places are exact there is no direction`() {
        val near = way(greenwich, 51.4829, -0.0015, accuracyM = 800.0) // 556 m to the north, and 812 m unsure.
        assertNull(near.direction)
        assertEquals(1_368.0, near.atMost, 1.0)
        assertEquals("north", way(greenwich, 51.4829, -0.0015, accuracyM = 50.0).direction)
    }

    /** The exact place of the phone stays out of every text, so that no log can get it by accident. */
    @Test fun `where the phone is has no words`() = assertFalse(Own.At(greenwich).toString().contains("51.47"))
}
