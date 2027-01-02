package aetherrf.core

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An answer that is not as the contract says is an answer that the app does not know. It never ends the app. */
class OddAnswersTest {
    private class Nobody : Ears { override fun open() = false; override fun close() = ByteArray(0); override suspend fun speak(wav: ByteArray) {}; override fun quiet() {} }

    private fun <T> answers(body: String, status: Int = 200, use: suspend (StationClient) -> T): T = answers(body.toByteArray(), status, use)
    private fun <T> answers(body: ByteArray, status: Int = 200, use: suspend (StationClient) -> T): T {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { x -> runCatching { x.requestBody.readBytes(); x.sendResponseHeaders(status, body.size.toLong()); x.responseBody.use { it.write(body) } } }
        server.start()
        try { return runBlocking { use(StationClient("http://127.0.0.1:${server.address.port}", "made-up", timeoutMs = 5_000)) } } finally { server.stop(0) }
    }
    private fun odd(body: String, use: suspend (StationClient) -> Any?) = assertEquals("unknown_answer", assertFailsWith<Refused> { answers(body, use = use) }.code)

    private fun map(to: String = "2026-12-31T10:00:00Z", positions: String = "") =
        """{"to":"$to","positions":[$positions],"known":false,"looked":{"aircraft":{"records":1,"senders":1,"with_position":1},"ships":{"records":0,"senders":0,"with_position":0}}}"""

    @Test fun `a time that is none is not known`() {
        odd(map(to = "yesterday")) { MapReader(it, "phone-1").read() }
        odd(map(to = "+999999999-01-01T00:00:00Z")) { MapReader(it, "phone-1").read() }
        odd("""{"as_of":"soon","kinds":[]}""") { it.here() }
        odd("""{"as_of":"2026-12-31T10:00:00Z","looked_at":"soon","kinds":[]}""") { it.here() }
        odd("""{"id":"d","state":"answered","turns":[],"sources":[{"number":1,"title":"x","at":"soon"}]}""") { Asking(it).read("d") }
        odd("""{"signals":[{"frequency_hz":1,"title":"x","station":{"state":"found"},"sources":[{"source_id":"s","state":"found","basis":"measured","found_at":"soon"}]}]}""") { it.elsewhere() }
        odd("""{"kinds":[{"type":"fm","title":"x","summary":"","channels":[{"frequency_hz":1,"title":"x","detected_by":[{"by":"source","name":"x","state":"found","source_id":"s","found_at":"soon"}]}]}]}""") { json.decode<Channels>(it.get("/")) }
    }

    @Test fun `a position that is nowhere is left out`() {
        fun at(latitude: String) = """{"aircraft":{"latitude":$latitude,"longitude":0,"position_at":"2026-12-31T10:00:00Z"}}"""
        assertEquals(1, answers(map(positions = "${at("1e300")},${at("51.48")}")) { MapReader(it, "phone-1").read() }.senders.size)
    }

    @Test fun `a request whose time cannot be read is not carried out`() {
        odd("""{"requests":[{"request_id":"r","kind":"look","until":"soon"}]}""") {
            val clock = HandClock()
            val part = SimulatedStation { clock.instant() }.use { station ->
                station.phones.knows = SimulatedPhones.Knows.REQUESTS
                Participation(StationClient(station.url, station.owner.secret), "phone-1", "My phone", MadeUpSenses(clock), clock, offers = Offers(ask = true)).also { it.round(true) }
            }
            Requests(it, part, clock, { Offers(ask = true) }, { emptySet() }, { true }).fetch()
        }
    }

    @Test fun `an endless answer is not read to its end`() {
        val much = ByteArray(StationClient.MOST_BYTES + 1) { 'a'.code.toByte() }
        assertEquals("unknown_answer", assertFailsWith<Refused> { answers(much) { it.bytes("/") } }.code)
        assertEquals("unknown_answer", assertFailsWith<Refused> { answers(much) { it.lines("/").toList() } }.code)
        assertEquals(listOf("one", "two"), answers("one\ntwo") { it.lines("/").toList() })
    }

    @Test fun `a refusal in another form is still one`() {
        val e = assertFailsWith<Refused> { answers("""{"code":{"a":1},"detail":["b"]}""", status = 409) { it.me() } }
        assertEquals("http_409", e.code)
    }

    @Test fun `an answer nested without end is not known`() = odd("""{"x":""" + "[".repeat(200_000)) { it.me() }

    @Test fun `a discussion without a turn is a problem that can be read`() {
        val shown = answers("""{"id":"d","state":"answered","turns":[]}""") { station ->
            val asker = Asker(station, CoroutineScope(Dispatchers.Default), Nobody()) { }
            asker.ask("What is here?", scan = false)
            while (asker.state.value.busy) delay(10)
            asker.state.value
        }
        assertNotNull(shown.problem)
    }

    @Test fun `boxes in boxes without end are no video`() {
        val n = 200_000
        val deep = ByteArrayOutputStream().also { out -> for (i in 0 until n) { out.write(ByteBuffer.allocate(4).putInt((n - i) * 8).array()); out.write("moof".toByteArray()) } }.toByteArray()
        assertNull(Fragments.from(deep, deep))
    }

    @Test fun `only sound that a phone can play is passed on`() {
        for (rate in listOf(8_000, 48_000)) assertTrue(playable(rate))
        for (rate in listOf(Int.MIN_VALUE, 0, 1, Int.MAX_VALUE)) assertFalse(playable(rate))
    }
}
