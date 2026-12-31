package aetherrf.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

/** Where the phone is, exactly. It stays in memory and is never stored, sent or logged, so it has no words of its own. */
class Fix(val latitude: Double, val longitude: Double, val accuracyM: Double, val at: Instant)

/** The middle of a square of 0.01 degrees, about 1 km. Only this leaves the phone. */
@Serializable
data class Place(val latitude: Double, val longitude: Double, @SerialName("accuracy_m") val accuracyM: Int) {
    /** Whether both name the same square, however well each is known. */
    fun sameSquare(other: Place) = latitude == other.latitude && longitude == other.longitude

    companion object {
        private const val VAGUE_M = 2_000.0 // A vaguer place would name the wrong square.
        private const val TO_THE_CORNER_M = 800

        /** The square of a place, or null if the place is too vague. */
        fun of(latitude: Double, longitude: Double, accuracyM: Double): Place? {
            if (!(abs(latitude) <= 90 && abs(longitude) <= 180 && accuracyM in 0.0..VAGUE_M)) return null
            return Place(middle(latitude), middle(longitude), ceil(accuracyM).toInt() + TO_THE_CORNER_M)
        }

        private fun middle(v: Double) = round(v * 100) / 100 + 0.0 // And not minus zero.
    }
}
