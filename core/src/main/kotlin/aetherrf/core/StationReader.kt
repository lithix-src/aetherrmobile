package aetherrf.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

enum class RadioState { OK, UNKNOWN, FAULT, UNAVAILABLE, HELD }

/** type is the station's word for the kind, and probably no more than that: it mostly comes from the frequency. */
data class Signal(val frequencyHz: Long, val aboveNoiseDb: Double, val title: String, val type: String, val at: Instant)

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

/** Who was heard when the station last read messages of a kind. count is null if nobody listened, which is not none. */
data class HeardOf(val title: String, val count: Int?)

/** What the station receives. look is null if nobody looked in the last 24 hours, which is not the same as nothing. */
data class StationView(
    val simulated: Boolean,
    val radio: RadioState,
    val look: Look?,
    /** The time at the station when it answered. Its times are compared with this, and not with the clock of the phone. */
    val now: Instant,
    /** Strongest first. */
    val signals: List<Signal> = emptyList(),
    val signalsTotal: Int = 0,
    val heard: List<HeardOf> = emptyList(),
    /** The rest is null or empty at a station that does not have it yet. */
    val here: Here? = null,
    val channels: List<ChannelKind> = emptyList(),
    val situation: List<Item> = emptyList(),
    /** What other devices reported. null at a station that knows none. */
    val elsewhere: Elsewhere? = null,
)

/** Reads what the station recorded. It never uses the station's receiver. */
class StationReader(private val station: StationClient) {
    suspend fun read(): StationView = coroutineScope {
        val about = async { json.decode<AStation>(station.get("/v1/station")) }
        val found = async { json.decode<ASignals>(station.get("/v1/signals?limit=100")) }
        val here = async { station.here() }
        val channels = async { newer { json.decode<Channels>(station.get("/v1/channels?limit=50")).kinds } }
        val situation = async { newer { json.decode<Situation>(station.get("/v1/situation")).items } }
        val elsewhere = async { station.elsewhere() }
        val at = about.await()
        val all = found.await()
        val signals = all.signals.sortedByDescending { it.above_noise_db }.map { Signal(it.frequency_hz, it.above_noise_db, it.title, it.type, Instant.parse(it.measured_at)) }
        StationView(
            at.mode == "simulation", at.radio(), look(all.looked, signals, Instant.parse(at.now)), Instant.parse(at.now), signals, maxOf(all.signals_total, signals.size),
            all.messages.map { HeardOf(it.title, it.senders.takeIf { _ -> it.at != null }) }, here.await(), channels.await().orEmpty(), situation.await().orEmpty(), elsewhere.await(),
        )
    }

    /**
     * The band in which most stands out. A check of everything is no band, so it counts only if there is nothing else.
     * The signals are the newest of that range, also if a later look at more found them.
     */
    private suspend fun look(looked: List<ALook>, signals: List<Signal>, now: Instant): Look? {
        fun own(one: ALook) = signals.filter { it.frequencyHz in one.from_hz..one.to_hz }
        // looked is newest first, and maxBy takes the first of equals.
        val best = looked.filter { it.to_hz - it.from_hz <= WIDEST_BAND }.ifEmpty { looked }.maxByOrNull { own(it).size } ?: return null
        val curve = try {
            json.decode<AnOutline>(station.get("/v1/observations/${best.observation_id}/spectrum/outline?points=170")).points.map { it?.high_db }
        } catch (e: Refused) {
            if (e.status == 401) throw e
            emptyList() // Retention removes the spectrum before the record.
        }
        val own = own(best)
        return Look(best.band ?: "${best.from_hz / 1_000_000} to ${best.to_hz / 1_000_000} MHz", best.from_hz, best.to_hz, own.size, own.take(3), curve,
            Duration.between(Instant.parse(best.at), now).toMinutes().coerceAtLeast(0))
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
    @Serializable private data class ASignals(val signals: List<ASignal>, val looked: List<ALook>, val messages: List<AMessage> = emptyList(), val signals_total: Int = 0)
    @Serializable private data class ASignal(val frequency_hz: Long, val above_noise_db: Double, val title: String, val type: String, val measured_at: String)
    @Serializable private data class ALook(val observation_id: String, val band: String? = null, val from_hz: Long, val to_hz: Long, val at: String)
    @Serializable private data class AMessage(val title: String, val at: String? = null, val senders: Int? = null)
    @Serializable private data class AnOutline(val points: List<APoint?>)
    @Serializable private data class APoint(val high_db: Double? = null)

    private companion object { const val WIDEST_BAND = 500_000_000L }
}
