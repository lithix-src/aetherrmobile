package aetherrf.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A made-up station that answers as the contract says. Everything it receives is made up too.
 * The tests in StationContract also run against the station's own program, so the two cannot drift apart.
 */
class SimulatedStation(certificate: HeldCertificate? = null, private val now: () -> Instant = Instant::now) : AutoCloseable {
    companion object {
        /** The folder with the map of a real station, for the picture in the README. Without it there is a tiny made-up one. */
        val map: String? = System.getenv("AETHERRF_MAP")?.takeIf { it.isNotBlank() }
        private fun mapFile(name: String) = if (map != null) java.io.File(map, name).takeIf { it.isFile }?.readText() else SimulatedStation::class.java.getResource("/map/$name")?.readText()
    }

    /** With a code, nobody has a secret yet: [secret] is empty, and [hash] is what the device set. */
    class Login(val id: String, val name: String, val secret: String, val kind: String, val scopes: Set<String>, @Volatile var active: Boolean = true, val profiles: List<String> = listOf("fm_baseline"),
        val code: String? = null, val codeUntil: Instant? = null) {
        @Volatile var hash: String? = secret.takeIf { it.isNotEmpty() }?.let(::sha256)
    }
    class Source(val id: String, var name: String, val owner: String, val reports: MutableList<JsonObject> = CopyOnWriteArrayList())
    class Refusal(val status: Int, val code: String, val retryAfter: Int? = null)

    val owner = Login("cli_owner", "phone-20261231-120000", "rfc_owner", "owner", setOf("audit", "cancel", "manage", "observe", "submit"))
    val logins: MutableList<Login> = CopyOnWriteArrayList(listOf(owner))
    val sources = java.util.concurrent.ConcurrentHashMap<String, Source>()

    /** Method and path of every request, in order. */
    val requests: MutableList<String> = CopyOnWriteArrayList()
    /** The same with what stands after the path, for those that have it. */
    val queries: MutableList<String> = CopyOnWriteArrayList()

    /** Refuses requests whose "METHOD /path" starts with the key. */
    val refuse = java.util.concurrent.ConcurrentHashMap<String, Refusal>()

    /** Acts on these requests, and then closes the connection without an answer. */
    val loseReply: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** A station from before one-time codes. It does not know the calls for them. */
    @Volatile var knowsCodes = true

    @Volatile var lateMs = 0L
    @Volatile var silent = false
    @Volatile var radio = SimulatedRadio()
    val controls = SimulatedControls(now)
    /** What it asks of devices. It knows nothing of that unless a test says so, as the stations before it. */
    val phones = SimulatedPhones(now)

    private val stopping = CountDownLatch(1)
    private val threads = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    private val at = InetSocketAddress("127.0.0.1", 0)
    private val server = (if (certificate == null) HttpServer.create(at, 0) else HttpsServer.create(at, 0).apply {
        httpsConfigurator = HttpsConfigurator(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext())
    }).apply {
        executor = threads
        createContext("/") { it.use(::answer) }
        start()
    }
    val url = "http${if (certificate == null) "" else "s"}://127.0.0.1:${server.address.port}"

    /** What an owner does under “Add a device”. Returns the code, which works once. */
    fun invite(vararg scopes: String, kind: String = "standalone"): String {
        val code = "rfc_once_made_up_${logins.size}"
        logins += Login("cli_${logins.size}", "device-${logins.size}", "", kind, scopes.toSet(), profiles = if ("submit" in scopes) listOf("finder") + controls.recipes.keys else emptyList(),
            code = code, codeUntil = now().plusSeconds(900))
        return code
    }

    fun reports(id: String) = sources.getValue(id).reports

    private class Problem(val status: Int, val code: String, val detail: String = code, val reason: String? = null, val retryAfter: Int? = null) : Exception()

    private fun answer(x: HttpExchange) {
        val path = x.requestURI.path
        val line = "${x.requestMethod} $path"
        requests += line
        x.requestURI.query?.let { queries += "$path?$it" }
        if (silent) return
        if (lateMs > 0) stopping.await(lateMs, TimeUnit.MILLISECONDS)
        val (status, body) = try {
            refuse.entries.firstOrNull { line.startsWith(it.key) }?.let { throw Problem(it.value.status, it.value.code, retryAfter = it.value.retryAfter) }
            try { route(x, line, path) } catch (e: SimulatedControls.Problem) { throw Problem(e.status, e.code, reason = e.reason) } ?: return
        } catch (e: Problem) {
            e.retryAfter?.let { x.responseHeaders.add("Retry-After", it.toString()) }
            e.status to buildJsonObject {
                put("type", JsonPrimitive("about:blank")); put("title", JsonPrimitive(e.code)); put("status", JsonPrimitive(e.status))
                put("code", JsonPrimitive(e.code)); put("detail", JsonPrimitive(e.detail)); e.reason?.let { put("reason", JsonPrimitive(it)) }
            }
        }
        if (loseReply.any { line.startsWith(it) }) return
        val raw = body?.toString()?.toByteArray()
        x.responseHeaders.add("Content-Type", if (status < 400) "application/json" else "application/problem+json")
        x.sendResponseHeaders(status, raw?.size?.toLong() ?: -1)
        raw?.let { x.responseBody.write(it) }
    }

    private fun route(x: HttpExchange, line: String, path: String): Pair<Int, JsonElement?>? {
        if (line == "GET /v1/health") return 200 to json("""{"status":"ok","version":"simulated"}""")
        val secret = x.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")
        val raw = x.requestBody.readBytes()
        val body = raw.decodeToString()
        if (knowsCodes && line == "POST /v1/me/secret") logins.firstOrNull { it.code != null && it.code == secret }?.let { return 200 to useCode(it, parse(body)) }
        val who = logins.firstOrNull { it.active && secret != null && it.hash == sha256(secret) } ?: throw Problem(401, "unauthenticated", "no valid credential")
        return when {
            line == "GET /v1/me" -> { needs(who, "observe"); 200 to me(who) }
            knowsCodes && line == "POST /v1/me/secret" -> throw Problem(403, "forbidden")
            knowsCodes && line == "POST /v1/me/revoke" -> 200 to end(who)
            line == "POST /v1/admin/clients" -> 201 to enroll(who, parse(body))
            line == "GET /v1/admin/clients" -> { ownerOnly(who); 200 to buildJsonObject { put("clients", JsonArray(logins.map(::client))) } }
            path.startsWith("/v1/admin/clients/") && path.endsWith("/revoke") -> 200 to revoke(who, path.split("/")[4])
            path.startsWith("/v1/me/device") -> phones.answer(line, path, x.requestURI.query) { needs(who, "report"); parse(body) }?.let { (status, text) -> status to json(text) } ?: throw Problem(404, "not_found")
            path.startsWith("/v1/mesh/sources/") -> { needs(who, "report"); mesh(x.requestMethod, who, path, body) }
            path == "/v1/refresh" -> {
                needs(who, if (x.requestMethod == "GET") "observe" else "submit")
                if (x.requestMethod == "POST") { if (who.kind != "owner" && "finder" !in who.profiles) throw Problem(403, "forbidden"); controls.refresh() }
                if (x.requestMethod == "DELETE") controls.round = controls.round(3, "ended")
                (if (x.requestMethod == "POST") 202 else 200) to json(radio.shows?.refresh(now(), controls.round) ?: throw Problem(404, "not_found"))
            }
            line == "GET /v1/profiles" -> 200 to json(controls.profiles())
            line == "GET /v1/capabilities" -> 200 to json(controls.capabilities())
            path.startsWith("/v1/admin/profiles/") && x.requestMethod == "PUT" -> { ownerOnly(who); 200 to json(controls.save(path.substringAfterLast("/"), parse(body))) }
            path.endsWith("/speech") -> { needs(who, "discuss"); bytes(x, controls.speech()); null }
            listOf("/v1/jobs", "/v1/discussions", "/v1/voice").any(path::startsWith) -> controls.answer(x, path, who, raw)?.let { (status, text) -> status to text.takeIf { it.isNotEmpty() }?.let(::json) }
            line == "GET /v1/mesh" -> { needs(who, "observe"); 200 to json(radio.shows?.mesh(now(), sources.values, places = who.kind == "owner" || "locate" in who.scopes) ?: throw Problem(404, "not_found")) }
            line == "GET /v1/station/place" -> { needs(who, "locate"); 200 to json(radio.shows?.stationPlace(now()) ?: throw Problem(404, "not_found")) }
            path.startsWith("/assets/map/") -> 200 to json(mapFile(path.substringAfterLast("/")) ?: throw Problem(404, "not_found"))
            x.requestMethod == "GET" -> { needs(who, "observe"); 200 to json(radio.answer(path, now()) ?: throw Problem(404, "not_found")) }
            else -> throw Problem(404, "not_found")
        }
    }

    private fun bytes(x: HttpExchange, data: ByteArray) { x.responseHeaders.add("Content-Type", "audio/wav"); x.sendResponseHeaders(200, data.size.toLong()); x.responseBody.write(data) }
    private fun needs(who: Login, scope: String) { if (who.kind != "owner" && scope !in who.scopes) throw Problem(403, "forbidden") }
    private fun ownerOnly(who: Login) { if (who.kind != "owner") throw Problem(403, "forbidden") }

    private fun me(who: Login) = buildJsonObject {
        put("client_id", JsonPrimitive(who.id)); put("kind", JsonPrimitive(who.kind)); put("local", JsonPrimitive(false)); put("name", JsonPrimitive(who.name))
        put("profiles", JsonArray(who.profiles.map(::JsonPrimitive))); put("scopes", JsonArray(who.scopes.sorted().map(::JsonPrimitive)))
        controls.agent?.takeIf { who.kind == "owner" || "discuss" in who.scopes }?.let { put("discuss", json("""{"agent_name":"$it","looks_live":false,"connections":[{"name":"model","model":"made-up"}]}""")) }
    }

    private fun client(one: Login) = buildJsonObject {
        put("id", JsonPrimitive(one.id)); put("name", JsonPrimitive(one.name)); put("kind", JsonPrimitive(one.kind))
        put("state", JsonPrimitive(if (one.active) "active" else "revoked")); put("scopes", JsonArray(one.scopes.sorted().map(::JsonPrimitive))); put("profiles", JsonArray(one.profiles.map(::JsonPrimitive)))
    }

    private fun enroll(who: Login, body: JsonObject): JsonElement {
        ownerOnly(who)
        known(body, *listOfNotNull("name", "kind", "scopes", "profiles", "one_time".takeIf { knowsCodes }).toTypedArray())
        val name = body.text("name").orEmpty()
        if (!Regex("[a-z][a-z0-9_-]{0,62}").matches(name)) throw Problem(400, "invalid_parameter", "name must be a lowercase slug")
        if (body["profiles"] == null || !knowsCodes && body["profiles"]!!.jsonArray.isEmpty()) throw Problem(400, "invalid_parameter", "profiles must name at least one")
        if (logins.any { it.active && it.name == name }) throw Problem(409, "invalid_state", "an active client already has this name")
        val once = body.text("one_time") == "true"
        val secret = "rfc_${if (once) "once_" else ""}made_up_${logins.size}"
        val fresh = Login("cli_${logins.size}", name, if (once) "" else secret, body.text("kind")!!, body["scopes"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet(),
            profiles = body["profiles"]!!.jsonArray.map { it.jsonPrimitive.content }, code = secret.takeIf { once }, codeUntil = now().plusSeconds(900).takeIf { once })
        logins += fresh
        return JsonObject(client(fresh) + ("secret" to JsonPrimitive(secret)))
    }

    private fun useCode(one: Login, body: JsonObject): JsonElement {
        known(body, "secret_sha256")
        val hash = body.text("secret_sha256")?.takeIf { Regex("[0-9a-f]{64}").matches(it) } ?: throw Problem(400, "invalid_parameter")
        when {
            hash == sha256(one.code!!) -> throw Problem(400, "invalid_parameter")
            one.hash == hash && one.active -> Unit
            one.hash != null -> throw Problem(410, "code_used")
            !one.active || !one.codeUntil!!.isAfter(now()) -> throw Problem(410, "code_expired")
            else -> one.hash = hash
        }
        return client(one)
    }

    private fun revoke(who: Login, id: String): JsonElement {
        ownerOnly(who)
        val one = logins.firstOrNull { it.id == id } ?: throw Problem(404, "not_found")
        return end(one)
    }

    private fun end(one: Login): JsonElement {
        one.active = false
        if (knowsCodes) sources.values.removeAll { it.owner == one.id }
        controls.endOf(one.id)
        return client(one)
    }

    private fun mesh(method: String, who: Login, path: String, raw: String): Pair<Int, JsonElement?> {
        val parts = path.split("/")
        val id = parts[4]
        val source = sources[id]
        if (source != null && source.owner != who.id && who.kind != "owner") throw Problem(403, "forbidden", "this source belongs to another login")
        return when {
            parts.size == 5 && method == "PUT" -> {
                val body = parse(raw)
                known(body, "name", "kind", "simulated")
                if (body.text("name").orEmpty().length !in 1..40) throw Problem(400, "invalid_parameter", "name must have 1 to 40 characters")
                if (source == null && (sources.size >= 16 || knowsCodes && who.kind != "owner" && "observe" !in who.scopes && sources.values.any { it.owner == who.id })) throw Problem(409, "invalid_state")
                200 to asJson(sources.getOrPut(id) { Source(id, "", who.id) }.also { it.name = body.text("name")!! })
            }
            source == null -> throw Problem(404, "not_found")
            parts.size == 5 && method == "DELETE" -> { sources.remove(id); 204 to null }
            parts.size == 6 && method == "POST" -> {
                val body = parse(raw)
                MeshRules.check(body, now())?.let { throw Problem(400, "invalid_parameter", it) }
                source.reports += body
                200 to asJson(source)
            }
            else -> throw Problem(405, "method_not_allowed")
        }
    }

    private fun asJson(one: Source) = json("""{"id":"${one.id}","name":"${one.name}","kind":"phone","state":"${if (one.reports.isEmpty()) "waiting" else "reporting"}",
        "simulated":true,"since":"${now()}","findings":${one.reports.size}}""")

    private fun known(body: JsonObject, vararg names: String) {
        (body.keys - names.toSet()).firstOrNull()?.let { throw Problem(400, "invalid_parameter", "unknown field $it") }
    }

    private fun parse(raw: String) = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { throw Problem(400, "invalid_parameter") }
    private fun json(raw: String) = Json.parseToJsonElement(raw)
    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.content

    override fun close() {
        controls.endAll("station_stopping")
        phones.close()
        stopping.countDown()
        server.stop(0)
        threads.shutdownNow()
    }
}

private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
