package aetherrf.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale

/** An aircraft or a ship, where it last said that it is. It has no address and no number: only what it calls itself. */
data class Sender(val ship: Boolean, val name: String, val latitude: Double, val longitude: Double, val at: Instant, val course: Double?, val detail: String)

/** How the station listened in the time of the map. */
data class Listened(val heard: Int, val withPosition: Int)

/** A square of about 1 km from which this phone reported. */
data class Square(val latitude: Double, val longitude: Double, val size: Double, val network: Boolean, val delayMs: Int?, val via: Via?, val at: Instant)

data class MapView(
    val now: Instant,
    val senders: List<Sender>,
    /** null if nobody listened for them, which is not none. */
    val aircraft: Listened?,
    val ships: Listened?,
    val squares: List<Square>,
    val station: StationPlace,
)

/** Reads what the station knows of places. It never uses the station's receiver, and shows no other phone. */
class MapReader(private val station: StationClient, private val sourceId: String) {
    suspend fun read(): MapView = coroutineScope {
        val positions = async { json.decode<Positions>(station.get("/v1/positions")) }
        val mesh = async { newer { json.decode<Mesh>(station.get("/v1/mesh?hours=168")) } }
        val own = async { station.ownPlace() }
        val at = positions.await()
        MapView(Instant.parse(at.to), at.positions.mapNotNull(::sender), at.looked.aircraft.said(), at.looked.ships.said(), mesh.await()?.places.orEmpty().mapNotNull(::square), own.await())
    }

    private fun sender(one: Position): Sender? {
        val who = one.aircraft ?: one.ship ?: return null
        val ship = one.ship != null
        return Sender(ship, who.callsign?.takeIf { !ship } ?: who.name ?: if (ship) "A ship" else "An aircraft", who.latitude ?: return null, who.longitude ?: return null,
            Instant.parse(who.position_at ?: return null), if (ship) who.course_deg else who.track_deg, if (ship) speed(who) else height(who))
    }

    private fun speed(who: Who) = who.speed_kt?.let { "${Math.round(it)} kt" } ?: ""
    private fun height(who: Who) = when {
        who.on_ground == true -> "on the ground"
        who.altitude_ft == null -> ""
        else -> String.format(Locale.ROOT, "%,d ft", who.altitude_ft) + when {
            (who.vertical_rate_fpm ?: 0) > LEVEL -> ", climbing"
            (who.vertical_rate_fpm ?: 0) < -LEVEL -> ", descending"
            else -> ""
        }
    }

    private fun square(one: APlace): Square? {
        val own = one.findings.filter { it.source_id == sourceId && it.finding.kind == "connection" && it.finding.state != Finding.NOT_LOOKED }.maxByOrNull { Instant.parse(it.found_at) } ?: return null
        return Square(one.latitude, one.longitude, one.size_deg, own.finding.state == "found", own.finding.delay_ms, own.finding.via?.let { v -> Via.entries.firstOrNull { it.name.equals(v, true) } }, Instant.parse(own.found_at))
    }

    @Serializable private data class Positions(val to: String, val positions: List<Position>, val looked: Looked)
    @Serializable private data class Looked(val aircraft: HowMany, val ships: HowMany)
    @Serializable private data class HowMany(val records: Int, val senders: Int, val with_position: Int) { fun said() = if (records == 0) null else Listened(senders, with_position) }
    @Serializable private data class Position(val aircraft: Who? = null, val ship: Who? = null)
    @Serializable private data class Who(
        val callsign: String? = null, val name: String? = null, val latitude: Double? = null, val longitude: Double? = null, val position_at: String? = null,
        val altitude_ft: Int? = null, val vertical_rate_fpm: Int? = null, val on_ground: Boolean? = null, val track_deg: Double? = null, val course_deg: Double? = null, val speed_kt: Double? = null,
    )
    @Serializable private data class Mesh(val places: List<APlace> = emptyList())
    @Serializable private data class APlace(val latitude: Double, val longitude: Double, val size_deg: Double, val findings: List<Kept>)
    @Serializable private data class Kept(val source_id: String, val found_at: String, val finding: Found)
    @Serializable private data class Found(val kind: String, val state: String, val delay_ms: Int? = null, val via: String? = null)

    private companion object { const val LEVEL = 200 }
}
