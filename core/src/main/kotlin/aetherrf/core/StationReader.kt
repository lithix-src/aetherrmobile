package aetherrf.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

enum class RadioState { OK, UNKNOWN, FAULT, UNAVAILABLE, HELD }

data class Signal(val frequencyHz: Long, val aboveNoiseDb: Double, val title: String)

/** The newest look of the station at one range. */
data class Look(
    val band: String,
    val fromHz: Long,
    val toHz: Long,
    val signals: Int,
    val strongest: List<Signal>,
    /** The highest level of each part of the range, and null where the receiver gave no data. Empty if the spectrum is gone. */
    val curve: List<Double?>,
    val minutesAgo: Long,
)

/** What the station receives. look is null if nobody looked in the last 24 hours, which is not the same as nothing. */
data class StationView(val simulated: Boolean, val radio: RadioState, val look: Look?)

/** Reads what the station recorded. It never uses the station's receiver. */
class StationReader(private val station: StationClient) {
    suspend fun read(): StationView = coroutineScope {
        val about = async { json.decode<AStation>(station.get("/v1/station")) }
        val found = async { json.decode<ASignals>(station.get("/v1/signals?limit=100")) }
        val at = about.await()
        val all = found.await()
        // looked is newest first, and maxBy takes the first of equals.
        val best = all.looked.maxByOrNull { it.signals }
        StationView(at.mode == "simulation", at.radio(), best?.let { look(it, all, Instant.parse(at.now)) })
    }

    private suspend fun look(one: ALook, all: ASignals, now: Instant): Look {
        val own = all.signals.filter { it.observation_id == one.observation_id }.sortedByDescending { it.above_noise_db }
        val curve = try {
            json.decode<AnOutline>(station.get("/v1/observations/${one.observation_id}/spectrum/outline?points=170")).points.map { it?.high_db }
        } catch (e: Refused) {
            if (e.status == 401) throw e
            emptyList() // Retention removes the spectrum before the record.
        }
        return Look(one.band ?: "${one.from_hz / 1_000_000} to ${one.to_hz / 1_000_000} MHz", one.from_hz, one.to_hz, one.signals,
            own.take(3).map { Signal(it.frequency_hz, it.above_noise_db, it.title) }, curve,
            Duration.between(Instant.parse(one.at), now).toMinutes().coerceAtLeast(0))
    }

    @Serializable
    private data class AStation(val mode: String, val now: String, val receiver: AReceiver? = null, val hold: AHold? = null) {
        fun radio() = when {
            hold != null -> RadioState.HELD
            receiver?.state == "ok" -> RadioState.OK
            receiver?.state == "error" -> RadioState.FAULT
            receiver?.state == "unavailable" -> RadioState.UNAVAILABLE
            else -> RadioState.UNKNOWN
        }
    }

    @Serializable private data class AReceiver(val state: String)
    @Serializable private data class AHold(val since: String)
    @Serializable private data class ASignals(val signals: List<ASignal>, val looked: List<ALook>)
    @Serializable private data class ASignal(val frequency_hz: Long, val above_noise_db: Double, val title: String, val observation_id: String)
    @Serializable private data class ALook(val observation_id: String, val band: String? = null, val from_hz: Long, val to_hz: Long, val at: String, val signals: Int)
    @Serializable private data class AnOutline(val points: List<APoint?>)
    @Serializable private data class APoint(val high_db: Double? = null)
}
