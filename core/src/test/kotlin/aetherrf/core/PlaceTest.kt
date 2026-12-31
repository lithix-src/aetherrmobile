package aetherrf.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceTest {
    @Test fun `a place is moved to the middle of its square`() {
        assertEquals(Place(51.48, 0.0, 812), Place.of(51.4779, -0.0015, 12.0))
        assertEquals("0.0", Place.of(-0.001, -0.004, 5.0)!!.latitude.toString())
    }

    @Test fun `a place never has more than two decimals`() {
        val random = Random(1)
        repeat(20_000) {
            val place = Place.of(random.nextDouble(-90.0, 90.0), random.nextDouble(-180.0, 180.0), 10.0)!!
            for (v in listOf(place.latitude, place.longitude)) assertTrue(v.toString().substringAfter('.').length <= 2, "$v")
        }
    }

    @Test fun `a vague place is none`() {
        assertNull(Place.of(51.4779, 0.0, 2_001.0))
        assertNull(Place.of(Double.NaN, 0.0, 10.0))
    }
}
