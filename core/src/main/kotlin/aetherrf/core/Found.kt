package aetherrf.core

import kotlinx.serialization.Serializable
import java.time.Instant

/** Found, nothing and could not look are three different answers. */
enum class Seen { FOUND, NOTHING, NOT_LOOKED }

/** Another device that says something about a frequency. person: somebody there noticed it, and nothing measured it. */
data class Witness(val source: String, val name: String, val state: Seen, val person: Boolean, val at: Instant)

/** A frequency that other devices reported. station is what the station's own newest look says there. */
data class FoundSignal(val frequencyHz: Long, val title: String, val station: Seen, val witnesses: List<Witness>)

/** What one device counted last. It has no field for a name, an address or a place. */
data class Counted(val kind: String, val technology: String?, val state: String, val count: Int?, val levelDbm: Int?, val at: Instant)
data class Device(val source: String, val name: String, val findings: List<Counted>)

/** What phones and other devices reported to the station in the last 24 hours. */
data class Elsewhere(
    val signals: List<FoundSignal>,
    /** Only what a login may see that may also see places. The places themselves are left out. */
    val devices: List<Device>,
) {
    /** Found, and no broadcast that could be played. */
    val others get() = signals.filter { one -> Dial.near(one.frequencyHz) == null && one.witnesses.any { it.state == Seen.FOUND } }
}

/**
 * A broadcast, and who found it. station is the state in the station's own list, such as here or missed. For one that only
 * others found it is nothing or not_looked.
 */
data class Listed(val channel: Channel, val station: String, val others: List<Witness>) {
    /** Another device found it, and the station does not. A station may have such a one in its own list, as gone or not_checked. */
    val onlyOthers get() = station in ABSENT && others.any { it.state == Seen.FOUND }

    private companion object { val ABSENT = listOf("nothing", "not_looked", "weak", "gone", "not_checked") }
}

/** What can be listened to or watched, of one type: first what the station lists, then what only others found, then what could not be received. */
fun StationView.broadcasts(type: String): List<Listed> {
    val kind = channels.firstOrNull { it.type == type } ?: return emptyList()
    val reported = elsewhere?.signals.orEmpty().mapNotNull { one -> Dial.near(one.frequencyHz)?.takeIf { it.first == type }?.let { it.second to one } }.groupBy({ it.first }, { it.second })
    // Several reports can be about one channel. Of each device only the newest counts.
    fun others(hz: Long, said: List<Witness> = emptyList()) = (said + reported[hz].orEmpty().flatMap { it.witnesses }).sortedByDescending { it.at }.distinctBy { it.source }
    fun listed(one: Channel, state: String) = Listed(one, state, others(Dial.near(one.frequency_hz)?.second ?: one.frequency_hz, one.witnesses()))
    val known = kind.all.mapNotNull { Dial.near(it.frequency_hz)?.second }.toSet()
    val only = reported.keys.filter { hz -> hz !in known && others(hz).any { it.state == Seen.FOUND } }.sorted().map { hz ->
        val looks = reported.getValue(hz).map { it.station }
        Listed(Dial.channel(type, hz), if (looks.any { it != Seen.NOT_LOOKED }) if (Seen.FOUND in looks) "weak" else "nothing" else "not_looked", others(hz))
    }
    return kind.channels.map { listed(it, it.state) } + only + kind.unreadable.map { listed(it, "unreadable") }
}

/** What the station itself says about who else found it. It looks further back than the reports that the app reads. */
private fun Channel.witnesses() = detected_by.mapNotNull { one ->
    if (one.source_id == null || one.found_at == null) null else Witness(one.source_id, one.name, seen(one.state), one.basis == "person", Instant.parse(one.found_at))
}

/** null at a station that knows no other sources. It never uses the station's receiver. */
internal suspend fun StationClient.elsewhere(): Elsewhere? = newer { json.decode<AMesh>(get("/v1/mesh?hours=24")) }?.said()

@Serializable
private data class AMesh(val sources: List<ASource> = emptyList(), val signals: List<ASignal> = emptyList(), val places: List<APlace> = emptyList()) {
    fun said(): Elsewhere {
        val names = sources.associate { it.id to it.name }
        val counts = places.flatMap { it.findings }.filter { it.finding.kind in COUNTED }.groupBy { it.source_id }
        return Elsewhere(
            signals.map { one -> FoundSignal(one.frequency_hz, one.title, seen(one.station.state), one.sources.map { Witness(it.source_id, names[it.source_id] ?: it.source_id, seen(it.state), it.basis == "person", Instant.parse(it.found_at)) }) },
            sources.mapNotNull { source -> counts[source.id]?.let { Device(source.id, source.name, newest(it)) } },
        )
    }

    /** One report has every technology of cell towers. So of each kind only the findings of the newest report count. */
    private fun newest(all: List<Kept>) = COUNTED.flatMap { kind ->
        val these = all.filter { it.finding.kind == kind }.map { Counted(kind, it.finding.technology, it.finding.state, it.finding.count, it.finding.level_dbm?.let(Math::round)?.toInt(), Instant.parse(it.found_at)) }
        val last = these.maxOfOrNull { it.at }
        these.filter { it.at == last }.sortedByDescending { it.technology.orEmpty() }
    }
}
private val COUNTED = listOf("cellular", "wifi", "bluetooth")
private fun seen(state: String) = when (state) { "found" -> Seen.FOUND; "nothing" -> Seen.NOTHING; else -> Seen.NOT_LOOKED }

@Serializable private data class ASource(val id: String, val name: String)
@Serializable private data class ASignal(val frequency_hz: Long, val title: String, val station: AState, val sources: List<ASaid>)
@Serializable private data class AState(val state: String)
@Serializable private data class ASaid(val source_id: String, val state: String, val basis: String, val found_at: String)
@Serializable private data class APlace(val findings: List<Kept>)
@Serializable private data class Kept(val source_id: String, val found_at: String, val finding: AFinding)
@Serializable private data class AFinding(val kind: String, val state: String, val technology: String? = null, val count: Int? = null, val level_dbm: Double? = null)
