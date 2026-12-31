package aetherrf.core

import java.time.Clock

/** Where a made-up phone is, for the map: the observatory of Greenwich. It knows nothing while nobody asks. */
class MadeUpWhereabouts(clock: Clock) : Whereabouts {
    @Volatile var says: Own = Own.At(Fix(MadeUpSenses.GREENWICH.first, MadeUpSenses.GREENWICH.second, 12.0, clock.instant()))
    @Volatile var asked = false
        private set

    override fun start() { asked = true }
    override fun stop() { asked = false }
    override fun now(): Own = if (asked) says else Own.Looking
}
