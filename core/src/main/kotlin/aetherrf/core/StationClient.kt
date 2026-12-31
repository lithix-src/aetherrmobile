package aetherrf.core

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The station understood, and said no. */
class Refused(val status: Int, val code: String, val detail: String) : Exception(code)

/** Nobody knows whether the station got the request. badCertificate: something answered, and could not prove to be it. */
class NoAnswer(val badCertificate: Boolean = false) : Exception("no answer")

@Serializable
data class Me(val client_id: String, val name: String, val kind: String, val scopes: List<String> = emptyList(), val profiles: List<String> = emptyList())

@Serializable
data class Client(val id: String, val name: String, val state: String)

@Serializable
private data class Clients(val clients: List<Client>)

@Serializable
private data class Enroll(val name: String, val kind: String, val scopes: List<String>, val profiles: List<String>)

@Serializable
private data class Enrolled(val secret: String)

@Serializable
private data class TakePart(val name: String, val kind: String)

/** The calls of the station's API that the app uses. It follows no redirect, so a login goes only to its own station. */
class StationClient(base: String, private val secret: String?, timeoutMs: Long = 10_000) {
    private val base = base.trimEnd('/')
    private val http = shared.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()

    /** Returns how long the station took to answer, in milliseconds. */
    suspend fun health(): Long {
        val began = System.nanoTime()
        call("GET", "/v1/health")
        return (System.nanoTime() - began) / 1_000_000
    }

    suspend fun me(): Me = json.decode(call("GET", "/v1/me"))
    suspend fun clients(): List<Client> = json.decode<Clients>(call("GET", "/v1/admin/clients")).clients
    suspend fun revoke(clientId: String) { call("POST", "/v1/admin/clients/$clientId/revoke", "") }

    /** Makes a login for one program, and returns its secret. */
    suspend fun enroll(name: String, scopes: Set<String>, profiles: List<String>): String =
        json.decode<Enrolled>(call("POST", "/v1/admin/clients", json.encodeToString(Enroll(name, "standalone", scopes.sorted(), profiles)))).secret

    suspend fun takePart(id: String, name: String) { call("PUT", "/v1/mesh/sources/$id", json.encodeToString(TakePart(name, "phone"))) }
    suspend fun report(id: String, report: Report) { call("POST", "/v1/mesh/sources/$id/reports", json.encodeToString(report)) }

    /** Ends the source and deletes everything that it reported. */
    suspend fun leave(id: String) { call("DELETE", "/v1/mesh/sources/$id") }

    internal suspend fun get(path: String): String = call("GET", path)

    private suspend fun call(method: String, path: String, body: String? = null): String {
        val request = Request.Builder().url(base + path).apply {
            method(method, body?.let { typed(it) })
            secret?.let { header("Authorization", "Bearer $it") }
        }.build()
        val (status, text) = http.newCall(request).await()
        if (status in 200..299) return text
        val problem = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
        throw Refused(status, problem.text("code") ?: "http_$status", problem.text("detail") ?: "The station answered with $status.")
    }

    private fun typed(body: String): RequestBody = body.toRequestBody(type)
    private fun JsonObject?.text(name: String) = this?.get(name)?.jsonPrimitive?.contentOrNull

    private suspend fun Call.await(): Pair<Int, String> = suspendCancellableCoroutine { wait ->
        wait.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            // The message of e can name the address, so it goes no further.
            override fun onFailure(call: Call, e: IOException) = wait.resumeWithException(NoAnswer(badCertificate = e is SSLException))
            override fun onResponse(call: Call, response: Response) {
                val answer = try {
                    response.use { it.code to it.body.string() }
                } catch (_: IOException) {
                    return wait.resumeWithException(NoAnswer())
                }
                wait.resume(answer)
            }
        })
    }

    companion object {
        private val type = "application/json".toMediaType()
        private val shared = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    }
}

@OptIn(ExperimentalSerializationApi::class)
internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** An answer that cannot be read is a station that this app does not know. */
internal inline fun <reified T> Json.decode(text: String): T = try {
    decodeFromString<T>(text)
} catch (_: SerializationException) {
    throw Refused(200, "unknown_answer", "The station answered in a way that this app does not know.")
}
