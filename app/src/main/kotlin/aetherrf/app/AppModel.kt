package aetherrf.app

import aetherrf.app.keep.Keeper
import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.ConnectionLook
import aetherrf.core.HowOften
import aetherrf.core.JoinLink
import aetherrf.core.JoinProblem
import aetherrf.core.Joined
import aetherrf.core.Joiner
import aetherrf.core.NoAnswer
import aetherrf.core.Outbox
import aetherrf.core.Participation
import aetherrf.core.PhoneState
import aetherrf.core.Refused
import aetherrf.core.Sense
import aetherrf.core.Senses
import aetherrf.core.StationClient
import aetherrf.core.StationReader
import aetherrf.core.StationView
import aetherrf.core.here
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant

sealed interface Stage {
    data class Scan(val problem: String? = null) : Stage

    /** problem is null while the station is asked, and stays so if it answered: then ready is true. */
    data class Confirm(val host: String, val ready: Boolean = false, val problem: String? = null, val busy: Boolean = false) : Stage
    data object Allow : Stage
    data object Home : Stage
}

/** How the last look at the station ended. */
enum class Reach { ASKING, ONLINE, SILENT, LOGIN_ENDED, REFUSED }

data class Shown(
    val stage: Stage,
    val phone: PhoneState = PhoneState(on = false),
    val station: StationView? = null,
    /** When station was read. It may be old while the station cannot be reached. */
    val readAt: Instant? = null,
    val reach: Reach = Reach.ASKING,
    val host: String = "",
    val loginName: String = "",
    /** The owner's login of the code, if it could not be ended. */
    val ownerStays: String? = null,
    val said: String? = null,
    /** The senses that are switched off by themselves. */
    val off: Set<Sense> = emptySet(),
    /** Whether the phone should go on while the app is out of sight, and whether Android lets it. */
    val background: Boolean = true,
    val kept: Boolean = false,
    val often: HowOften = HowOften.USUAL,
)

/** What the sensors have to do besides answering. start takes how often to ask for the place, and may be called again with another time. */
class SensesSwitch(val senses: Senses, val start: (Duration) -> Unit, val stop: () -> Unit)

/** The app without its screens: joining, taking part, in sight and out of it, and reading the station. */
class AppModel(
    private val store: LoginStore,
    private val sensors: SensesSwitch,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val connect: (station: String, secret: String?) -> StationClient = { station, secret -> StationClient(station, secret) },
    private val pace: Pace = Pace(),
    private val keeper: Keeper,
    private val outbox: Outbox,
    private val media: Media,
) {
    /** followMs is how often a refresh of the station is followed. */
    class Pace(val lookMs: Long = 10_000, val readMs: Long = 60_000, val followMs: Long = 2_000)

    private var saved: Saved? = store.read()
    private var link: JoinLink? = null
    private var inSight = false
    private var looking: Job? = null
    private var reading: Job? = null
    private var working: Job? = null
    private var emptying: Job? = null
    private val changes = Channel<Unit>(Channel.CONFLATED)

    private val mutable = MutableStateFlow(home(Shown(Stage.Scan())))
    val shown: StateFlow<Shown> = mutable.asStateFlow()

    /** What this phone does at the station. null until it has joined one. */
    private val desks = MutableStateFlow(newDesk())
    val desk: StateFlow<Desk?> = desks.asStateFlow()
    private fun newDesk() = saved?.let { Desk(connect(it.login.station, it.login.secret), it.sourceId, scope, media) }

    private fun home(from: Shown): Shown = saved?.let {
        from.copy(stage = if (it.asked) Stage.Home else Stage.Allow, host = it.login.station.substringAfter("://"), loginName = it.login.name, off = it.off, background = it.background, often = it.often)
    } ?: Shown(Stage.Scan())

    // Joining

    fun scanned(text: String) {
        if (mutable.value.stage !is Stage.Scan) return
        val found = JoinLink.parse(text)
        if (found == null) {
            mutable.update { it.copy(stage = Stage.Scan("This is not the code of a station. It starts with https:// and comes from task phone:link.")) }
            return
        }
        link = found
        check()
    }

    /** Asks whether the station is there, without the login. */
    fun check() {
        val at = link ?: return
        mutable.update { it.copy(stage = Stage.Confirm(at.host)) }
        work {
            val problem = try {
                connect(at.station, null).health()
                null
            } catch (e: NoAnswer) {
                if (e.badCertificate) JoinProblem.BAD_CERTIFICATE else JoinProblem.NO_ANSWER
            } catch (_: Refused) {
                JoinProblem.REFUSED
            }
            mutable.update { it.copy(stage = Stage.Confirm(at.host, ready = problem == null, problem = problem?.words)) }
        }
    }

    fun cancelJoining() {
        working?.cancel()
        link = null
        mutable.update { Shown(Stage.Scan()) }
    }

    fun join(phoneName: String) {
        val at = link ?: return
        mutable.update { it.copy(stage = Stage.Confirm(at.host, ready = true, busy = true)) }
        work {
            val name = phoneName.trim().take(LONGEST_NAME).ifEmpty { USUAL_NAME }
            val joined = Joiner(connect).join(at) { login ->
                saved = Saved(login, "phone-" + Joiner.randomHex(6), name, takesPart = false, asked = false).also(store::write)
            }
            when (joined) {
                is Joined.Failed -> mutable.update { it.copy(stage = Stage.Confirm(at.host, ready = joined.problem == JoinProblem.NO_ANSWER, problem = joined.problem.words)) }
                is Joined.Done -> {
                    if (joined.ownerEnded) link = null
                    desks.value = newDesk()
                    mutable.update { home(it).copy(ownerStays = joined.ownerName.takeIf { !joined.ownerEnded }) }
                    if (inSight) read()
                }
            }
        }
    }

    fun endOwner() {
        val at = link ?: return
        work {
            if (Joiner(connect).endOwner(at)) { link = null; mutable.update { it.copy(ownerStays = null) } }
            else say("The station did not end it. Try again.")
        }
    }

    // Taking part

    fun answered(takePart: Boolean) {
        remember { it.with(asked = true) }
        mutable.update { it.copy(stage = Stage.Home) }
        takePart(takePart)
    }

    fun takePart(on: Boolean) {
        remember { it.with(takesPart = on) }
        mutable.update { it.copy(said = null) }
        if (on) look() else empty(rest())
    }

    /** Whether the phone should be taking part now, also out of sight. */
    val goesOn get() = saved?.let { it.takesPart && it.background } == true

    fun inBackground(on: Boolean) {
        remember { it.with(background = on) }
        mutable.update { it.copy(background = on) }
        keep()
    }

    fun howOften(often: HowOften) {
        remember { it.with(often = often) }
        current?.often(often)
        mutable.update { it.copy(often = often) }
        changed()
    }

    /** Something changed, such as the network, or the time is over. So the phone looks now. */
    fun changed() { changes.trySend(Unit) }

    /** Android does not let the app go on out of sight after all. */
    fun notKept() {
        mutable.update { it.copy(kept = false) }
        if (!inSight) pause()
    }

    private fun keep() {
        if (!inSight || looking?.isActive != true) return
        if (goesOn == mutable.value.kept) return
        if (!goesOn) letGo() else if (keeper.start()) mutable.update { it.copy(kept = true) }
    }

    fun switchSense(sense: Sense, on: Boolean) {
        val off = mutable.value.off.let { if (on) it - sense else it + sense }
        remember { it.with(off = off) }
        val now = current?.also { it.switch(off) }?.state?.value
        mutable.update { it.copy(off = off, phone = now ?: it.phone) } // The screen shows it at once.
    }

    private fun look() {
        val my = saved?.takeIf { it.takesPart } ?: return
        if (!inSight || looking?.isActive == true) return
        val part = current ?: Participation(connect(my.login.station, my.login.secret), my.sourceId, my.phoneName, sensors.senses, clock, my.off, outbox, my.often).also { current = it }
        sensors.start(IN_SIGHT)
        mutable.update { it.copy(phone = part.state.value) }
        looking = scope.launch {
            launch { part.state.collect { now -> mutable.update { it.copy(phone = now) } } }
            emptying?.join()
            while (true) {
                keep() // The location may have been allowed meanwhile.
                keeper.hold()
                try {
                    part.round(inSight)
                    // The alarm is set before the phone may fall asleep.
                    if (!inSight && part.state.value.ended == null) keeper.wakeAfter(part.next())
                } finally { keeper.letGo() }
                if (part.state.value.ended != null) break
                if (inSight) withTimeoutOrNull(pace.lookMs) { changes.receive() } else changes.receive()
            }
            // It ended at the station. The switch goes off, and the reason stays on the screen, or in a notification.
            sensors.stop()
            letGo()
            if (!inSight) part.state.value.ended?.let { keeper.ended(it.words) }
            remember { it.with(takesPart = false) }
            current = null
            mutable.update { it.copy(phone = part.state.value) }
            currentCoroutineContext().cancelChildren()
        }
    }

    private var current: Participation? = null

    private fun rest(): Job? {
        val was = looking
        looking = null
        current = null
        was?.cancel()
        sensors.stop()
        letGo()
        mutable.update { it.copy(phone = PhoneState(on = false, sentAt = it.phone.sentAt, lastSent = it.phone.lastSent)) }
        return was
    }

    private fun letGo() {
        keeper.stop()
        mutable.update { it.copy(kept = false) }
    }

    /** Off means off: what still waited is deleted, once nothing can add to it any more. */
    private fun empty(was: Job?) { emptying = scope.launch { was?.cancelAndJoin(); outbox.clear() } }

    fun deleteReports() {
        val my = saved ?: return
        remember { it.with(takesPart = false) }
        val was = rest()
        empty(was)
        work {
            was?.cancelAndJoin() // A report that is on its way would come after the end.
            try {
                connect(my.login.station, my.login.secret).leave(my.sourceId)
                deleted()
            } catch (e: Refused) {
                if (e.status == 404) deleted() else say("The station refused: ${e.detail}")
            } catch (_: NoAnswer) {
                say("The station does not answer, so nothing was deleted. Try again later.")
            }
        }
    }

    private fun deleted() {
        mutable.update { it.copy(phone = PhoneState(on = false)) }
        say("The station has nothing from this phone any more.")
    }

    /** Forgets the station on this phone. Only its owner can end the login there. */
    fun disconnect() {
        empty(rest())
        desks.value?.close()
        desks.value = null
        reading?.cancel()
        working?.cancel()
        store.forget()
        saved = null
        link = null
        mutable.update { Shown(Stage.Scan()) }
    }

    // The station

    private fun read() {
        val my = saved ?: return
        reading?.cancel()
        reading = scope.launch {
            val station = connect(my.login.station, my.login.secret)
            val reader = StationReader(station)
            while (true) {
                try {
                    val view = reader.read()
                    mutable.update { it.copy(station = view, readAt = clock.instant(), reach = Reach.ONLINE) }
                    launch { desks.value?.learn() }
                    // While the station looks at everything, only that is followed. Then all of it is read again.
                    if (follow(station)) continue
                } catch (_: NoAnswer) {
                    mutable.update { it.copy(reach = Reach.SILENT) }
                } catch (e: Refused) {
                    mutable.update { it.copy(reach = if (e.status == 401) Reach.LOGIN_ENDED else Reach.REFUSED) }
                }
                // Without a network there is nothing to wait for but the network, so it looks again sooner.
                delay(if (mutable.value.reach == Reach.ONLINE) pace.readMs else pace.readMs / 6)
            }
        }
    }

    /** Returns whether a refresh was under way and has ended. */
    private suspend fun follow(station: StationClient): Boolean {
        fun goesOn() = mutable.value.station?.here?.round?.goesOn == true
        if (!goesOn()) return false
        while (goesOn()) {
            delay(pace.followMs)
            val here = station.here() ?: return true
            mutable.update { it.copy(station = it.station?.copy(here = here)) }
        }
        return true
    }

    /** Has the station look at everything once, or ends that. */
    fun refresh(on: Boolean = true) { desks.value?.refresh(on) { if (inSight) read() } }

    /** The app is in sight, or not any more. It goes on out of sight only if the person wants it and Android lets it. */
    fun inSight(now: Boolean) {
        if (inSight == now) return
        inSight = now
        if (now) {
            read()
            if (looking?.isActive == true) { sensors.start(IN_SIGHT); changed() } else look()
        } else {
            reading?.cancel()
            desks.value?.leave()
            if (mutable.value.kept) { sensors.start(mutable.value.often.places); changed() } else pause()
        }
    }

    private fun pause() {
        looking?.cancel()
        looking = null
        sensors.stop()
    }

    private fun work(what: suspend () -> Unit) {
        working?.cancel()
        working = scope.launch { what() }
    }

    private fun say(words: String) = mutable.update { it.copy(said = words) }
    private fun remember(change: (Saved) -> Saved) { saved = saved?.let(change)?.also(store::write) }

    companion object {
        const val USUAL_NAME = "My phone"
        const val LONGEST_NAME = 40
        private val IN_SIGHT: Duration = Duration.ofSeconds(30)
        fun noNetwork(phone: PhoneState) = phone.on && phone.connection is ConnectionLook.None
    }
}
