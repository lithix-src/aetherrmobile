package aetherrf.app

import aetherrf.app.keep.Keeper
import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.HowOften
import aetherrf.core.JoinLink
import aetherrf.core.Joined
import aetherrf.core.Connect
import aetherrf.core.JoinProblem
import aetherrf.core.Joiner
import aetherrf.core.Joining
import aetherrf.core.Login
import aetherrf.core.NoAnswer
import aetherrf.core.Offers
import aetherrf.core.Outbox
import aetherrf.core.Participation
import aetherrf.core.PhoneState
import aetherrf.core.Press
import aetherrf.core.Refused
import aetherrf.core.Sense
import aetherrf.core.StationClient
import aetherrf.core.Whereabouts
import aetherrf.core.problem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration

/** The app without its screens: joining, taking part, in sight and out of it, and reading the station. */
class AppModel(
    private val store: LoginStore,
    private val sensors: SensesSwitch,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val connect: Connect = { station, secret, certificate -> StationClient(station, secret, certificate = certificate) },
    private val pace: Pace = Pace(),
    private val keeper: Keeper,
    private val outbox: Outbox,
    private val media: Media,
    /** Where the phone is, for the map alone. */
    val whereabouts: Whereabouts,
    /** Of the app, in numbers. The station lists it. */
    private val version: String? = null,
) {
    /** followMs is how often a refresh of the station is followed, and askS how long one call waits for what the station asks. */
    class Pace(val lookMs: Long = 10_000, val readMs: Long = 60_000, val followMs: Long = 2_000, val askS: Int = 60)

    private var saved: Saved? = store.read()
    /** A joining with a one-time code whose answer did not come. */
    private var half: Joining? = store.joining()
    private var link: JoinLink? = half?.takeIf { saved == null && !it.givenUp }?.link
    private var inSight = false
    private var looking: Job? = null
    private var reading: Job? = null
    private var working: Job? = null
    private var emptying: Job? = null
    private val changes = Channel<Unit>(Channel.CONFLATED)

    init { if (saved != null && half != null) forgetHalf() } // The app ended right after it had joined.

    private val mutable = MutableStateFlow(home(Shown(Stage.Scan())))
    val shown: StateFlow<Shown> = mutable.asStateFlow()
    private val eyes = StationLook(mutable, clock, pace)

    /** What this phone does at the station. null until it has joined one. */
    private val desks = MutableStateFlow(newDesk())
    val desk: StateFlow<Desk?> = desks.asStateFlow()
    private fun newDesk() = saved?.let { Desk(client(it.login), it.sourceId, scope, media) }
    private fun client(login: Login) = connect(login.station, login.secret, login.certificate)

    private fun home(from: Shown): Shown = saved?.let {
        from.copy(stage = if (it.asked) Stage.Home else Stage.Allow, host = it.login.station.substringAfter("://"), loginName = it.login.name, scopes = it.login.scopes, off = it.off, background = it.background, often = it.often, offers = it.offers)
    } ?: Shown(link?.let { confirm(it, problem = HALF) } ?: Stage.Scan())

    private fun confirm(at: JoinLink, ready: Boolean = false, problem: String? = null, busy: Boolean = false, over: Boolean = false) =
        Stage.Confirm(at.host, ready, problem, busy, at.once, at.certificate != null, over)

    // Joining

    fun scanned(text: String) {
        if (mutable.value.stage !is Stage.Scan) return
        val found = JoinLink.parse(text)
        if (found == null || found.ownersOnce) {
            mutable.update { it.copy(stage = Stage.Scan(if (found == null) NO_CODE else OWNERS)) }
            return
        }
        link = found
        check()
    }

    /** Asks whether the station is there, without the login. */
    fun check() {
        val at = link ?: return
        mutable.update { it.copy(stage = confirm(at)) }
        work {
            val problem = try {
                connect(at.station, null, at.certificate).health()
                null
            } catch (e: NoAnswer) {
                at.problem(e)
            } catch (_: Refused) {
                JoinProblem.REFUSED
            }
            mutable.update { it.copy(stage = confirm(at, ready = problem == null, problem = problem?.words)) }
        }
    }

    fun cancelJoining() {
        working?.cancel()
        link = null
        // The station may have made the login already. So the secret stays, for the case that the same code is scanned again.
        half = half?.givenUp(true)?.also(store::write)
        mutable.update { Shown(Stage.Scan()) }
    }

    fun join(phoneName: String) {
        val at = link ?: return
        mutable.update { it.copy(stage = confirm(at, ready = true, busy = true)) }
        // Before the first call, so that the secret is known whatever happens to the answer or to the app.
        if (at.once) half = (half?.takeIf { it.link == at }?.givenUp(false) ?: Joining(at)).also(store::write)
        work {
            val name = phoneName.trim().take(LONGEST_NAME).ifEmpty { USUAL_NAME }
            val keep: suspend (Login) -> Unit = { login ->
                saved = Saved(login, "phone-" + Joiner.randomHex(6), name, takesPart = false, asked = false).also(store::write)
                forgetHalf()
            }
            val joined = half?.takeIf { at.once }?.let { Joiner(connect).use(it, keep) } ?: Joiner(connect).join(at, keep)
            when (joined) {
                is Joined.Failed -> {
                    val why = joined.problem
                    if (why.over) forgetHalf()
                    mutable.update { it.copy(stage = confirm(at, ready = why == JoinProblem.NO_ANSWER || why == JoinProblem.NO_ANSWER_NEAR, problem = why.words, over = why.over)) }
                }
                is Joined.Done -> {
                    if (joined.ownerEnded) link = null
                    desks.value = newDesk()
                    mutable.update { home(it).copy(ownerStays = joined.ownerName.takeIf { !joined.ownerEnded }) }
                    if (inSight) read()
                }
            }
        }
    }

    private fun forgetHalf() { half = null; store.forgetJoining() }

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
        if (on && !mutable.value.reports) return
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

    /** Changes what the station may ask this phone for. */
    fun offer(offers: Offers) {
        remember { it.with(offers = offers) }
        current?.offer(offers)
        mutable.update { it.copy(offers = offers) }
        changed()
    }

    /** Someone answered what the station asked. */
    fun answer(id: String, press: Press) { answers?.press(id, press); changed() }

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
        val part = current ?: Participation(client(my.login), my.sourceId, my.phoneName, sensors.senses, clock, my.off, outbox, my.often, version, my.offers, my.less).also { current = it }
        val answers = answers ?: Answers(client(my.login), part, keeper, clock, pace.askS, { mutable.value.offers }, { mutable.value.opens(desks.value?.state?.value?.rights) }, ::changed).also { answers = it }
        sensors.start(IN_SIGHT)
        mutable.update { it.copy(phone = part.state.value) }
        looking = scope.launch {
            launch { part.state.collect { now -> mutable.update { it.copy(phone = now) }; if (now.less != saved?.less) remember { it.with(less = now.less) } } }
            launch { answers.state.collect { all -> mutable.update { it.copy(asks = all) } } }
            emptying?.join()
            while (true) {
                keep() // The location may have been allowed meanwhile.
                keeper.hold()
                try {
                    part.round(inSight)
                    if (part.state.value.ended == null) answers.turn(inSight, this@launch)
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
            forgetAsked()
            mutable.update { it.copy(phone = part.state.value) }
            currentCoroutineContext().cancelChildren()
        }
    }

    private var current: Participation? = null
    private var answers: Answers? = null
    private fun forgetAsked() {
        current = null; answers = null
        keeper.asks(null, Duration.ZERO)
        mutable.update { it.copy(asks = emptyList()) }
    }

    private fun rest(): Job? {
        val was = looking
        looking = null
        forgetAsked()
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
                client(my.login).leave(my.sourceId)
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

    /** Has the station end the login of this phone and delete what it reported, and then forgets the station. */
    fun disconnect() {
        val my = saved ?: return
        remember { it.with(takesPart = false) }
        val was = rest()
        empty(was)
        desks.value?.close()
        desks.value = null
        reading?.cancel()
        mutable.update { it.copy(stage = Stage.Leaving(), said = null) }
        work {
            was?.cancelAndJoin()
            when (val left = client(my.login).endLogin(my.login.name)) {
                is Left.Gone -> forget(left.tell)
                is Left.Stays -> mutable.update { it.copy(stage = Stage.Leaving(left.why)) }
            }
        }
    }

    /** The phone did not get away, and goes on as it was, but switched off. */
    fun stay() {
        working?.cancel()
        desks.value = newDesk()
        mutable.update(::home)
        if (inSight) read()
    }

    /** Forgets the station on this phone, whatever the station knows. */
    fun forget(tell: String? = null) {
        working?.cancel()
        reading?.cancel()
        store.forget()
        saved = null
        link = null
        mutable.update { Shown(Stage.Scan(tell)) }
    }

    // The station

    private fun read() {
        val my = saved?.takeIf { mutable.value.stage !is Stage.Leaving } ?: return
        reading?.cancel()
        reading = scope.launch { eyes.follow(client(my.login)) { launch { desks.value?.learn() } } }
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
            answers?.leaves()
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
        private const val NO_CODE = "This is not the code of a station. It starts with https://, and the station makes it for a device."
        private const val OWNERS = "This code signs in an owner, and this app never becomes one. Make a code for the app: on the station’s page under Map, Sources, Add a device."
        private const val HALF = "The app ended before the station had answered. Try again. The same code still works for this phone, and for no other."
        const val USUAL_NAME = "My phone"
        const val LONGEST_NAME = 40
        private val IN_SIGHT: Duration = Duration.ofSeconds(30)
    }
}
