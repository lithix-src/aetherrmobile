package aetherrf.core

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** What the phone can sense. The app asks Android, and tests make it up. */
interface Senses {
    suspend fun cells(): CellLook
    suspend fun nearby(kind: Nearby): NearbyLook
    suspend fun field(): FieldLook
    fun network(): Network
    fun fix(): Fix?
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
    FULL("As many sources as fit take part already. Remove one at the station first."),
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
)

/**
 * This phone as a source of the station. It looks once for each call of [round], and reports what changed. Reports
 * wait in memory while there is no network. Whoever calls it stops by not calling it any more.
 */
class Participation(
    private val station: StationClient,
    private val sourceId: String,
    private val name: String,
    private val senses: Senses,
    private val clock: Clock,
    private var off: Set<Sense> = emptySet(),
) {
    /** One look around, and in which square it began. */
    private class Around(val look: NearbyLook, val at: Instant, val place: Place?)
    private class Said(val at: Instant, val connection: Any?, val place: Place?)

    private val mutable = MutableStateFlow(PhoneState())
    val state: StateFlow<PhoneState> = mutable.asStateFlow()

    private val queue = ArrayDeque<Report>()
    private val seen = sortedSetOf<String>()
    private val around = mutableMapOf<Nearby, Around>()
    private val looking = mutableMapOf<Sense, Job>()
    private var registered = false
    private var said: Said? = null
    private var checkedAt = Instant.MIN

    suspend fun round() {
        if (state.value.ended != null) return
        look()
        val now = clock.instant()
        mutable.update { it.copy(place = square(now)) }
        val connection = connection(now)
        mutable.update { it.copy(connection = connection) }
        if (due(connection, now)) queue(connection, now)
        if (connection is ConnectionLook.Reached) send()
        mutable.update { it.copy(waiting = queue.size) }
    }

    /** Looks at everything at once, and shows each as soon as it is known. A look for Bluetooth takes some seconds. */
    private suspend fun look() = coroutineScope {
        val began = clock.instant()
        val here = square(began)
        fun ask(sense: Sense, what: suspend () -> Unit) { if (sense !in off) looking[sense] = launch { what() } }
        for (kind in Nearby.entries) if (looksAround(around[kind], began, here)) ask(kind.sense) {
            val look = senses.nearby(kind)
            around[kind] = Around(look, began, here)
            mutable.update { it.copy(nearby = it.nearby + (kind to look)) }
        }
        ask(Sense.MAGNETIC) {
            val field = senses.field()
            val now = clock.instant()
            mutable.update { it.copy(field = field, fields = it.fields.filter { one -> recent(one.at, now) } + FieldAt(now, (field as? FieldLook.Measured)?.microtesla)) }
        }
        ask(Sense.CELLS) {
            val cells = senses.cells()
            val now = clock.instant()
            mutable.update { it.copy(cells = cells, place = square(now), history = remember(it.history, cells, now)) }
        }
    }

    /** Turns senses off and on. A look that is under way ends at once, and what it found before is not reported any more. */
    fun switch(off: Set<Sense>) {
        val now = clock.instant()
        val ends = off - this.off
        this.off = off
        ends.forEach { looking.remove(it)?.cancel() }
        around.keys.removeAll { it.sense in ends }
        mutable.update { was ->
            was.copy(
                nearby = was.nearby.filterKeys { it.sense !in ends },
                // The curves get a gap where nobody looked.
                cells = was.cells.takeIf { Sense.CELLS !in ends }, history = if (Sense.CELLS in ends) was.history + Level(now, null) else was.history,
                field = was.field.takeIf { Sense.MAGNETIC !in ends }, fields = if (Sense.MAGNETIC in ends) was.fields + FieldAt(now, null) else was.fields,
            )
        }
    }

    private fun recent(at: Instant, now: Instant) = Duration.between(at, now) <= REMEMBERS

    /** Android allows 4 looks for Wi-Fi in 2 minutes. What only a permission or a switch kept from looking costs none. */
    private fun looksAround(last: Around?, now: Instant, here: Place?): Boolean {
        if (last == null || last.look is NearbyLook.NotLooked && !last.look.why.asked) return true
        val since = Duration.between(last.at, now)
        return since >= LOOKS_AROUND_EVERY || since >= LOOKS_AROUND_AGAIN && elsewhere(last.place, here)
    }

    private fun elsewhere(a: Place?, b: Place?) = a != null && b != null && !a.sameSquare(b)

    private fun square(now: Instant): Place? =
        senses.fix()?.takeIf { Duration.between(it.at, now) <= PLACE_LASTS }?.let { Place.of(it.latitude, it.longitude, it.accuracyM) }

    private fun remember(history: List<Level>, cells: CellLook, now: Instant) =
        history.filter { recent(it.at, now) } + Level(now, (cells as? CellLook.Found)?.strongestDbm)

    private suspend fun connection(now: Instant): ConnectionLook {
        val before = state.value.connection
        val network = senses.network() as? Network.Has ?: return before as? ConnectionLook.None ?: ConnectionLook.None(now)
        if (before is ConnectionLook.Reached && before.via == network.via && Duration.between(checkedAt, now) < CHECKS_EVERY) return before
        return try {
            val delay = station.health()
            checkedAt = now
            ConnectionLook.Reached(network.via, delay, network.speedKbps, now)
        } catch (_: NoAnswer) {
            silent(before, now)
        } catch (_: Refused) {
            silent(before, now)
        }
    }

    private fun silent(before: ConnectionLook?, now: Instant) = before as? ConnectionLook.Silent ?: ConnectionLook.Silent(now)

    /** What a change of the connection is measured by. A silent station is no finding, and so no change. */
    private fun key(connection: ConnectionLook): Any? = when (connection) {
        is ConnectionLook.Reached -> connection.via
        is ConnectionLook.None -> Network.None
        is ConnectionLook.Silent -> null
    }

    private fun due(connection: ConnectionLook, now: Instant): Boolean {
        val last = said ?: return true
        val key = key(connection)
        val since = Duration.between(last.at, now)
        val moved = state.value.place.let { it != null && last.place?.sameSquare(it) != true }
        return key != null && key != last.connection || moved && since >= MOVES_EVERY || since >= SAYS_EVERY
    }

    private fun queue(connection: ConnectionLook, now: Instant) {
        val place = state.value.place
        val all = listOfNotNull(finding(connection)) + around(place) + state.value.cells?.let(::findings).orEmpty()
        if (all.isEmpty()) return // Every sense is off and the station is silent, so there is nothing to say yet.
        queue.addLast(Report(now, all, place))
        while (queue.size > MOST_WAITING) { queue.removeFirst(); drop() }
        said = Said(now, key(connection) ?: said?.connection, place)
    }

    /** A count belongs to the square where the phone looked. In another one it is left out until the phone looked there. */
    private fun around(place: Place?) = Nearby.entries.mapNotNull { kind -> around[kind]?.takeUnless { elsewhere(it.place, place) }?.let { Finding.nearby(kind, it.look) } }

    private fun finding(connection: ConnectionLook) = when (connection) {
        is ConnectionLook.Reached -> Finding.connection(connection.via, connection.delayMs, connection.speedKbps)
        is ConnectionLook.None -> Finding.noNetwork()
        is ConnectionLook.Silent -> null
    }

    /** The station keeps the newest finding of each technology. So one that was seen and is gone is said too. */
    private fun findings(cells: CellLook): List<Finding> = when (cells) {
        is CellLook.NotLooked -> listOf(Finding.notLooked())
        is CellLook.Nothing -> seen.map { Finding.noCells(it) }.ifEmpty { listOf(Finding.noCells()) }
        is CellLook.Found -> {
            val here = cells.groups.map { it.technology }
            val gone = seen - here.toSet()
            seen += here
            cells.groups.map { Finding.cells(it.technology, it.count, it.strongestDbm) } + gone.map { Finding.noCells(it) }
        }
    }

    private suspend fun send() {
        try {
            if (!registered) { station.takePart(sourceId, name); registered = true }
            while (queue.isNotEmpty()) {
                val next = queue.first()
                if (Duration.between(next.foundAt, clock.instant()) >= TAKES_WITHIN) { queue.removeFirst(); drop(); continue }
                if (!sent(next)) return
                queue.removeFirst()
            }
        } catch (_: NoAnswer) { // It waits until there is an answer again.
        } catch (e: Refused) { ended(e) }
    }

    /** Returns false if the report has to wait. */
    private suspend fun sent(next: Report): Boolean {
        try {
            station.report(sourceId, next)
            mutable.update { it.copy(sentAt = clock.instant(), lastSent = next, problem = null) }
        } catch (e: Refused) {
            if (e.status in listOf(401, 403, 404)) throw e
            if (e.status >= 500 || e.status == 429) return false
            mutable.update { it.copy(problem = "The station refused a report: ${e.detail}") }
        }
        return true
    }

    private fun ended(e: Refused) {
        val why = when (e.status) {
            401 -> Ended.LOGIN_ENDED
            403 -> Ended.NOT_ALLOWED
            404 -> Ended.REMOVED
            409 -> Ended.FULL
            else -> { if (e.status < 500) mutable.update { it.copy(problem = "The station refused: ${e.detail}") }; return }
        }
        queue.clear()
        mutable.update { it.copy(on = false, ended = why, waiting = 0) }
    }

    private fun drop() = mutable.update { it.copy(dropped = it.dropped + 1) }

    companion object {
        private val LOOKS_AROUND_EVERY: Duration = Duration.ofMinutes(1)
        private val LOOKS_AROUND_AGAIN: Duration = Duration.ofSeconds(30)
        private val CHECKS_EVERY: Duration = Duration.ofMinutes(1)
        private val MOVES_EVERY: Duration = Duration.ofMinutes(1)
        val SAYS_EVERY: Duration = Duration.ofMinutes(5)
        private val PLACE_LASTS: Duration = Duration.ofMinutes(2)
        private val REMEMBERS: Duration = Duration.ofHours(1)
        private val TAKES_WITHIN: Duration = Duration.ofHours(24)
        private const val MOST_WAITING = 200
    }
}
