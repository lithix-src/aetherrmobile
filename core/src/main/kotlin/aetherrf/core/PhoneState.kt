package aetherrf.core

import java.time.Duration
import java.time.Instant

/** What the phone can sense. The app asks Android, and tests make it up. */
interface Senses {
    suspend fun cells(): CellLook
    suspend fun nearby(kind: Nearby): NearbyLook
    suspend fun field(): FieldLook
    suspend fun network(): Network
    fun fix(): Fix?

    /** Asks for a fresh place, if the one that [fix] knows is getting old. */
    suspend fun locate() = Unit
}

/** Whether the phone itself has a network, whatever the station does. */
sealed interface Network {
    data class Has(val via: Via, val speedKbps: Long?) : Network
    data object None : Network
}

sealed interface ConnectionLook {
    data class Reached(val via: Via, val delayMs: Long, val speedKbps: Long?, val at: Instant) : ConnectionLook
    data class None(val since: Instant) : ConnectionLook

    /** The phone has a network and the station does not answer. Nobody knows why, so it is not reported. */
    data class Silent(val since: Instant) : ConnectionLook
}

enum class Ended(val words: String) {
    REMOVED("The station removed this phone from its sources. Turn it on to take part again."),
    LOGIN_ENDED("The login of this phone was ended at the station. Join again with a new code."),
    NOT_ALLOWED("The station does not let this login report. Join again with a new code."),
    FULL("As many sources as fit take part already, or this login is one already. Remove one at the station first."),
}

/** How often the phone reports, and how often it looks whether it moved while the app is out of sight. */
enum class HowOften(val every: Duration, val places: Duration) {
    SPARING(Duration.ofMinutes(15), Duration.ofMinutes(5)),
    USUAL(Duration.ofMinutes(5), Duration.ofMinutes(2)),
    OFTEN(Duration.ofMinutes(2), Duration.ofMinutes(1)),
}

data class Level(val at: Instant, val strongestDbm: Int?)

data class PhoneState(
    val on: Boolean = true,
    val cells: CellLook? = null,
    val nearby: Map<Nearby, NearbyLook> = emptyMap(),
    val history: List<Level> = emptyList(),
    val field: FieldLook? = null,
    val fields: List<FieldAt> = emptyList(),
    val connection: ConnectionLook? = null,
    val place: Place? = null,
    val waiting: Int = 0,
    val dropped: Int = 0,
    val sentAt: Instant? = null,
    val lastSent: Report? = null,
    val problem: String? = null,
    val ended: Ended? = null,
    /** What the station asks this phone to leave out. */
    val less: Less = Less(),
    /** Whether the station trusts this phone to do by itself what its person allowed. null at a station that cannot ask for anything. */
    val trusted: Boolean? = null,
)
