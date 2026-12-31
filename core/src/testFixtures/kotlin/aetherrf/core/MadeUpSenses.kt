package aetherrf.core

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock that moves only when a test says so. */
class HandClock(@Volatile var at: Instant = Instant.parse("2026-12-31T12:00:00Z")) : Clock() {
    override fun instant(): Instant = at
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    fun pass(by: Duration) { at += by }
}

/** What a made-up phone senses, at the observatory of Greenwich. No test has a place of anyone. */
class MadeUpSenses(private val clock: Clock) : Senses {
    @Volatile var cells: CellLook = Cells.summarize(FOUR_TOWERS)
    /** 14 networks and 9 devices. None has a name or an address, not even a made-up one. */
    val nearby = java.util.concurrent.ConcurrentHashMap<Nearby, NearbyLook>(mapOf(Nearby.WIFI to NearbyLook.Found(14, -48), Nearby.BLUETOOTH to NearbyLook.Found(9, -62)))
    val nearbyLooks = java.util.concurrent.ConcurrentHashMap<Nearby, Int>()
    @Volatile var field: FieldLook = FieldLook.Measured(48.2, reliable = true)
    @Volatile var fieldLooks = 0
    @Volatile var network: Network = Network.Has(Via.CELLULAR, 24_000)
    @Volatile var latitude = GREENWICH.first
    @Volatile var longitude = GREENWICH.second
    @Volatile var located = true
    @Volatile var looks = 0
    @Volatile private var asked = 0
    /** How often it was asked for a fresh place. */
    fun located() = asked

    override suspend fun cells(): CellLook = cells.also { looks++ }
    override suspend fun nearby(kind: Nearby): NearbyLook = nearby.getValue(kind).also { nearbyLooks.merge(kind, 1, Int::plus) }
    override suspend fun field(): FieldLook = field.also { fieldLooks++ }
    override suspend fun network(): Network = network
    override suspend fun locate() { asked++ }
    override fun fix(): Fix? = if (located) Fix(latitude, longitude, 12.0, clock.instant()) else null

    companion object {
        val GREENWICH = 51.4779 to -0.0015
        val FOUR_TOWERS = listOf(
            CellReading("4g", -91, 1_000, "a"), CellReading("4g", -104, 1_000, "b"),
            CellReading("4g", -111, 1_000, "c"), CellReading("5g", -103, 1_000, "d"),
        )
    }
}
