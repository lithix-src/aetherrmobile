package aetherrf.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the phone is, for the map on its own screen. It is asked only between start and stop, and nothing of it is sent. */
interface Whereabouts {
    fun start()
    fun stop()
    fun now(): Own
}

/** At, not known yet, and could not look are different answers. */
sealed interface Own {
    class At(val fix: Fix) : Own // Not a data class, so that its words never have the place.
    data object Looking : Own
    data class Not(val why: WhyNot) : Own
}

/** Where the station is, in its own words. */
sealed interface StationPlace {
    /** accuracyM has what was rounded away. */
    data class At(val latitude: Double, val longitude: Double, val accuracyM: Double) : StationPlace

    /** Nobody told the station, or it was moved since. */
    data object Unknown : StationPlace

    /** The station is from before it could say. */
    data object NotSaid : StationPlace
}

/** The straight line from this phone to the station. direction is null if both are too near each other to know it. */
class Way private constructor(val metres: Double, val atMost: Double, val direction: String?) {
    companion object {
        private const val EARTH_M = 6_371_008.8
        private val DIRECTIONS = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

        fun between(phone: Fix, station: StationPlace.At): Way {
            val (from, to) = phone.latitude * PI / 180 to station.latitude * PI / 180
            val turn = (station.longitude - phone.longitude) * PI / 180
            val part = sin((to - from) / 2).pow(2) + cos(from) * cos(to) * sin(turn / 2).pow(2)
            val metres = 2 * EARTH_M * asin(min(1.0, sqrt(part)))
            val unsure = phone.accuracyM + station.accuracyM
            val bearing = atan2(sin(turn) * cos(to), cos(from) * sin(to) - sin(from) * cos(to) * cos(turn)) * 180 / PI
            return Way(metres, metres + unsure, DIRECTIONS[Math.floorMod((bearing / 45).roundToInt(), 8)].takeIf { metres > unsure })
        }
    }
}

@Serializable private data class Said(val known: Boolean, val place: SaidPlace? = null)
@Serializable private data class SaidPlace(val latitude: Double, val longitude: Double, val accuracy_m: Double)

suspend fun StationClient.ownPlace(): StationPlace {
    val said = newer { json.decode<Said>(get("/v1/station/place")) } ?: return StationPlace.NotSaid
    return said.place?.takeIf { said.known && somewhere(it.latitude, it.longitude) }?.let { StationPlace.At(it.latitude, it.longitude, it.accuracy_m) } ?: StationPlace.Unknown
}
