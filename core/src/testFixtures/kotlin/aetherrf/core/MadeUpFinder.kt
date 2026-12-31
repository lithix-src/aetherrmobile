package aetherrf.core

import java.time.Clock
import java.time.Instant

/** A phone at the observatory of Greenwich, that can be found and rings without a sound. order has what it did, one after the other. */
class MadeUpFinder(clock: Clock) : Finder {
    @Volatile var shows = true
    @Volatile var says: () -> Exact = { Exact.At(Fix(MadeUpSenses.GREENWICH.first, MadeUpSenses.GREENWICH.second, 12.0, clock.instant())) }
    @Volatile var percent: Int? = 34
    @Volatile var shown: Searching? = null
    @Volatile var lastSent: Instant? = null
    @Volatile var rings = 0
    val order: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override fun mayShow() = shows
    override fun show(searching: Searching?) { shown = searching; order += if (searching == null) "hidden" else "shown" }
    override fun sentLast(at: Instant) { lastSent = at }
    override suspend fun exact(): Exact { order += "place"; return says() }
    override fun battery() = percent
    override fun ring() { rings++; ringing = true }
    override fun quiet() { ringing = false }
    @Volatile override var ringing = false
}
