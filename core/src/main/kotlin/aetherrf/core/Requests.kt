package aetherrf.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.Instant

/** The screens that the station can have the app offer. */
enum class Screen { NOW, SIGNALS, MAP, ASK }

/** One thing that the station would like and that needs a tap, as a card shows it. */
data class Wish(
    val id: String, val kind: Kind,
    /** The station's agent asks while it answers its owner. Otherwise an owner pressed a button. */
    val agent: Boolean, val until: Instant,
    /** What a look is for, in the station's words. */
    val senses: List<String> = emptyList(), val screen: Screen? = null, val frequencyHz: Long? = null,
    /** Somebody pressed, and the station has not got the answer yet. */
    val busy: Boolean = false,
) { enum class Kind { LOOK, SHOW, ASK } }

enum class Press { YES, NO, UNSURE }

@Serializable
private data class ARequest(val request_id: String, val kind: String, val tap: Boolean = true, val `for`: String = "owner", val until: Moment, val look: ALook? = null, val show: AShow? = null, val ask: AQuestion? = null, val find: AFind? = null) {
    @Serializable data class AFind(val every_seconds: Long, val ring: Int? = null)
    @Serializable data class ALook(val senses: List<String>, val newer_than: Moment)
    @Serializable data class AShow(val screen: String, val frequency_hz: Long? = null)
    @Serializable data class AQuestion(val question: String, val frequency_hz: Long)
}
@Serializable private data class AList(val requests: List<ARequest>)
/** Not a data class, because found has an exact place, which no words may have. */
@Serializable private class Reply(val state: String, val looked_at: String? = null, val answer: String? = null, val reason: String? = null, val found: FixSaid? = null, val rang: Int? = null)
@Serializable private data class Replied(val open: Boolean, val request: ARequest? = null)

/**
 * What the station asks this phone for. The phone comes for it, and carries out only what is listed here and what its person turned on.
 * What it does not know it says so. It is called from one thread, like [Participation], and [press] only notes what was pressed.
 */
class Requests(
    private val station: StationClient,
    private val part: Participation,
    private val clock: Clock,
    private val offers: () -> Offers,
    /** What this login can open. */
    private val opens: () -> Set<Screen>,
    /** Whether a card could be told of while the app is out of sight. */
    private val maySay: () -> Boolean,
    /** null if this phone cannot be found at all. */
    private val search: Search? = null,
) {
    private val mutable = MutableStateFlow<List<Wish>>(emptyList())
    /** What waits for a tap, oldest first. */
    val state: StateFlow<List<Wish>> = mutable.asStateFlow()

    private var open = listOf<ARequest>()
    private val taken = mutableSetOf<String>()
    private val pressed = mutableMapOf<String, Press>()
    /** The report that an answer became. The answer itself waits until that arrived. */
    private val said = mutableMapOf<String, Report>()
    /** Finished here, also if the station still lists it for a moment. */
    private val over = mutableSetOf<String>()
    private var waitsUntil = Instant.MIN

    /** Whether the station can ask, and may. */
    val possible get() = (offers().any || search?.state?.value != null) && part.state.value.run { trusted != null && ended == null }

    /** What came and nobody has begun with. */
    val fresh get() = (open.map { it.request_id } - taken + open.mapNotNull { one -> one.find?.ring?.let { "${one.request_id} $it" } }).toSet()

    /** Asks what the station wants. With waitSeconds the answer comes as soon as there is something new, or at the end. Returns whether the station answered. */
    suspend fun fetch(waitSeconds: Int = 0): Boolean {
        if (!possible) { forget(); return false }
        val path = "/v1/me/device/requests" + if (waitSeconds > 0) "?wait_seconds=$waitSeconds" else ""
        val all = try {
            json.decode<AList>(station.get(path, waitSeconds * 1000L)).requests
        } catch (_: NoAnswer) { return false }
        val ids = all.map { it.request_id }.toSet()
        listOf(taken, over).forEach { it.retainAll(ids) }
        listOf(pressed, said).forEach { it.keys.retainAll(ids) }
        open = all.filter { it.request_id !in over }
        if (search?.state?.value?.id.let { it != null && it !in ids }) search?.over() // Root ended it.
        show()
        return true
    }

    fun press(id: String, what: Press) {
        if (open.none { it.request_id == id }) return
        pressed.putIfAbsent(id, what)
        show()
    }

    /** Does what can be done now. It comes after a round of [part], so that what was looked for is new. */
    suspend fun work(inSight: Boolean) {
        val now = clock.instant()
        open.filter { !now.isBefore(it.until) }.forEach(::ends)
        try {
            for (one in open.toList()) if (clock.instant() >= waitsUntil) step(one, inSight)
        } catch (_: NoAnswer) { // The same is said again next time.
        } catch (e: Refused) {
            if (e.status == 429) waitsUntil = clock.instant().plusSeconds((e.waitSeconds ?: 60).coerceIn(1, 900))
        }
        show()
    }

    /** Nothing is asked any more, because the phone does not take part. */
    fun forget() {
        open = emptyList()
        search?.over()
        listOf(taken, over).forEach { it.clear() }
        pressed.clear(); said.clear()
        show()
    }

    private suspend fun step(one: ARequest, inSight: Boolean) {
        if (!one.tap && one.request_id !in taken) part.trusts()
        if (one.kind == "find" && one.find != null && search != null && !one.tap) return search.step(one.request_id, one.find.ring, one.find.every_seconds) { said ->
            reply(one, Reply(said.state, reason = said.reason, found = said.found, rang = said.rang))
            open.firstOrNull { it.request_id == one.request_id }?.let { it.find?.ring ?: 0 }
        }
        cannot(one)?.let { return reply(one, Reply("cannot", reason = it)) }
        if (one.holds()) return
        val press = pressed[one.request_id]
        if (one.taps() && press == null) {
            if (one.request_id in taken) return
            return reply(one, if (inSight || maySay()) Reply("taken") else Reply("cannot", reason = "not_open"))
        }
        if (press == Press.NO && one.ask == null) return reply(one, Reply("refused"))
        if (one.ask != null) return answer(one, one.ask, press!!)
        if (one.look == null) return reply(one, Reply("done"))
        if (one.request_id !in taken) reply(one, Reply("taken"))
        if (open.none { it.request_id == one.request_id }) return // The station has ended it meanwhile.
        when (val got = part.lookAgain(one.look.senses.toSet(), one.look.newer_than)) {
            is Again.Done -> reply(one, Reply("done", looked_at = got.at.toString()))
            is Again.Cannot -> reply(one, Reply("cannot", reason = got.reason))
            Again.Later -> Unit
        }
    }

    private suspend fun answer(one: ARequest, ask: ARequest.AQuestion, press: Press) {
        if (press != Press.UNSURE) {
            val report = said.getOrPut(one.request_id) { part.witness(ask.frequency_hz, press == Press.YES) }
            if (!part.arrived(report)) return
        }
        reply(one, Reply("done", answer = press.name.lowercase()))
    }

    /** Why this is never done here, or null. What the station does not tell of is not guessed. */
    private fun cannot(one: ARequest): String? {
        val may = offers()
        return when (one.kind) {
            "look" -> if (may.look == LookAgain.OFF) "not_offered" else if (one.look == null) UNKNOWN else null
            "show" -> if (!may.show) "not_offered" else if (one.screen() == null) UNKNOWN else null
            "ask" -> if (!may.ask) "not_offered" else if (one.ask?.question != "receive_here") UNKNOWN else if (Less.SIGNAL in part.state.value.less.off) "sense_off" else null
            "find" -> "not_offered"
            else -> UNKNOWN
        }
    }

    private fun ARequest.screen() = show?.let { of -> Screen.entries.firstOrNull { it.name.lowercase() == of.screen } }?.takeIf { it in opens() }
    private fun ARequest.taps() = kind != "look" || tap || offers().look != LookAgain.ITSELF || part.state.value.trusted != true
    /** While the station asks for no reports, looks and questions wait. */
    private fun ARequest.holds() = part.state.value.less.paused && kind != "show"

    private suspend fun reply(one: ARequest, what: Reply) {
        val now = try {
            json.decode<Replied>(station.post("/v1/me/device/requests/${one.request_id}", json.encodeToString(what)))
        } catch (e: Refused) {
            // Over, or not of this login, or not understood. In none of these cases would the same again help.
            if (e.status in listOf(400, 404, 409)) return ends(one)
            throw e
        }
        // A search goes on also if the phone could not find its place just then.
        if (!now.open || what.state != "taken" && one.kind != "find") return ends(one)
        taken += one.request_id
        now.request?.let { new -> open = open.map { if (it.request_id == new.request_id) new else it } }
    }

    private fun ends(one: ARequest) { over += one.request_id; open = open.filter { it.request_id != one.request_id }; if (one.kind == "find") search?.over() }

    private fun show() {
        mutable.value = open.filter { it.kind != "find" && it.request_id in taken && cannot(it) == null && !it.holds() && it.taps() }.map {
            Wish(it.request_id, when (it.kind) { "look" -> Wish.Kind.LOOK; "show" -> Wish.Kind.SHOW; else -> Wish.Kind.ASK }, it.`for` == "agent", it.until,
                it.look?.senses.orEmpty(), it.screen(), it.show?.frequency_hz ?: it.ask?.frequency_hz, busy = it.request_id in pressed)
        }
    }

    private companion object { const val UNKNOWN = "not_known" }
}
