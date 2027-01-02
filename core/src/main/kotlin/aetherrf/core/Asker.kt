package aetherrf.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneId

/** A discussion with the owner's model. What the model said is no evidence, and the screens say so. */
@Serializable
data class Talk(val id: String, val state: String, val turns: List<Turn>, val sources: List<Source> = emptyList()) {
    @Serializable data class Source(val number: Int, val title: String, private val at: String) { val time: Instant get() = moment(at); init { time } }
}

@Serializable
data class Turn(
    val question: String, val state: String, val parts: List<Part> = emptyList(), val doing: String? = null, val detail: String? = null, val advice: String? = null,
    val cut: Boolean = false, val action: PageAction? = null, val say: List<String> = emptyList(), val scans: List<Scan> = emptyList(), val proposals: List<Proposal> = emptyList(),
) {
    /** kind is text, source, unknown_source, or not_found for a figure that is in none of the sources. */
    @Serializable data class Part(val text: String, val kind: String, val source: Int? = null)
    @Serializable data class Scan(val title: String, val state: String)
    @Serializable data class Proposal(val title: String, val why: String)
}

/** Something that the app does for whoever asked, with its own login. The station has done nothing yet. */
@Serializable
data class PageAction(val action: String, val title: String, val starts: Boolean, val player: String? = null, val frequency_hz: Long? = null, val program: Int? = null, val control: String? = null, val volume: Int? = null)

@Serializable data class VoiceState(val state: String, val longest_seconds: Int = 30)

suspend fun StationClient.voice(): VoiceState? = newer { json.decode<VoiceState>(get("/v1/voice")) }
suspend fun StationClient.transcribe(wav: ByteArray): String = json.decode<Understood>(wav("/v1/voice/transcriptions", wav)).text
@Serializable private data class Understood(val text: String)

/** 16-bit samples of one channel, as a file that the station understands. */
fun wav(pcm: ByteArray, rateHz: Int): ByteArray {
    val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    head.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(rateHz).putInt(rateHz * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size)
    return ByteArrayOutputStream(44 + pcm.size).apply { write(head.array()); write(pcm) }.toByteArray()
}

/** The calls of a discussion. */
class Asking(private val station: StationClient) {
    /** scan lets the model start scans for this question. Without it, whatever needs the radio waits for a press. */
    suspend fun ask(talk: String?, question: String, scan: Boolean, spoken: Boolean, key: String): Talk =
        json.decode(station.post(if (talk == null) "/v1/discussions" else "/v1/discussions/$talk/questions", json.encodeToString(Question(question, scan, true, true, spoken, ZoneId.systemDefault().id)), key))

    suspend fun read(talk: String): Talk = json.decode(station.get("/v1/discussions/$talk"))
    suspend fun stop(talk: String) { station.post("/v1/discussions/$talk/stop") }
    suspend fun delete(talk: String) { station.delete("/v1/discussions/$talk") }
    suspend fun speech(talk: String, number: Int, sentence: Int): ByteArray = station.bytes("/v1/discussions/$talk/questions/$number/speech?sentence=$sentence")

    @Serializable private data class Question(val question: String, val operate: Boolean, val look: Boolean, val act: Boolean, val spoken: Boolean, val time_zone: String)
}

/** The microphone and the speaker of the phone, for talking with the station. */
interface Ears {
    /** Opens the microphone. Returns false if the phone does not allow it. */
    fun open(): Boolean
    /** Closes it, and returns what it heard: 16-bit samples of one channel, 16,000 each second. */
    fun close(): ByteArray
    /** Plays one sentence, and returns when it is over. */
    suspend fun speak(wav: ByteArray)
    /** Ends what is being said. */
    fun quiet()
}

enum class Voice { IDLE, LISTENING, WRITING, SPEAKING }

data class Asked(val talk: Talk? = null, val busy: Boolean = false, val problem: String? = null, val voice: Voice = Voice.IDLE, val asking: String? = null)

/** One discussion at a time, typed or spoken. */
class Asker(private val station: StationClient, private val scope: CoroutineScope, private val ears: Ears, private val againMs: Long = 1_000, private val act: (PageAction) -> Unit) {
    private val asking = Asking(station)
    private val mutable = MutableStateFlow(Asked())
    val state: StateFlow<Asked> = mutable.asStateFlow()
    private var working: Job? = null

    fun ask(question: String, scan: Boolean) {
        val words = question.trim().take(LONGEST)
        if (words.isEmpty() || mutable.value.busy) return
        work { put(words, scan, spoken = false) }
    }

    fun stop() {
        val talk = mutable.value.talk?.id ?: return
        scope.launch { try { asking.stop(talk) } catch (_: Refused) { } catch (_: NoAnswer) { mutable.update { it.copy(problem = SILENT) } } }
    }

    /** Begins another discussion. The old one is deleted at the station. */
    fun anew() {
        val old = mutable.value.talk?.id
        quiet()
        working?.cancel()
        mutable.value = Asked()
        if (old != null) scope.launch { try { asking.delete(old) } catch (_: Refused) { } catch (_: NoAnswer) { } }
    }

    fun talk() {
        if (mutable.value.busy) return
        ears.quiet()
        mutable.update { if (ears.open()) it.copy(voice = Voice.LISTENING, problem = null) else it.copy(problem = "The microphone does not open. Another app may be using it.") }
    }

    /** The person has finished speaking. Only now anything leaves the phone. */
    fun said(scan: Boolean) {
        if (mutable.value.voice != Voice.LISTENING) return
        val heard = ears.close()
        mutable.update { it.copy(voice = Voice.WRITING) }
        work {
            val words = station.transcribe(wav(heard, RATE)).trim()
            if (words.isEmpty()) mutable.update { it.copy(problem = "No words were understood. Try again, a little closer.") } else put(words, scan, spoken = true)
        }
    }

    /** Closes the microphone and ends the voice. What was heard and not sent yet is thrown away. */
    fun quiet() {
        val was = mutable.value.voice
        if (was == Voice.LISTENING) ears.close()
        if (was == Voice.WRITING || was == Voice.SPEAKING) working?.cancel()
        ears.quiet()
        mutable.update { it.copy(voice = Voice.IDLE, busy = if (was == Voice.IDLE) it.busy else false) }
    }

    private suspend fun put(question: String, scan: Boolean, spoken: Boolean) {
        val key = "phone-" + Joiner.randomHex(12)
        mutable.update { it.copy(asking = question) }
        var talk = patient { asking.ask(mutable.value.talk?.id, question, scan, spoken, key) }
        while (true) {
            mutable.update { it.copy(talk = talk, asking = null) }
            if (talk.state != "answering") break
            delay(againMs)
            talk = patient { asking.read(talk.id) }
        }
        val turn = talk.turns.lastOrNull() ?: throw unknown()
        turn.action?.takeIf { it.starts }?.let(act)
        if (!spoken || turn.say.isEmpty()) return
        mutable.update { it.copy(voice = Voice.SPEAKING, busy = false) }
        for (n in turn.say.indices) ears.speak(patient { asking.speech(talk.id, talk.turns.size, n + 1) })
    }

    private fun work(what: suspend () -> Unit) {
        working?.cancel()
        mutable.update { it.copy(busy = true, problem = null) }
        lateinit var mine: Job
        mine = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val problem = try { what(); null } catch (_: NoAnswer) { SILENT } catch (e: Refused) { words(e) }
            if (working === mine) mutable.update { it.copy(busy = false, voice = Voice.IDLE, asking = null, problem = problem ?: it.problem) }
        }
        working = mine
        mine.start()
    }

    private suspend fun <T> patient(what: suspend () -> T): T {
        repeat(PATIENCE) { try { return what() } catch (_: NoAnswer) { delay(againMs) } }
        return what()
    }

    private fun words(e: Refused) = when (e.reason) {
        "no_model" -> "The station has no model to ask. Its owner adds one there, under Models."
        "model_busy" -> "The model is answering someone else. Try again soon."
        "still_answering" -> "It is still answering the last question."
        "discussion_full" -> "This discussion is full. Begin a new one."
        "voice_off" -> "Speech is turned off at the station. Its owner turns it on under Models."
        "voice_busy" -> "The station is busy with someone else’s voice. Try again soon."
        "voice_unavailable" -> "Speech does not work at the station now."
        else -> if (e.status == 404) "The station does not have this discussion any more. Begin a new one." else "The station refused: ${e.detail}"
    }

    companion object {
        const val RATE = 16_000
        private const val LONGEST = 2_000
        private const val PATIENCE = 5
        private const val SILENT = "The station does not answer. Try again."
    }
}
