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
    @Volatile var network: Network = Network.Has(Via.CELLULAR, 24_000)
    @Volatile var latitude = GREENWICH.first
    @Volatile var longitude = GREENWICH.second
    @Volatile var located = true
    @Volatile var looks = 0

    override suspend fun cells(): CellLook = cells.also { looks++ }
    override fun network(): Network = network
    override fun fix(): Fix? = if (located) Fix(latitude, longitude, 12.0, clock.instant()) else null

    companion object {
        val GREENWICH = 51.4779 to -0.0015
        val FOUR_TOWERS = listOf(
            CellReading("4g", -91, 1_000, "a"), CellReading("4g", -104, 1_000, "b"),
            CellReading("4g", -111, 1_000, "c"), CellReading("5g", -103, 1_000, "d"),
        )
    }
}
