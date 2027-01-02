package aetherrf.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** What a phone needs to be found. Android does it, and tests make it up. */
interface Finder {
    /** Whether the person would see that the phone is looked for. Without that it is not. */
    fun mayShow(): Boolean

    /** Shows that the phone is looked for, or no longer with null. It comes before any place is asked for. */
    fun show(searching: Searching?)

    /** Shows that the last place was sent. */
    fun sentLast(at: Instant)

    /** Where the phone is now, as exactly as it can tell. */
    suspend fun exact(): Exact
    fun battery(): Int?

    /** Rings for at most two minutes, and then says so to whoever calls [ringing]. */
    fun ring()
    fun quiet()
    val ringing: Boolean
}

sealed interface Exact {
    class At(val fix: Fix) : Exact // Not a data class, so that its words never have the place.
    /** reason is a word of the station. */
    data class Not(val reason: String) : Exact
}

/** That root looks for this phone. It has no place. */
data class Searching(val id: String, val ringing: Boolean = false, /** When the station last got the place. */ val sentAt: Instant? = null)

/** An exact place on its way to the station. Only [Search] makes one. Not a data class, so that its words never have the place. */
@Serializable
internal class FixSaid(val latitude: Double, val longitude: Double, val accuracy_m: Double, val found_at: String, val battery_percent: Int?) {
    constructor(fix: Fix, battery: Int?) : this(fix.latitude, fix.longitude, fix.accuracyM, fix.at.toString(), battery)
}

/**
 * A phone that is looked for, and its last place before the battery is empty. Nothing else sends an exact place, and only if its person
 * turned that on, sees it, and root at the station trusts the phone.
 */
class Search(
    private val station: StationClient,
    private val finder: Finder,
    private val clock: Clock,
    /** Whether the person lets the phone be found. */
    private val offered: () -> Boolean,
    private val trusted: () -> Boolean,
    /** When the last place was sent, if the app sent it before it was closed. */
    lastSent: Instant?,
    /** Whether the person ended a search, and did not allow another one since. */
    private val refuses: () -> Boolean = { false },
    /** An exact place leaves the phone now. Whether it arrives is not known yet. */
    private val placed: (Instant) -> Unit = {},
    private val sent: (Instant) -> Unit,
) {
    private val mutable = MutableStateFlow<Searching?>(null)
    val state: StateFlow<Searching?> = mutable.asStateFlow()

    private var mine: String? = null
    private var stopped: String? = null
    private var firstAt: Instant? = null
    private var triedAt = Instant.MIN
    private var rang = 0
    private var rings = 0

    private var told = lastSent != null && Duration.between(lastSent, clock.instant()) < KEPT
    private var waits: FixSaid? = null
    private var lastAgain = Instant.MIN

    /** One step of a search. The station asks for it only while root trusts this phone, and the phone checks that too. say tells the station, and returns the search as it is then, or null once it is over. */
    internal suspend fun step(id: String, ring: Int?, every: Long, say: suspend (Said) -> Int?) {
        if (mine != id) begins(id) // It stays the same one while the app is closed and opened.
        val why = when { !offered() || !trusted() -> "not_offered"; !finder.mayShow() -> "no_permission"; else -> null }
        if (why != null) { over(); say(Said("cannot", reason = why)); return }
        if (stopped == id || refuses()) { over(); say(Said("refused")); return }
        show((state.value ?: Searching(id)))
        firstAt?.let { if (Duration.between(it, clock.instant()) >= LASTS) { say(Said("done")); return over() } }
        rings(ring)
        if (rings > rang && !finder.ringing) { say(Said("taken", rang = rings)) ?: return; rang = rings; show(state.value?.copy(ringing = false) ?: return) }
        if (Duration.between(maxOf(triedAt, Instant.EPOCH), clock.instant()) < Duration.ofSeconds(every.coerceIn(30, 900))) return
        val now = finder.exact()
        // Android can need half a minute, and the person may have ended it meanwhile.
        if (state.value?.id != id || !offered() || !trusted() || !finder.mayShow()) return
        if (now is Exact.At) placed(clock.instant())
        val next = when (now) {
            is Exact.Not -> say(Said("cannot", reason = now.reason))
            is Exact.At -> say(Said("taken", found = FixSaid(now.fix, finder.battery()))).also { if (it != null) { firstAt = firstAt ?: clock.instant(); show(state.value?.copy(sentAt = clock.instant())) } }
        } ?: return
        triedAt = clock.instant()
        rings(next) // Someone may have let it ring since.
    }

    internal class Said(val state: String, val reason: String? = null, val found: FixSaid? = null, val rang: Int? = null)

    private fun rings(ring: Int?) {
        if (ring == null || ring == 0) { if (finder.ringing) finder.quiet(); return }
        if (ring <= rings || state.value == null) return
        rings = ring
        finder.ring()
        show(state.value?.copy(ringing = true))
    }

    private fun begins(id: String) { mine = id; stopped = null; firstAt = null; triedAt = Instant.MIN; rang = 0; rings = 0 }
    private fun show(now: Searching?) { if (now == mutable.value) return; mutable.value = now; finder.show(now) }

    /** It stops at once, whatever the reason. */
    fun over() { finder.quiet(); show(null) }

    /** The person ends it. The station hears of it with the next step. */
    fun stop() { stopped = state.value?.id ?: return; over() }

    /** The person found it, and it need not ring any more. */
    fun hush() { finder.quiet(); show(state.value?.copy(ringing = false)) }

    /** Sends where the phone is, once each time that its battery runs low. */
    suspend fun low() {
        val percent = finder.battery() ?: return
        if (percent > LOW) { waits = null; if (percent > CHARGED) told = false; return }
        fun may() = offered() && trusted() && finder.mayShow()
        if (told || !may()) { waits = null; return }
        if (clock.instant() < lastAgain) return
        // The same place again, if an answer was lost: then the station knows that it is no second one.
        val fix = waits ?: FixSaid((finder.exact() as? Exact.At ?: return).fix, percent).also { waits = it }
        if (!may()) { waits = null; return }
        try {
            placed(clock.instant())
            station.put("/v1/me/device/last-place", json.encodeToString(fix))
            told = true
            waits = null
            clock.instant().let { finder.sentLast(it); sent(it) }
        } catch (_: NoAnswer) { // It is sent again with the next check.
        } catch (e: Refused) { // Root may be off at the station.
            waits = null
            lastAgain = clock.instant().plusSeconds((e.waitSeconds ?: 0).coerceIn(AGAIN_S, 3_600))
        }
    }

    companion object {
        const val LOW = 10
        private const val CHARGED = 15 // So that a battery between 10 and 11 percent does not send it twice.
        private const val AGAIN_S = 600L
        private val LASTS: Duration = Duration.ofMinutes(30)
        private val KEPT: Duration = Duration.ofHours(24)
    }
}
