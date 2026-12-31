package aetherrf.app

import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.ConnectionLook
import aetherrf.core.JoinLink
import aetherrf.core.JoinProblem
import aetherrf.core.Joined
import aetherrf.core.Joiner
import aetherrf.core.NoAnswer
import aetherrf.core.Participation
import aetherrf.core.PhoneState
import aetherrf.core.Refused
import aetherrf.core.Sense
import aetherrf.core.Senses
import aetherrf.core.StationClient
import aetherrf.core.StationReader
import aetherrf.core.StationView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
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
)

/** What the sensors have to do besides answering. */
class SensesSwitch(val senses: Senses, val start: () -> Unit, val stop: () -> Unit)

/** The app without its screens: joining, taking part while it is in sight, and reading the station. */
class AppModel(
    private val store: LoginStore,
    private val sensors: SensesSwitch,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val connect: (station: String, secret: String?) -> StationClient = { station, secret -> StationClient(station, secret) },
    private val pace: Pace = Pace(),
) {
    class Pace(val lookMs: Long = 10_000, val readMs: Long = 60_000)

    private var saved: Saved? = store.read()
    private var link: JoinLink? = null
    private var inSight = false
    private var looking: Job? = null
    private var reading: Job? = null
    private var working: Job? = null

    private val mutable = MutableStateFlow(home(Shown(Stage.Scan())))
    val shown: StateFlow<Shown> = mutable.asStateFlow()

    private fun home(from: Shown): Shown = saved?.let {
        from.copy(stage = if (it.asked) Stage.Home else Stage.Allow, host = it.login.station.substringAfter("://"), loginName = it.login.name, off = it.off)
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
        if (on) look() else rest()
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
        val part = current ?: Participation(connect(my.login.station, my.login.secret), my.sourceId, my.phoneName, sensors.senses, clock, my.off).also { current = it }
        sensors.start()
        mutable.update { it.copy(phone = part.state.value) }
        looking = scope.launch {
            launch { part.state.collect { now -> mutable.update { it.copy(phone = now) } } }
            while (true) {
                part.round()
                if (part.state.value.ended != null) break
                delay(pace.lookMs)
            }
            // It ended at the station. The switch goes off, and the reason stays on the screen.
            sensors.stop()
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
        mutable.update { it.copy(phone = PhoneState(on = false, sentAt = it.phone.sentAt, lastSent = it.phone.lastSent)) }
        return was
    }

    fun deleteReports() {
        val my = saved ?: return
        remember { it.with(takesPart = false) }
        val was = rest()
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
        rest()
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
            val reader = StationReader(connect(my.login.station, my.login.secret))
            while (true) {
                try {
                    val view = reader.read()
                    mutable.update { it.copy(station = view, readAt = clock.instant(), reach = Reach.ONLINE) }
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

    /** The app is in sight, or not any more. This version works only while it is. */
    fun inSight(now: Boolean) {
        if (inSight == now) return
        inSight = now
        if (now) { read(); look() } else {
            reading?.cancel()
            looking?.cancel()
            looking = null
            sensors.stop()
        }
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
        fun noNetwork(phone: PhoneState) = phone.on && phone.connection is ConnectionLook.None
    }
}
