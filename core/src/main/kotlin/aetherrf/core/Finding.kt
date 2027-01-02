package aetherrf.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DateTimeException
import java.time.Instant

/** How a phone reaches the station. */
@Serializable
enum class Via {
    @SerialName("cellular") CELLULAR,
    @SerialName("wifi") WIFI,
    @SerialName("wired") WIRED,
    @SerialName("other") OTHER,
}

/** One thing that the phone found, or did not. It has no field for a name or an address, on purpose. */
@Serializable
data class Finding(
    val kind: String,
    val state: String,
    val basis: String,
    val via: Via? = null,
    @SerialName("delay_ms") val delayMs: Long? = null,
    @SerialName("speed_kbps") val speedKbps: Long? = null,
    val technology: String? = null,
    val count: Int? = null,
    @SerialName("level_dbm") val levelDbm: Int? = null,
    @SerialName("frequency_hz") val frequencyHz: Long? = null,
) {
    companion object {
        fun connection(via: Via, delayMs: Long, speedKbps: Long?) =
            Finding("connection", FOUND, MEASURED, via = via, delayMs = delayMs.coerceIn(0, 60_000), speedKbps = speedKbps?.coerceIn(0, 100_000_000))

        /** The phone itself says that it has no network. */
        fun noNetwork() = Finding("connection", NOTHING, "device")
        fun cells(technology: String, count: Int, levelDbm: Int?) = Finding("cellular", FOUND, MEASURED, technology = technology, count = count, levelDbm = levelDbm)
        fun noCells(technology: String? = null) = Finding("cellular", NOTHING, MEASURED, technology = technology)
        fun notLooked() = Finding("cellular", NOT_LOOKED, "device")

        /** What a person says about a broadcast where they are. The phone itself has no receiver for it. */
        fun signal(frequencyHz: Long, comesIn: Boolean) = Finding("signal", if (comesIn) FOUND else NOTHING, "person", frequencyHz = frequencyHz)

        fun nearby(kind: Nearby, look: NearbyLook) = when (look) {
            is NearbyLook.Found -> Finding(kind.kind, FOUND, MEASURED, count = look.count, levelDbm = look.strongestDbm)
            NearbyLook.Nothing -> Finding(kind.kind, NOTHING, MEASURED)
            is NearbyLook.NotLooked -> Finding(kind.kind, NOT_LOOKED, "device")
        }

        const val FOUND = "found"
        const val NOTHING = "nothing"
        const val NOT_LOOKED = "not_looked"
        private const val MEASURED = "measured"
    }
}

/** What the phone found at one time, and in which square. */
@Serializable
data class Report(
    @SerialName("found_at") @Serializable(InstantAsText::class) val foundAt: Instant,
    val findings: List<Finding>,
    val place: Place? = null,
)

internal object InstantAsText : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("aetherrf.Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = moment(decoder.decodeString())
}

/** A time as the station writes it. */
internal typealias Moment = @Serializable(InstantAsText::class) Instant

/** Reads one. What is none, or is further away than anything can be, is an answer that this app does not know. */
internal fun moment(text: String): Instant = try {
    Instant.parse(text).takeIf { it.epochSecond in 0..LAST_SECOND }
} catch (_: DateTimeException) { null } ?: throw SerializationException("no time")

private const val LAST_SECOND = 253_402_300_799L // The year 9999.
