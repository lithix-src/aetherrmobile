package aetherrf.core

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The station understood, and said no. */
class Refused(val status: Int, val code: String, val detail: String, val reason: String? = null, val waitSeconds: Long? = null) : Exception(code)

/** Nobody knows whether the station got the request. badCertificate: something answered, and could not prove to be it. */
class NoAnswer(val badCertificate: Boolean = false) : Exception("no answer")

@Serializable
data class Me(val client_id: String, val name: String, val kind: String, val scopes: List<String> = emptyList(), val profiles: List<String> = emptyList(), val discuss: Discuss? = null) {
    /** Only there if this login may ask a model, and the owner has chosen one. */
    @Serializable data class Discuss(val agent_name: String = "")
}

@Serializable
data class Client(val id: String, val name: String, val state: String, val kind: String = "", val scopes: List<String> = emptyList())

@Serializable
private data class Clients(val clients: List<Client>)

@Serializable
private data class Enroll(val name: String, val kind: String, val scopes: List<String>, val profiles: List<String>)

@Serializable
private data class Enrolled(val secret: String)

@Serializable
private data class NewSecret(val secret_sha256: String)

@Serializable
private data class TakePart(val name: String, val kind: String)

/**
 * The calls of the station's API that the app uses. It follows no redirect, so a login goes only to its own station.
 * With a certificate, given as its SHA-256, it talks only to a station that has exactly this one.
 */
class StationClient(base: String, private val secret: String?, private val timeoutMs: Long = 10_000, certificate: String? = null) {
    private val base = base.trimEnd('/')
    // The station says how it is every second while someone watches.
    private val quietMs = minOf(timeoutMs, 10_000)
    private val secure = certificate?.let(OneCertificate::client) ?: OneCertificate.shared
    private val http = secure.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()

    /** Returns how long the station took to answer, in milliseconds. */
    suspend fun health(): Long {
        val began = System.nanoTime()
        call("GET", "/v1/health")
        return (System.nanoTime() - began) / 1_000_000
    }

    suspend fun me(): Me = json.decode(call("GET", "/v1/me"))
    suspend fun clients(): List<Client> = json.decode<Clients>(call("GET", "/v1/admin/clients")).clients
    suspend fun revoke(clientId: String) { call("POST", "/v1/admin/clients/$clientId/revoke", "") }

    /** Swaps the one-time code, which this client has, for a secret. The station gets only the SHA-256 of it. */
    suspend fun useCode(secret: String): Client = json.decode(call("POST", "/v1/me/secret", json.encodeToString(NewSecret(sha256(secret.toByteArray())))))

    /** Ends the login of this client, and deletes what it reported. */
    suspend fun endOwnLogin() { call("POST", "/v1/me/revoke", "") }

    /** Makes a login for one program, and returns its secret. */
    suspend fun enroll(name: String, scopes: Set<String>, profiles: List<String>): String =
        json.decode<Enrolled>(call("POST", "/v1/admin/clients", json.encodeToString(Enroll(name, "standalone", scopes.sorted(), profiles)))).secret

    suspend fun takePart(id: String, name: String) { call("PUT", "/v1/mesh/sources/$id", json.encodeToString(TakePart(name, "phone"))) }
    suspend fun report(id: String, report: Report) { call("POST", "/v1/mesh/sources/$id/reports", json.encodeToString(report)) }

    /** Ends the source and deletes everything that it reported. */
    suspend fun leave(id: String) { call("DELETE", "/v1/mesh/sources/$id") }

    /** longerMs is how long the station may take on purpose, beside the usual time. */
    internal suspend fun get(path: String, longerMs: Long = 0): String = if (longerMs == 0L) call("GET", path) else send("GET", path, null, null, longerMs + timeoutMs).readUtf8()
    internal suspend fun bytes(path: String): ByteArray = send("GET", path, null, null, SLOW_MS).readByteArray()

    /** With a key, the station does the same request only once, however often it comes. */
    internal suspend fun post(path: String, body: String = "", key: String? = null): String = call("POST", path, body, key)
    internal suspend fun put(path: String, body: String): String = call("PUT", path, body)
    internal suspend fun delete(path: String): String = call("DELETE", path)
    internal suspend fun wav(path: String, data: ByteArray): String = send("POST", path, data.toRequestBody(wavType), null, SLOW_MS).readUtf8()

    private suspend fun call(method: String, path: String, body: String? = null, key: String? = null): String =
        send(method, path, body?.toRequestBody(type), key).readUtf8()

    private fun request(method: String, path: String, body: RequestBody?, key: String?) = Request.Builder().url(base + path).apply {
        method(method, body)
        secret?.let { header("Authorization", "Bearer $it") }
        key?.let { header("Idempotency-Key", it) }
    }.build()

    private suspend fun send(method: String, path: String, body: RequestBody?, key: String?, timeoutMs: Long? = null): Buffer {
        val client = if (timeoutMs == null) http else http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val (response, answer) = client.newCall(request(method, path, body, key)).await()
        if (response.isSuccessful) return answer
        throw refused(response, answer.readUtf8())
    }

    /** Follows an answer that goes on, line by line. It ends with NoAnswer if nothing comes for a while, and with the last line otherwise. */
    internal fun lines(path: String): Flow<String> = callbackFlow {
        val call = secure.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(quietMs, TimeUnit.MILLISECONDS).build().newCall(request("GET", path, null, null))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { close(NoAnswer(badCertificate = e is SSLException)) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        val from = it.body.source()
                        if (it.code !in 200..299) { close(refused(it, from.all().readUtf8())); return }
                        while (true) {
                            if (from.indexOf('\n'.code.toByte(), 0, MOST_BYTES.toLong()) < 0 && from.buffer.size >= MOST_BYTES) throw unknown()
                            trySendBlocking(from.readUtf8Line() ?: break).onFailure { return }
                        }
                    }
                    close()
                } catch (_: IOException) { close(NoAnswer()) } catch (e: Refused) { close(e) }
            }
        })
        awaitClose { call.cancel() }
    }

    private fun refused(response: Response, text: String): Refused {
        val status = response.code
        val problem = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
        return Refused(status, problem.text("code") ?: "http_$status", problem.text("detail") ?: "The station answered with $status.", problem.text("reason"),
            response.header("Retry-After")?.toLongOrNull()?.coerceAtLeast(0))
    }

    private fun JsonObject?.text(name: String) = (this?.get(name) as? JsonPrimitive)?.contentOrNull

    /** All of an answer, as long as it is no longer than one can be. */
    private fun BufferedSource.all() = Buffer().also { while (read(it, 8_192) >= 0) if (it.size > MOST_BYTES) throw unknown() }

    private suspend fun Call.await(): Pair<Response, Buffer> = suspendCancellableCoroutine { wait ->
        wait.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            // The message of e can name the address, so it goes no further.
            override fun onFailure(call: Call, e: IOException) = wait.resumeWithException(NoAnswer(badCertificate = e is SSLException))
            override fun onResponse(call: Call, response: Response) {
                val answer = try {
                    response.use { it to it.body.source().all() }
                } catch (_: IOException) {
                    return wait.resumeWithException(NoAnswer())
                } catch (e: Refused) {
                    return wait.resumeWithException(e)
                }
                wait.resume(answer)
            }
        })
    }

    companion object {
        /** No answer, and no piece of a video, is nearly as long. */
        internal const val MOST_BYTES = 16 * 1024 * 1024
        private const val SLOW_MS = 60_000L // The model of the speech program needs its time.
        private val type = "application/json".toMediaType()
        private val wavType = "audio/wav".toMediaType()
    }
}

@OptIn(ExperimentalSerializationApi::class)
internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** An answer that cannot be read is a station that this app does not know. */
internal inline fun <reified T> Json.decode(text: String): T = try {
    decodeFromString<T>(text)
} catch (_: SerializationException) {
    throw unknown()
}

internal fun unknown() = Refused(200, "unknown_answer", "The station answered in a way that this app does not know.")
