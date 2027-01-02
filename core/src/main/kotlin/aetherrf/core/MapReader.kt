package aetherrf.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale

/** An aircraft, a ship, or what else speaks on the ships' channels, where it last said that it is. It has no address and no number: only what it calls itself. */
data class Sender(val kind: Kind, val name: String, val latitude: Double, val longitude: Double, val at: Instant, val course: Double?, val detail: String) {
    /** nameless is for one that did not say its name. word is what the name alone does not tell. */
    enum class Kind(val said: String, val nameless: String, val word: String? = null) {
        AIRCRAFT("", "An aircraft"), SHIP("", "A ship"), MARK("aid_to_navigation", "A buoy or beacon", "Buoy or beacon"), LAND("base_station", "A station on land", "Station on land"),
        RESCUE("rescue_aircraft", "A rescue aircraft", "Rescue aircraft"), BEACON("emergency_device", "A distress beacon", "Distress beacon, or a test of one"),
    }
}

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

/** Whether this is a place on the Earth, so that it can be drawn. */
internal fun somewhere(latitude: Double?, longitude: Double?) = latitude != null && longitude != null && latitude in -90.0..90.0 && longitude in -180.0..180.0

/** Reads what the station knows of places. It never uses the station's receiver, and shows no other phone. */
class MapReader(private val station: StationClient, private val sourceId: String) {
    suspend fun read(): MapView = coroutineScope {
        val positions = async { json.decode<Positions>(station.get("/v1/positions")) }
        val mesh = async { newer { json.decode<Mesh>(station.get("/v1/mesh?hours=168")) } }
        val own = async { station.ownPlace() }
        val at = positions.await()
        MapView(at.to, at.positions.mapNotNull(::sender), at.looked.aircraft.said(), at.looked.ships.said(), mesh.await()?.places.orEmpty().mapNotNull(::square), own.await())
    }

    private fun sender(one: Position): Sender? {
        val who = one.aircraft ?: one.ship ?: return null
        if (!somewhere(who.latitude, who.longitude)) return null
        val kind = if (one.ship == null) Sender.Kind.AIRCRAFT else Sender.Kind.entries.firstOrNull { it.said == who.kind } ?: Sender.Kind.SHIP
        val aircraft = kind == Sender.Kind.AIRCRAFT
        val detail = if (aircraft) height(who) else listOfNotNull(kind.word, speed(who), "only on charts".takeIf { who.virtual }).joinToString(", ")
        return Sender(kind, who.callsign?.takeIf { aircraft } ?: who.name ?: kind.nameless, who.latitude ?: return null, who.longitude ?: return null,
            who.position_at ?: return null, if (aircraft) who.track_deg else who.course_deg, detail)
    }

    private fun speed(who: Who) = who.speed_kt?.let { "${Math.round(it)} kt" }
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
        if (!somewhere(one.latitude, one.longitude)) return null
        val own = one.findings.filter { it.source_id == sourceId && it.finding.kind == "connection" && it.finding.state != Finding.NOT_LOOKED }.maxByOrNull { it.found_at } ?: return null
        return Square(one.latitude, one.longitude, one.size_deg, own.finding.state == "found", own.finding.delay_ms, own.finding.via?.let { v -> Via.entries.firstOrNull { it.name.equals(v, true) } }, own.found_at)
    }

    @Serializable private data class Positions(val to: Moment, val positions: List<Position>, val looked: Looked)
    @Serializable private data class Looked(val aircraft: HowMany, val ships: HowMany)
    @Serializable private data class HowMany(val records: Int, val senders: Int, val with_position: Int) { fun said() = if (records == 0) null else Listened(senders, with_position) }
    @Serializable private data class Position(val aircraft: Who? = null, val ship: Who? = null)
    @Serializable private data class Who(
        val kind: String? = null, val virtual: Boolean = false,
        val callsign: String? = null, val name: String? = null, val latitude: Double? = null, val longitude: Double? = null, val position_at: Moment? = null,
        val altitude_ft: Int? = null, val vertical_rate_fpm: Int? = null, val on_ground: Boolean? = null, val track_deg: Double? = null, val course_deg: Double? = null, val speed_kt: Double? = null,
    )
    @Serializable private data class Mesh(val places: List<APlace> = emptyList())
    @Serializable private data class APlace(val latitude: Double, val longitude: Double, val size_deg: Double, val findings: List<Kept>)
    @Serializable private data class Kept(val source_id: String, val found_at: Moment, val finding: Found)
    @Serializable private data class Found(val kind: String, val state: String, val delay_ms: Int? = null, val via: String? = null)

    private companion object { const val LEVEL = 200 }
}
