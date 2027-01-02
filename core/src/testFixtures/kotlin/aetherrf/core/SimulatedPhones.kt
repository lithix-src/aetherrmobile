package aetherrf.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * What a made-up station knows of the devices themselves, and what it asks them for. The rules are from internal/mesh/device.go and
 * internal/phones of the station at commit c6b3144.
 */
class SimulatedPhones(private val now: () -> Instant) {
    /** A station on its main can do none of it, one with a list of devices only the first half, and one that asks both. */
    enum class Knows { NOTHING, DEVICES, REQUESTS }
    class Asked(val id: String, val kind: String, val details: String, val tap: Boolean, val by: String, val madeAt: Instant, @Volatile var until: Instant) {
        @Volatile var state = "waiting"
        @Volatile var open = true
        @Volatile var reason: String? = null
        @Volatile var answer: String? = null
        @Volatile var lookedAt: Instant? = null
        @Volatile var firstAt: Instant? = null
        @Volatile var ring = 0
        @Volatile var rang = 0
        val newerThan: Instant = madeAt.minusSeconds(120)
        fun json() = """{"request_id":"$id","kind":"$kind","tap":$tap,"for":"$by","made_at":"$madeAt","until":"$until","$kind":${if (kind == "find") """{"every_seconds":60${if (ring > 0) ""","ring":$ring""" else ""}}""" else details}}"""
    }

    @Volatile var knows = Knows.NOTHING
    @Volatile var trusted = false
    /** The name of the only login that these tests need. */
    @Volatile var name = "whisper"
    /** What an owner asked for, as JSON. */
    @Volatile var less = """{"paused":false,"off":[]}"""
    /** Everything that devices said about themselves, oldest first. */
    val said: MutableList<JsonObject> = java.util.concurrent.CopyOnWriteArrayList()
    val asked = ConcurrentHashMap<String, Asked>()
    /** Each exact place, from a search or from before the battery was empty. */
    val found: MutableList<JsonObject> = java.util.concurrent.CopyOnWriteArrayList()
    val lastPlaces: MutableList<JsonObject> = java.util.concurrent.CopyOnWriteArrayList()
    /** Whether root is on. Without it no phone can be found. */
    @Volatile var root = true
    /** A newer station begins no search after the person refused one, until the phone offered none once. An older one does. */
    @Volatile var holds = false
    @Volatile var refusedAt: Instant? = null
    /** Every answer to a request, as "id state". */
    val replies: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
    /** wait_seconds of each time that a phone came for its requests. */
    val waits: MutableList<Int> = java.util.concurrent.CopyOnWriteArrayList()
    private val lock = ReentrantLock()
    private val more = lock.newCondition()

    fun senses() = said.last()["senses"]!!.jsonArray.associate { it.jsonObject.text("sense")!! to it.jsonObject.text("state")!! }
    fun offers() = said.lastOrNull()?.get("offers")?.jsonArray?.associate { it.jsonObject.text("offer")!! to it.jsonObject.text("how")!! }.orEmpty()

    /** An owner, or the agent for its owner, asks for something. details is what stands in the field of that kind. */
    fun ask(kind: String, details: String = "", by: String = "owner"): Asked = lock.withLock {
        val id = "req_${asked.size + 1}"
        val at = now()
        val how = said.lastOrNull()?.let { offers()[kind] }
        val what = if (kind == "look" && details.isEmpty()) """{"senses":["connection","cellular","wifi","bluetooth"],"newer_than":"${at.minusSeconds(120)}"}""" else details.replace("NEWER", "${at.minusSeconds(120)}")
        Asked(id, kind, what, tap = how != "itself" || !trusted, by, at, at.plusSeconds(3600)).also { asked[id] = it; more.signalAll() }
    }

    /** Root looks for the phone, or lets it ring once more. */
    fun search(ring: Boolean = false): Asked = lock.withLock {
        check(root && trusted && "find" in offers() && refusedAt == null) { "409 invalid_state" }
        val one = asked.values.firstOrNull { it.kind == "find" && it.open } ?: Asked("req_${asked.size + 1}", "find", "", false, "owner", now(), now().plusSeconds(86_400)).also { asked[it.id] = it }
        if (ring) one.ring++
        more.signalAll()
        one
    }

    private fun open() = asked.values.filter { it.open && now().isBefore(it.until) }.sortedWith(compareBy({ it.madeAt }, { it.id }))

    /** null if this station does not know the call. */
    fun answer(line: String, path: String, query: String?, body: () -> JsonObject): Pair<Int, String>? = when {
        knows == Knows.NOTHING || !path.startsWith("/v1/me/device") -> null
        line == "PUT /v1/me/device" -> { check(body()); 200 to if (knows == Knows.REQUESTS) less.dropLast(1) + ""","name":"$name","trusted":$trusted}""" else less }
        knows != Knows.REQUESTS -> null
        line == "PUT /v1/me/device/last-place" -> {
            val at = body()
            if (!root || !trusted || "find" !in offers()) throw SimulatedControls.Problem(409, "invalid_state")
            if (fix(at) > 10) throw SimulatedControls.Problem(409, "invalid_state")
            if (lastPlaces.lastOrNull()?.text("found_at") != at.text("found_at")) lastPlaces += at
            200 to """{"kept_until":"${now().plusSeconds(86_400)}"}"""
        }
        line == "GET /v1/me/device/requests" -> {
            val wait = query?.removePrefix("wait_seconds=")?.toInt() ?: 0
            waits += wait
            lock.withLock { if (wait > 0 && open().none { it.state == "waiting" }) more.await(wait.toLong(), TimeUnit.SECONDS) }
            200 to """{"requests":[${open().joinToString(",") { it.json() }}]}"""
        }
        line.startsWith("POST /v1/me/device/requests/") -> reply(asked[path.substringAfterLast("/")] ?: throw SimulatedControls.Problem(404, "not_found"), body())
        else -> null
    }

    private fun reply(one: Asked, body: JsonObject): Pair<Int, String> {
        val state = body.text("state")
        val lookedAt = body.text("looked_at")?.let(Instant::parse)
        val done = state == "done"
        fun bad(): Nothing = throw SimulatedControls.Problem(400, "invalid_parameter")
        if (!one.open || !now().isBefore(one.until)) { if (one.state == state) return 200 to """{"open":false}"""; throw SimulatedControls.Problem(409, "invalid_state") }
        if ((body.keys - setOf("state", "looked_at", "answer", "reason") - if (one.kind == "find") setOf("found", "rang") else emptySet()).isNotEmpty() || state !in setOf("taken", "done", "refused", "cannot")) bad()
        if ((lookedAt != null) != (one.kind == "look" && done) || lookedAt != null && (lookedAt.isBefore(one.newerThan) || lookedAt.isAfter(now().plusSeconds(120)))) bad()
        if ((body.text("answer") in setOf("yes", "no", "unsure")) != (one.kind == "ask" && done)) bad()
        if ((body.text("reason") in REASONS) != (state == "cannot")) bad()
        val at = body["found"]?.jsonObject?.also { if (state != "taken") bad(); fix(it) }
        if (at != null) { found += at; if (one.firstAt == null) { one.firstAt = now(); one.until = now().plusSeconds(1800) } }
        body.text("rang")?.let { one.rang = it.toInt() }
        replies += "${one.id} $state"
        if (holds && one.kind == "find" && state == "refused") refusedAt = now()
        one.state = state!!; one.open = state == "taken" || one.kind == "find" && body.text("reason") in setOf("location_off", "battery_saver", "screen_off", "try_later"); one.reason = body.text("reason"); one.answer = body.text("answer"); one.lookedAt = lookedAt
        return 200 to if (one.open) """{"open":true,"request":${one.json()}}""" else """{"open":false}"""
    }

    /** Checks an exact place, and returns the battery. */
    private fun fix(at: JsonObject): Int {
        val ok = at.keys == setOf("latitude", "longitude", "accuracy_m", "found_at", "battery_percent") && java.time.Duration.between(Instant.parse(at.text("found_at")), now()).abs().toHours() < 24
        if (!ok) throw SimulatedControls.Problem(400, "invalid_parameter")
        return at.text("battery_percent")!!.toInt()
    }

    private fun check(body: JsonObject) {
        fun bad(): Nothing = throw SimulatedControls.Problem(400, "invalid_parameter")
        if ((body.keys - setOf("kind", "version", "pace_seconds", "paused", "senses") - if (knows == Knows.REQUESTS) setOf("offers") else emptySet()).isNotEmpty()) bad()
        if (body.text("kind") != "app" || body.text("version")?.let { Regex("[0-9]{1,5}(\\.[0-9]{1,5}){0,3}").matches(it) } == false) bad()
        if (body.text("pace_seconds")?.toInt()?.let { it in 1..86_400 } == false) bad()
        body["paused"]?.jsonPrimitive?.boolean
        val senses = body["senses"]?.jsonArray?.map { it.jsonObject } ?: bad()
        if (senses.any { it.text("sense") !in SENSES || it.text("state") !in setOf("on", "off", "cannot") } || senses.distinctBy { it.text("sense") }.size != senses.size) bad()
        val hows = mapOf("look" to setOf("itself", "tap"), "find" to setOf("itself"), "show" to setOf("tap"), "tell" to setOf("itself"), "ask" to setOf("tap"))
        if (body["offers"]?.jsonArray?.any { it.jsonObject.text("how") !in hows[it.jsonObject.text("offer")].orEmpty() } == true) bad()
        said += body
        if ("find" !in offers()) refusedAt = null
    }

    fun close() = lock.withLock { more.signalAll() }
    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.content

    private companion object {
        val SENSES = setOf("connection", "cellular", "wifi", "bluetooth", "signal", "place")
        val REASONS = setOf("screen_off", "no_permission", "sense_off", "location_off", "battery_saver", "not_open", "not_offered", "not_known", "try_later")
    }
}
