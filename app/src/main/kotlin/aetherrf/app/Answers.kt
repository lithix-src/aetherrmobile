package aetherrf.app

import aetherrf.app.keep.Keeper
import aetherrf.core.Finder
import aetherrf.core.Offers
import aetherrf.core.Participation
import aetherrf.core.Press
import aetherrf.core.Refused
import aetherrf.core.Requests
import aetherrf.core.Rights
import aetherrf.core.Screen
import aetherrf.core.Search
import aetherrf.core.Searches
import aetherrf.core.StationClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** The screens that this login has. */
internal fun Shown.opens(rights: Rights?): Set<Screen> =
    setOfNotNull(Screen.NOW, Screen.SIGNALS.takeIf { reads }, Screen.MAP.takeIf { seesPlaces }, Screen.ASK.takeIf { rights != null && (rights.mayAsk || rights.ask) })

/** When the phone asks its station whether it wants something, and how the person hears of it while the app is out of sight. */
class Answers(
    station: StationClient,
    part: Participation,
    private val keeper: Keeper,
    private val clock: Clock,
    private val waitSeconds: Int,
    private val offers: () -> Offers,
    opens: () -> Set<Screen>,
    private val finder: Finder,
    lastPlaceAt: Instant?,
    placed: (Instant) -> Unit,
    sentLast: (Instant) -> Unit,
    /** Something new came, so the phone looks now. */
    private val news: () -> Unit,
) {
    val search = Search(station, finder, clock, { offers().find }, { part.state.value.trusted == true }, lastPlaceAt, { offers().searches == Searches.REFUSED }, placed, sentLast)
    private val requests = Requests(station, part, clock, offers, opens, keeper::mayTell, search)
    val state get() = requests.state
    private var waiting: Job? = null
    /** What the person saw on the screen or was told of. Nothing is told twice. */
    private var known = emptySet<String>()

    /** Comes after each look of the phone, and while it is held awake. */
    suspend fun turn(inSight: Boolean, scope: CoroutineScope) {
        val waits = requests.possible && (inSight || offers().atOnce)
        if (!waits) { waiting?.cancel(); waiting = null } else if (waiting?.isActive != true) waiting = scope.launch { wait() }
        // Out of sight a waiting call may be asleep with the phone, so it asks here too.
        if (!waits || !inSight) try { requests.fetch() } catch (_: Refused) { return } // The next look finds out whether the login ended.
        requests.work(inSight)
        search.low()
        tell(inSight)
    }

    /** What the phone can offer now. */
    fun able() = offers().let { if (it.find && !finder.mayShow()) it.copy(find = false) else it }

    /** While the phone is looked for it wakes more often. */
    fun next(usual: Duration): Duration = if (search.state.value == null) usual else minOf(usual, SEARCHES)

    /** The app went out of sight. With [Offers.atOnce] it goes on waiting. */
    fun leaves() { if (!offers().atOnce) { waiting?.cancel(); waiting = null } }

    fun press(id: String, what: Press) = requests.press(id, what)

    /** One call after the other, each of which the station answers as soon as it wants something. */
    private suspend fun wait() {
        while (requests.possible) {
            val before = requests.fresh
            val answered = try { requests.fetch(waitSeconds) } catch (_: Refused) { false }
            val new = requests.fresh - before
            if (new.isNotEmpty()) { keeper.hold(); news() }
            // What cannot be done yet, such as while it is paused, would come back at once each time.
            delay(if (!answered || new.isEmpty() && requests.fresh.isNotEmpty()) LATER_MS else SOON_MS)
        }
    }

    private fun tell(inSight: Boolean) {
        val open = requests.state.value.filter { !it.busy }
        val ids = open.map { it.id }.toSet()
        val new = open.filter { it.id !in known }
        if (ids.isEmpty() || inSight) keeper.asks(null, Duration.ZERO)
        else if (new.isNotEmpty()) keeper.asks(new.first(), Duration.between(clock.instant(), open.maxOf { it.until }))
        known = ids
    }

    private companion object {
        val SEARCHES: Duration = Duration.ofMinutes(1)
        const val SOON_MS = 1_000L
        const val LATER_MS = 15_000L
    }
}
