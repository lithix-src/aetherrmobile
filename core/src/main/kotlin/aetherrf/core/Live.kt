package aetherrf.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.util.Base64

enum class Medium { LISTEN, WATCH }

/** Whether a phone can play sound with so many samples each second. Android ends an app that asks it for less or more. */
fun playable(rateHz: Int) = rateHz in 4_000..192_000

@Serializable
data class LiveJob(val id: String, val state: String, val reason: String? = null)

/** One line of a live session. Which fields it has depends on type, and unknown types are ignored. */
@Serializable
data class LiveLine(
    val type: String,
    val data: String? = null,
    val first: Boolean = false,
    val media_type: String? = null,
    val sample_rate_hz: Int? = null,
    val station_heard: Boolean? = null,
    val stereo_pilot: Boolean = false,
    val station_text: StationText? = null,
    val television: Television? = null,
    val recording: Boolean = false,
    val recorded_seconds: Double = 0.0,
    val record_limit_reached: Boolean = false,
    val state: String? = null,
    val reason: String? = null,
    val observation_id: String? = null,
) {
    fun bytes(): ByteArray = try { Base64.getDecoder().decode(data.orEmpty()) } catch (_: IllegalArgumentException) { ByteArray(0) }
    /** Without the data, which can be large. */
    override fun toString() = "LiveLine($type, heard $station_heard, $state $reason)"
}

/** What a broadcast says about itself. Anyone can send any text, so it is shown and never followed. */
@Serializable
data class StationText(val name: String? = null, val program_type: String? = null, val texts: List<Sent> = emptyList()) {
    @Serializable data class Sent(val text: String, val title: String? = null, val artist: String? = null)
}

@Serializable
data class Television(val channel: Int, val received: Boolean, val no_picture: String? = null, val programs: List<Program> = emptyList(), val too_slow: Boolean = false) {
    @Serializable data class Program(val number: Int, val channel: String? = null, val name: String? = null, val shown: Boolean = false, val encrypted: Boolean = false)
}

/** The calls of a live session. */
class Live(private val station: StationClient) {
    suspend fun request(profile: String, hz: Long, program: Int?, key: String): LiveJob =
        json.decode(station.post("/v1/jobs", json.encodeToString(Wanted(profile, WAITS, true, Tune(hz, program))), key))

    suspend fun job(id: String): LiveJob = json.decode(station.get("/v1/jobs/$id"))
    fun watch(id: String): Flow<LiveLine> = station.lines("/v1/jobs/$id/live").filter { it.isNotBlank() }.map { json.decode<LiveLine>(it) }.flowOn(Dispatchers.IO)
    suspend fun record(id: String, on: Boolean) { station.put("/v1/jobs/$id/recording", """{"on":$on}""") }

    /** Ends it and keeps what was measured. */
    suspend fun finish(id: String) { station.post("/v1/jobs/$id/finish") }
    /** Ends it and keeps nothing. */
    suspend fun cancel(id: String) { station.post("/v1/jobs/$id/cancel") }

    @Serializable private data class Wanted(val profile_id: String, val start_within_seconds: Int, val live: Boolean, val tune: Tune)
    @Serializable private data class Tune(val frequency_hz: Long, val program: Int? = null)
    private companion object { const val WAITS = 60 }
}
