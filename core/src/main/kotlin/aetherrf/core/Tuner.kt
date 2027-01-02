package aetherrf.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a broadcast heard and seen. It is called from one thread, and must not block it. */
interface Player {
    /** 16-bit samples of one channel, as they arrive. */
    fun sound(pcm: ByteArray, rateHz: Int)
    /** The beginning of a video, or its next piece. A new beginning replaces what played before. */
    fun video(first: Boolean, mediaType: String?, data: ByteArray)
    fun pause(on: Boolean)
    /** From 0 to 1. */
    fun volume(part: Float)
    fun stop()
}

data class Broadcast(val medium: Medium, val frequencyHz: Long, val title: String, val program: Int? = null)

enum class Phase { WAITING, PLAYING, ENDED }

/** What this phone listens to or watches. status is what the station said last, and null until it said something. */
data class OnAir(
    val broadcast: Broadcast,
    val phase: Phase = Phase.WAITING,
    val status: LiveLine? = null,
    val paused: Boolean = false,
    /** Why it ended, or what did not work. */
    val problem: String? = null,
)

/**
 * Listens to or watches one public broadcast at a time. That holds the station's radio, so whatever ends it here also ends it there.
 * If this phone vanishes, the station ends it by itself after some seconds.
 */
class Tuner(station: StationClient, private val player: Player, private val scope: CoroutineScope, private val againMs: Long = 400, private val patienceMs: Long = 15_000) {
    private val live = Live(station)
    private val mutable = MutableStateFlow<OnAir?>(null)
    val state: StateFlow<OnAir?> = mutable.asStateFlow()
    private var working: Job? = null
    @Volatile private var id: String? = null

    fun start(what: Broadcast, rights: Rights) {
        val profile = (if (what.medium == Medium.LISTEN) rights.listen else rights.watch) ?: return
        val before = working
        before?.cancel()
        mutable.value = OnAir(what)
        player.stop() // What played before is not heard while the new one waits for its turn.
        working = scope.launch {
            before?.cancelAndJoin() // The radio is free only once the last session has ended.
            play(what, profile, rights.cancel)
        }
    }

    fun stop() {
        mutable.value = null
        working?.cancel()
        player.stop()
    }

    fun pause(on: Boolean) {
        if (mutable.value == null) return
        player.pause(on)
        mutable.update { it?.copy(paused = on) }
    }

    /** What is recorded stays at the station, and is found there under Recordings. */
    fun record(on: Boolean) {
        val job = id ?: return
        scope.launch {
            try { live.record(job, on) } catch (_: NoAnswer) { problem("The station does not answer. Try again.") } catch (e: Refused) { problem("The station refused: ${e.detail}") }
        }
    }

    private fun problem(words: String) = mutable.update { it?.copy(problem = words) }

    private suspend fun play(what: Broadcast, profile: String, mayCancel: Boolean) {
        fun shows(change: (OnAir) -> OnAir) = mutable.update { if (it?.broadcast === what) change(it) else it }
        fun ends(words: String) { player.stop(); shows { it.copy(phase = Phase.ENDED, problem = words, status = null) } }
        var over = false
        var recorded = false
        var mine: String? = null
        val key = "phone-" + Joiner.randomHex(12)
        try {
            // It is not given up halfway, because the station may have it already. The key makes sure that it has it only once.
            val job = withContext(NonCancellable) { insist { live.request(profile, what.frequencyHz, what.program, key) } }
            mine = job.id
            id = job.id
            var lost = 0L
            while (true) {
                try {
                    live.watch(job.id).collect { line ->
                        lost = 0
                        when (line.type) {
                            "status" -> { recorded = recorded || line.recording || line.recorded_seconds > 0; shows { it.copy(phase = Phase.PLAYING, status = line) } }
                            "audio" -> player.sound(line.bytes(), mutable.value?.status?.sample_rate_hz?.takeIf(::playable) ?: return@collect)
                            "video" -> player.video(line.first, line.media_type, line.bytes())
                            "end" -> { over = true; ends(why(line.reason)) }
                        }
                    }
                } catch (e: Refused) {
                    if (e.code != "invalid_state") throw e // It is not its turn yet, or it has ended already.
                    val now = live.job(job.id)
                    if (now.state !in listOf("queued", "running")) { over = true; ends(why(now.reason)) }
                    lost = 0
                } catch (_: NoAnswer) { // The network broke. The station holds the session for a while.
                }
                if (over) return
                shows { it.copy(phase = Phase.WAITING) }
                if (lost >= patienceMs) throw NoAnswer()
                delay(againMs)
                lost += againMs
            }
        } catch (e: Refused) {
            ends(if (e.reason != null) why(e.reason) else if (e.status == 401) why("client_revoked") else "The station refused: ${e.detail}")
        } catch (_: NoAnswer) {
            ends("The station does not answer any more. It ends this by itself.")
        } finally {
            id = null
            val job = mine
            if (job != null && !over) withContext(NonCancellable) { end(job, keep = recorded || !mayCancel) }
        }
    }

    private suspend fun end(job: String, keep: Boolean) {
        try { insist { if (keep) live.finish(job) else live.cancel(job) } } catch (_: Refused) { } catch (_: NoAnswer) { }
    }

    private suspend fun <T> insist(what: suspend () -> T): T {
        repeat(TRIES - 1) { try { return what() } catch (_: NoAnswer) { delay(againMs) } }
        return what()
    }

    private companion object { const val TRIES = 3 }
}
