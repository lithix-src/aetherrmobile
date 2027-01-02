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

/**
 * This phone as a source of the station. It looks once for each call of [round], and reports what changed. Reports
 * wait in the outbox while there is no network. Whoever calls it stops by not calling it any more.
 */
class Participation(
    private val station: StationClient,
    private val sourceId: String,
    private val name: String,
    private val senses: Senses,
    private val clock: Clock,
    /** What the person switched off. */
    private var chosen: Set<Sense> = emptySet(),
    private val outbox: Outbox = Outbox.InMemory(),
    private var often: HowOften = HowOften.USUAL,
    /** Of the app, in numbers. */
    private val version: String? = null,
    private var offers: Offers = Offers(),
    /** What the station asked for when the app last ran. */
    less: Less = Less(),
) {
    /** One look around, and in which square it began. */
    private class Around(val look: NearbyLook, val at: Instant, val place: Place?)
    private class Said(val at: Instant, val connection: Any?, val place: Place?)

    private val mutable = MutableStateFlow(PhoneState(less = less))
    val state: StateFlow<PhoneState> = mutable.asStateFlow()

    private val less get() = state.value.less
    private val off get() = chosen + less.senses
    private val queue = ArrayDeque<Report>()
    /** When each sense looked, for the reports that wait and for the last one that arrived. */
    private val looksIn = mutableMapOf<Report, Map<String, Looked>>()
    private var arrived = emptyMap<String, Looked>()
    private val seen = sortedSetOf<String>()
    private val around = mutableMapOf<Nearby, Around>()
    private val looking = mutableMapOf<Sense, Job>()
    private var registered = false
    private var opened = false
    private var said: Said? = null
    private var checkedAt = Instant.MIN
    private var cellsAt = Instant.MIN
    private var waitsUntil = Instant.MIN
    private var told: DeviceSaid? = null
    private var toldAt = Instant.MIN
    private var tellsAgain = Instant.MIN

    /** inSight is false while nobody looks at the app. The phone may then lie still for long, so it asks for a fresh place. */
    suspend fun round(inSight: Boolean = true) {
        if (state.value.ended != null) return
        if (!opened) { queue += outbox.read(); opened = true }
        if (!inSight && Less.PLACE !in less.off) senses.locate()
        val rests = less.paused && !inSight
        if (!rests) look(inSight)
        val now = clock.instant()
        mutable.update { it.copy(place = square(now)) }
        val connection = connection(now)
        mutable.update { it.copy(connection = connection) }
        if (connection is ConnectionLook.Reached) tell(now, inSight)
        if (state.value.ended != null) return
        if (rests && !less.paused) look(inSight)
        while (queue.isNotEmpty() && Duration.between(queue.first().foundAt, now) >= TAKES_WITHIN) { gone(); drop() }
        if (due(connection, now)) queue(connection, now)
        if (connection is ConnectionLook.Reached && !less.paused) send()
        mutable.update { it.copy(waiting = queue.size) }
    }

    /** Looks at everything at once, and shows each as soon as it is known. A look for Bluetooth takes some seconds. */
    private suspend fun look(inSight: Boolean) = coroutineScope {
        val began = clock.instant()
        val here = square(began)
        fun ask(sense: Sense, what: suspend () -> Unit) { if (sense !in off) looking[sense] = launch { what() } }
        for (kind in Nearby.entries) if (looksAround(around[kind], began, here)) ask(kind.sense) {
            val look = senses.nearby(kind)
            around[kind] = Around(look, began, here)
            mutable.update { it.copy(nearby = it.nearby + (kind to look)) }
        }
        // The magnetic field is only shown, so there is nothing to read while nobody looks.
        if (inSight) ask(Sense.MAGNETIC) {
            val field = senses.field()
            val now = clock.instant()
            mutable.update { it.copy(field = field, fields = it.fields.filter { one -> recent(one.at, now) } + FieldAt(now, (field as? FieldLook.Measured)?.microtesla)) }
        }
        ask(Sense.CELLS) {
            val cells = senses.cells()
            val now = clock.instant()
            cellsAt = now
            mutable.update { it.copy(cells = cells, place = square(now), history = remember(it.history, cells, now)) }
        }
    }

    fun often(often: HowOften) { this.often = often }

    /** How long until the next report is due, if nothing changes before. */
    fun next(): Duration {
        val last = said
        // With less to report it still comes as often as usual, to hear whether that changed.
        if (last == null || less.paused || every > often.every) return often.every
        return (often.every - Duration.between(last.at, clock.instant())).coerceIn(Duration.ofSeconds(1), often.every)
    }

    /** The slower one of the person's pace and the station's. */
    private val every: Duration get() = maxOf(often.every, Duration.ofSeconds(less.paceSeconds ?: 0))

    /** Changes what the station may ask for. */
    fun offer(offers: Offers) { this.offers = offers }

    /** What the station has heard of last. */
    var offered: Offers? = null
        private set

    /** Whether the station trusts this phone. If it did not, it is asked again, because an owner may have changed that just now. */
    internal suspend fun trusts(): Boolean {
        if (state.value.trusted != true) { told = null; tell(clock.instant(), inSight = true) }
        return state.value.trusted == true
    }

    /** Turns senses off and on. A look that is under way ends at once, and what it found before is not reported any more. */
    fun switch(off: Set<Sense>) {
        val before = this.off
        chosen = off
        ends(this.off - before)
    }

    private fun ends(ends: Set<Sense>) {
        if (ends.isEmpty()) return
        val now = clock.instant()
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

    private fun square(now: Instant): Place? = if (Less.PLACE in less.off) null else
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
        if (less.paused) return false
        val last = said ?: return true
        val key = key(connection)
        val since = Duration.between(last.at, now)
        less.paceSeconds?.let { if (since < Duration.ofSeconds(it)) return false }
        val moved = state.value.place.let { it != null && last.place?.sameSquare(it) != true }
        return key != null && key != last.connection || moved && since >= MOVES_EVERY || since >= every
    }

    private suspend fun queue(connection: ConnectionLook, now: Instant) {
        val place = state.value.place
        val reached = finding(connection).takeIf { Less.CONNECTION !in less.off }
        val near = around(place)
        val cells = state.value.cells
        val all = listOfNotNull(reached) + near.map { (kind, one) -> Finding.nearby(kind, one.look) } + cells?.let(::findings).orEmpty()
        if (all.isEmpty()) return // Every sense is off and the station is silent, so there is nothing to say yet.
        looksIn[waits(Report(now, all, place))] = looks(connection, now)
        said = Said(now, key(connection) ?: said?.connection, place)
    }

    /** When each sense found what a report would have now. */
    private fun looks(connection: ConnectionLook, now: Instant): Map<String, Looked> = listOfNotNull(
        (Less.CONNECTION to Looked(if (connection is ConnectionLook.Reached) connection.at else now, null)).takeIf { Less.CONNECTION !in less.off && connection !is ConnectionLook.Silent },
        state.value.cells?.let { "cellular" to Looked(cellsAt, (it as? CellLook.NotLooked)?.why) },
    ).toMap() + around(state.value.place).map { (kind, one) -> kind.kind to Looked(one.at, (one.look as? NearbyLook.NotLooked)?.why) }

    /** Two reports never have the same time, because that is what tells them apart. */
    private suspend fun waits(report: Report): Report {
        val last = queue.lastOrNull()?.foundAt
        val one = if (last != null && last >= report.foundAt) report.copy(foundAt = last.plusMillis(1)) else report
        queue.addLast(one)
        outbox.add(one)
        while (queue.size > MOST_WAITING) { gone(); drop() }
        return one
    }

    /** A count belongs to the square where the phone looked. In another one it is left out until the phone looked there. */
    private fun around(place: Place?) = Nearby.entries.mapNotNull { kind -> around[kind]?.takeUnless { elsewhere(it.place, place) }?.let { kind to it } }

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

    private suspend fun gone() { val one = queue.removeFirst(); looksIn -= one; outbox.remove(one) }

    /** Says what this phone is, and hears what the station asks it to leave out. A station from before that is asked again after an hour. */
    private suspend fun tell(now: Instant, inSight: Boolean) {
        var again = !inSight || Duration.between(maxOf(toldAt, Instant.EPOCH), now) >= CHECKS_EVERY
        repeat(TELLS) {
            if (now < maxOf(tellsAgain, waitsUntil)) return
            val can = state.value.trusted != null
            val what = DeviceSaid("app", version, every.seconds, less.paused, sensesSaid(state.value, off, less, can && offers.ask), offers.said().takeIf { can })
            if (what == told && !again) { offered = offers; return } // It knows this already.
            again = false
            val offers = offers
            val answer = try {
                station.say(what)
            } catch (_: NoAnswer) { return } catch (e: Refused) {
                if (e.status in listOf(401, 403)) return ended(e)
                if (e.status == 429) waits(e) else tellsAgain = now + ASKS_AGAIN
                return mutable.update { it.copy(trusted = null) }
            }
            told = what
            offered = offers
            toldAt = now
            val before = off
            mutable.update { it.copy(less = Less(answer.paused, answer.pace_seconds, answer.off), trusted = answer.trusted) }
            if (Less.PLACE in answer.off) mutable.update { it.copy(place = null) }
            ends(off - before)
        }
    }

    private fun waits(e: Refused) { waitsUntil = clock.instant().plusSeconds((e.waitSeconds ?: 0).coerceAtMost(LONGEST_WAIT_S)) }

    /** Reports now what these senses found, unless a report of that arrived already. It comes right after a [round], which looked. */
    suspend fun lookAgain(senses: Set<String>, newerThan: Instant): Again {
        val wanted = senses.filter { (it == Less.CONNECTION || it in Less.SENSES) && it !in less.off && Less.SENSES[it].let { sense -> sense == null || sense !in off } }
        if (wanted.isEmpty()) return Again.Cannot(reason(emptyList()))
        fun enough(looks: Map<String, Looked>) = wanted.all { one -> looks[one]?.let { it.at >= newerThan } == true }
        val connection = state.value.connection
        if (!enough(arrived)) {
            if (connection !is ConnectionLook.Reached) return Again.Later
            val now = clock.instant()
            // A look can belong to the square that the phone just left. The next round looks again.
            if (looksIn.values.none(::enough)) { if (enough(looks(connection, now))) queue(connection, now) else return Again.Later }
            send()
            mutable.update { it.copy(waiting = queue.size) }
            // Neither here nor there: the station refused the report, and would refuse the next one like it.
            if (!enough(arrived)) return if (looksIn.values.any(::enough)) Again.Later else Again.Cannot("try_later")
        }
        val (could, not) = wanted.map(arrived::getValue).partition { it.why == null }
        return if (could.isEmpty()) Again.Cannot(reason(not.mapNotNull { it.why })) else Again.Done(could.minOf { it.at })
    }

    /** What the person said about a frequency where they are. */
    suspend fun witness(frequencyHz: Long, comesIn: Boolean): Report {
        val now = clock.instant()
        val report = waits(Report(now, listOf(Finding.signal(frequencyHz, comesIn)), square(now)))
        if (state.value.connection is ConnectionLook.Reached) send()
        mutable.update { it.copy(waiting = queue.size) }
        return report
    }

    /** Whether a report does not wait any more. */
    fun arrived(report: Report) = report !in queue

    private suspend fun send() {
        if (clock.instant() < waitsUntil) return
        try {
            if (!registered) { station.takePart(sourceId, name); registered = true }
            while (queue.isNotEmpty()) {
                val next = queue.first()
                if (!sent(next)) return
                gone()
            }
        } catch (_: NoAnswer) { // It waits until there is an answer again.
        } catch (e: Refused) { ended(e) }
    }

    /** Returns false if the report has to wait. */
    private suspend fun sent(next: Report): Boolean {
        try {
            station.report(sourceId, next)
            looksIn[next]?.let { arrived = it }
            mutable.update { it.copy(sentAt = clock.instant(), lastSent = next, problem = null) }
        } catch (e: Refused) {
            if (e.status in listOf(401, 403, 404)) throw e
            if (e.status == 429) waits(e)
            if (e.status >= 500 || e.status == 429) return false
            mutable.update { it.copy(problem = "The station refused a report: ${e.detail}") }
        }
        return true
    }

    private suspend fun ended(e: Refused) {
        val why = when (e.status) {
            401 -> Ended.LOGIN_ENDED
            403 -> Ended.NOT_ALLOWED
            404 -> Ended.REMOVED
            409 -> Ended.FULL
            else -> { if (e.status < 500) mutable.update { it.copy(problem = "The station refused: ${e.detail}") }; return }
        }
        queue.clear()
        looksIn.clear()
        outbox.clear()
        mutable.update { it.copy(on = false, ended = why, waiting = 0) }
    }

    private fun drop() = mutable.update { it.copy(dropped = it.dropped + 1) }

    companion object {
        private val LOOKS_AROUND_EVERY: Duration = Duration.ofMinutes(1)
        private val LOOKS_AROUND_AGAIN: Duration = Duration.ofSeconds(30)
        private val CHECKS_EVERY: Duration = Duration.ofMinutes(1)
        private val ASKS_AGAIN: Duration = Duration.ofHours(1)
        private const val TELLS = 3 // Once to hear what is wanted, once to say that it is done, and once for what became possible.
        private val MOVES_EVERY: Duration = Duration.ofMinutes(1)
        private val PLACE_LASTS: Duration = Duration.ofMinutes(2)
        private val REMEMBERS: Duration = Duration.ofHours(1)
        private val TAKES_WITHIN: Duration = Duration.ofHours(24)
        private const val LONGEST_WAIT_S = 900L
        private const val MOST_WAITING = 1_000 // More than a day at the fastest pace.
    }
}
