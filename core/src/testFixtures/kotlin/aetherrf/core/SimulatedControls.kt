package aetherrf.core

import com.sun.net.httpserver.HttpExchange
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** What a login with more rights can do at a made-up station: refresh, listen, watch and ask. Its sound is a tone, and its television a test card. */
class SimulatedControls(private val now: () -> Instant) {
    class Problem(val status: Int, val code: String, val reason: String? = null) : Exception()
    class Job(val id: String, val key: String, val profile: String, val hz: Long, val owner: String, @Volatile var state: String, @Volatile var recording: Boolean = false, @Volatile var recorded: Double = 0.0, @Volatile var reason: String? = null)
    class Turn(val question: String, @Volatile var state: String, @Volatile var answer: String = "", val spoken: Boolean = false, val operate: Boolean = false)
    class Talk(val id: String, val owner: String, val turns: MutableList<Turn> = CopyOnWriteArrayList())

    /** Recipes by id, with their class. A real station has none for television until someone adds one. */
    val recipes = ConcurrentHashMap(mapOf("fm_baseline" to "spectrum_sweep"))
    @Volatile var television = true
    @Volatile var round: String? = null
    val jobs: MutableList<Job> = CopyOnWriteArrayList()
    val talks: MutableList<Talk> = CopyOnWriteArrayList()
    private val asked = ConcurrentHashMap<String, Talk>()

    /** How many jobs wait before a new one gets its turn. */
    @Volatile var busy = false
    @Volatile var decline: String? = null
    /** Ends the stream of a live session without a word, as a network that breaks. */
    @Volatile var cut = false
    @Volatile var heard = true
    @Volatile var agent: String? = "Maxwell"
    /** The model answers when this is let go. */
    @Volatile var thinks = false
    @Volatile var voice = "ready"
    @Volatile var understands = "what is on the air"

    fun profiles() = """{"profiles":[${recipes.entries.joinToString(",") { (id, kind) -> """{"id":"$id","title":"$id","class":"$kind","max_duration_seconds":60,"source":"config"${if (kind == "spectrum_sweep") ""","spectrum_sweep":{"start_hz":88000000,"stop_hz":108000000,"bin_width_hz":100000,"sweeps":1,"gains":{"lna_gain_db":24,"vga_gain_db":18,"amp_enabled":false,"bias_tee_enabled":false}}""" else ""}}""" }}]}"""
    fun capabilities() = """{"receive_only":true,"permission_levels":[],"profile_classes":[{"class":"spectrum_sweep","available":true},{"class":"broadcast_audio","available":true},{"class":"broadcast_tv","available":$television}]}"""

    fun save(id: String, body: JsonObject): String {
        val kind = body.text("class") ?: throw Problem(400, "invalid_parameter")
        val gains = body[kind]?.jsonObject?.get("gains")?.jsonObject ?: throw Problem(400, "invalid_parameter")
        if (gains["amp_enabled"].toString() != "false" || gains["bias_tee_enabled"].toString() != "false") throw Problem(400, "invalid_parameter")
        recipes[id] = kind
        return """{"id":"$id"}"""
    }

    fun refresh(): String { if (round == null) round = round(2); return round!! }
    fun round(done: Int, state: String = "running") = """{"id":"rfr_1","by":"request","state":"$state","started_at":"${now()}","done":$done,"total":9,"seconds_left":${(9 - done) * 18},"steps":[{"kind":"fm_radio","profile_id":"find-fm-radio","title":"FM radio","state":"${if (state == "running") "running" else "done"}"}]}"""

    /** Everything below /v1/jobs, /v1/discussions and /v1/voice. Returns null if it has answered by itself. */
    fun answer(x: HttpExchange, path: String, who: SimulatedStation.Login, raw: ByteArray): Pair<Int, String>? {
        val parts = path.split("/").drop(2)
        val key = x.requestHeaders.getFirst("Idempotency-Key")
        return when (parts[0]) {
            "jobs" -> jobs(x, parts, who, raw.decodeToString(), key)
            "discussions" -> talks(x, parts, who, raw.decodeToString(), key)
            "voice" -> voice(x.requestMethod, parts, who, raw)
            else -> throw Problem(404, "not_found")
        }
    }

    private fun jobs(x: HttpExchange, parts: List<String>, who: SimulatedStation.Login, raw: String, key: String?): Pair<Int, String>? {
        if (parts.size == 1) {
            needs(who, "submit"); needs(who, "live")
            key?.takeIf { it.length >= 8 } ?: throw Problem(400, "invalid_parameter")
            jobs.firstOrNull { it.key == key }?.let { return 200 to asJson(it) }
            val body = Json.parseToJsonElement(raw).jsonObject
            val profile = body.text("profile_id")!!
            if (!recipes.containsKey(profile) || profile !in who.profiles) throw Problem(403, "forbidden")
            decline?.let { throw Problem(422, "declined", it) }
            val job = Job("job_${jobs.size + 1}", key, profile, body["tune"]!!.jsonObject["frequency_hz"]!!.jsonPrimitive.longOrNull!!, who.id, if (busy) "queued" else "running")
            // One radio does one thing at a time.
            if (jobs.any { it.state == "running" }) job.state = "queued"
            jobs += job
            return 202 to asJson(job)
        }
        val job = jobs.firstOrNull { it.id == parts[1] && (it.owner == who.id || who.kind == "owner") } ?: throw Problem(404, "not_found")
        if (job.state == "queued" && !busy && jobs.none { it.state == "running" }) job.state = "running"
        when (parts.getOrNull(2)) {
            null -> Unit
            "live" -> { if (job.state != "running") throw Problem(409, "invalid_state"); stream(x, job); return null }
            "recording" -> job.recording = "true" in raw
            "finish" -> job.end("succeeded", "live_finished")
            "cancel" -> { needs(who, "cancel"); job.end("cancelled", "cancel_requested") }
        }
        return 200 to asJson(job)
    }

    private fun Job.end(state: String, reason: String) { if (this.state in listOf("queued", "running")) { this.state = state; this.reason = reason } }
    /** Ends the running session as the station would by itself. */
    fun endAll(reason: String) = jobs.filter { it.state == "running" }.forEach { it.end("succeeded", reason) }
    /** The login that these belong to ended. */
    fun endOf(login: String) = jobs.filter { it.owner == login }.forEach { it.end("cancelled", "client_revoked") }
    private fun asJson(one: Job) = """{"id":"${one.id}","kind":"commissioned","live":true,"profile_id":"${one.profile}","requested_at":"${now()}","state":"${one.state}"${one.reason?.let { ""","reason":"$it"""" } ?: ""}}"""

    private fun stream(x: HttpExchange, job: Job) {
        x.responseHeaders.add("Content-Type", "application/x-ndjson")
        x.sendResponseHeaders(200, 0)
        val out = x.responseBody
        fun line(text: String) { out.write((text + "\n").toByteArray()); out.flush() }
        val watch = recipes[job.profile] == "broadcast_tv"
        val tone = ByteArray(32_000 / 5 * 2) { i -> val v = (Math.sin(i / 2 * 2 * Math.PI * 440 / 32_000) * 8000).toInt(); (if (i % 2 == 0) v else v shr 8).toByte() }
        var n = 0
        try {
            while (job.state == "running") {
                if (cut) return
                line(status(job, watch, early = n == 0))
                line("""{"type":"something_new","value":1}""")
                if (watch) {
                    if (n == 0) line("""{"type":"video","first":true,"media_type":"video/mp4","data":"${coded(card[0])}"}""")
                    line("""{"type":"video","first":false,"data":"${coded(card[1 + n % (card.size - 1)])}"}""")
                } else line("""{"type":"audio","data":"${coded(tone)}"}""")
                if (job.recording) job.recorded += 0.2
                n++
                Thread.sleep(40)
            }
            line("""{"type":"end","state":"${job.state}","reason":"${job.reason}"${if (job.state == "succeeded") ""","observation_id":"obs_live"""" else ""}}""")
        } catch (_: java.io.IOException) { // Nobody watches any more.
        }
    }

    private fun status(job: Job, watch: Boolean, early: Boolean): String {
        val said = when {
            early -> ""
            watch -> ""","television":{"channel":25,"frequency_hz":${job.hz},"received":$heard,${if (heard) "" else """"no_picture":"not_readable","""}"snr_db":24,"programs":[{"number":3,"channel":"9.1","name":"MADE-UP","shown":true,"encrypted":false},{"number":4,"channel":"9.2","name":"KIDS","shown":false,"encrypted":false},{"number":5,"channel":"9.3","name":"CLOSED","shown":false,"encrypted":true}],"packets":1,"packets_damaged":0}"""
            else -> ""","station_heard":$heard,"snr_db":31,"stereo_pilot":$heard,"station_text":{"groups":21,"name":"MADE-UP","texts":[{"text":"Old","first_received_at":"${now()}","last_received_at":"${now()}"},{"text":"A song - An artist","title":"A song","artist":"An artist","first_received_at":"${now()}","last_received_at":"${now()}"}]}"""
        }
        return """{"type":"status","job_id":"${job.id}","now":"${now()}","started_at":"${now()}","ends_at":"${now().plusSeconds(3600)}","frequency_hz":${job.hz},"sample_rate_hz":32000$said,"recording":${job.recording},"recorded_seconds":${job.recorded},"skipped":0}"""
    }

    private fun talks(x: HttpExchange, parts: List<String>, who: SimulatedStation.Login, raw: String, key: String?): Pair<Int, String> {
        needs(who, "discuss")
        if (agent == null) throw Problem(409, "invalid_state", "no_model")
        val ask = parts.size == 1 || parts.getOrNull(2) == "questions" && parts.size == 3
        if (ask && x.requestMethod == "POST") asked[key?.takeIf { it.length >= 8 } ?: throw Problem(400, "invalid_parameter")]?.let { return 200 to asJson(it) }
        val talk = if (parts.size == 1) Talk("dis_${talks.size + 1}", who.id).also { talks += it }
            else talks.firstOrNull { it.id == parts[1] && it.owner == who.id } ?: throw Problem(404, "not_found")
        when {
            ask && x.requestMethod == "POST" -> {
                val body = Json.parseToJsonElement(raw).jsonObject
                if (body.text("operate") == "true") needs(who, "submit")
                if (talk.turns.any { it.state == "answering" }) throw Problem(409, "invalid_state", "still_answering")
                talk.turns += Turn(body.text("question")!!, "answering", spoken = body.text("spoken") == "true", operate = body.text("operate") == "true")
                asked[key!!] = talk
                return 202 to asJson(talk)
            }
            parts.getOrNull(2) == "stop" -> talk.turns.last().state = "stopped"
            parts.getOrNull(4) == "speech" -> throw Problem(404, "not_found")
            parts.size == 2 && x.requestMethod == "DELETE" -> { talks -= talk; return 204 to "" }
            else -> talk.turns.last().let { if (it.state == "answering" && !thinks) it.state = "answered" }
        }
        return 200 to asJson(talk)
    }

    private fun asJson(talk: Talk): String {
        val turns = talk.turns.joinToString(",") { t ->
            val play = t.question.startsWith("Play")
            val parts = if (t.state != "answered") "" else if (play) """{"text":"Here it is.","kind":"text"}""" else
                """{"text":"Ten FM stations arrive. The strongest is 39.2 dB above the noise ","kind":"text"},{"text":"[1]","kind":"source","source":1},{"text":", about ","kind":"text"},{"text":"12 km","kind":"not_found"},{"text":" away.","kind":"text"}"""
            val action = if (!play || t.state != "answered") "" else ""","action":{"action":"listen","title":"Listen to MADE-UP, 94.9 MHz","starts":${t.operate},"uses_receiver":true,"player":"audio","frequency_hz":94900000,"profile_id":"listen","name":"MADE-UP"}"""
            """{"question":"${t.question}","depth":"plain","state":"${t.state}","model":"made-up","asked_at":"${now()}","looked_up":true,"proposals":[],"parts":[$parts]${if (t.state == "answering") ""","doing":"Collecting what the station knows"""" else ""}${if (t.spoken && t.state == "answered") ""","spoken":true,"say":["Ten FM stations arrive.","The strongest is 94.9."]""" else ""}$action}"""
        }
        return """{"id":"${talk.id}","about":{},"connection":"model","state":"${talk.turns.last().state}","created_at":"${now()}","updated_at":"${now()}","expires_at":"${now()}","turns":[$turns],"sources":[{"number":1,"title":"Scan","tool":"aetherrf_read_signals","arguments":{},"at":"${now()}","shortened":false}]}"""
    }

    private fun voice(method: String, parts: List<String>, who: SimulatedStation.Login, raw: ByteArray): Pair<Int, String> {
        if (parts.size == 1 && method == "GET") return 200 to """{"state":"$voice","longest_seconds":30,"voices":[],"languages":["en"],"wake_words":[]}"""
        needs(who, "discuss")
        if (voice != "ready") throw Problem(409, "invalid_state", "voice_off")
        // 16-bit, one channel, 16,000 samples each second.
        val head = raw.take(44).toByteArray().also { if (it.size < 44) throw Problem(400, "invalid_parameter") }
        if (head.copyOfRange(0, 4).decodeToString() != "RIFF" || head[22].toInt() != 1 || (head[24].toInt() and 255) + ((head[25].toInt() and 255) shl 8) != 16_000) throw Problem(400, "invalid_parameter")
        return 200 to """{"text":"$understands","seconds":${(raw.size - 44) / 32_000.0}}"""
    }

    /** A sentence as sound, half a second of a tone. */
    fun speech() = wav(ByteArray(16_000) { (it % 40).toByte() }, 16_000)

    private fun needs(who: SimulatedStation.Login, scope: String) { if (who.kind != "owner" && scope !in who.scopes) throw Problem(403, "forbidden") }
    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.content
    private fun coded(data: ByteArray) = Base64.getEncoder().encodeToString(data)

    companion object {
        /** The beginning of a made-up channel, and three pieces of about a second. The station's test program made them. */
        val card: List<ByteArray> by lazy {
            val all = SimulatedControls::class.java.getResourceAsStream("/made-up-television.mp4")!!.readBytes()
            val starts = mutableListOf(0)
            var at = 0
            while (at < all.size) {
                if (all.copyOfRange(at + 4, at + 8).decodeToString() == "moof") starts += at
                at += java.nio.ByteBuffer.wrap(all, at, 4).int
            }
            starts.mapIndexed { i, from -> all.copyOfRange(from, starts.getOrElse(i + 1) { all.size }) }
        }
    }
}
