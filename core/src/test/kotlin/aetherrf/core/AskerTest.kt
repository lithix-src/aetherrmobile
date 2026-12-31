package aetherrf.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AskerTest {
    private val station = SimulatedStation()
    private val login = SimulatedStation.Login("cli_app", "phone-app", "rfc_app", "standalone", Joiner.WANTED).also { station.logins += it }
    private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }.asCoroutineDispatcher())
    private val done = CopyOnWriteArrayList<PageAction>()
    private val voice = MadeUpVoice()
    private val asker = Asker(StationClient(station.url, login.secret, timeoutMs = 700), scope, voice, againMs = 20) { done += it }
    private val now get() = asker.state.value
    @AfterTest fun close() { scope.cancel(); station.close() }

    private fun until(what: String, so: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (!so()) { check(System.nanoTime() < end) { "waited in vain for: $what, at $now" }; Thread.sleep(5) }
    }

    @Test fun `an answer comes with its sources, and what the model made up is marked`() {
        asker.ask("What is on the air?", scan = false)
        until("an answer") { now.talk?.state == "answered" && !now.busy }
        val turn = now.talk!!.turns.single()
        assertEquals("Ten FM stations arrive. The strongest is 39.2 dB above the noise [1], about 12 km away.", turn.parts.joinToString("") { it.text })
        assertEquals(listOf("12 km"), turn.parts.filter { it.kind == "not_found" }.map { it.text })
        assertEquals("Scan", now.talk!!.sources.single().title)
    }

    @Test fun `a second question goes into the same discussion`() {
        for (q in listOf("One?", "Two?")) { asker.ask(q, scan = false); until("an answer") { now.talk?.turns?.lastOrNull()?.question == q && !now.busy } }
        assertEquals(listOf("One?", "Two?"), station.controls.talks.single().turns.map { it.question })
    }

    @Test fun `it says what the model does, and can be stopped`() {
        station.controls.thinks = true
        asker.ask("What?", scan = false)
        until("it thinks") { now.talk?.turns?.last()?.doing != null }
        asker.stop()
        until("the end") { now.talk?.state == "stopped" && !now.busy }
    }

    @Test fun `what uses the radio waits for a press, unless scans were allowed`() {
        asker.ask("Play 94.9", scan = false)
        until("an answer") { !now.busy && now.talk != null }
        assertEquals(false, now.talk!!.turns.last().action!!.starts)
        assertTrue(done.isEmpty())
        asker.ask("Play it", scan = true)
        until("an action") { done.size == 1 }
        assertEquals(94_900_000, done.single().frequency_hz)
    }

    @Test fun `without a model it says so`() {
        station.controls.agent = null
        asker.ask("What?", scan = false)
        until("a problem") { now.problem != null }
        assertTrue("no model" in now.problem!!)
        assertNull(now.talk)
    }

    @Test fun `a question whose reply was lost is asked once`() {
        station.loseReply += "POST /v1/discussions"
        asker.ask("What?", scan = false)
        until("the request") { station.requests.any { it == "POST /v1/discussions" } }
        station.loseReply.clear()
        until("an answer") { now.talk?.state == "answered" }
        assertEquals(1, station.controls.talks.single().turns.size)
    }

    @Test fun `beginning anew deletes the old discussion at the station`() {
        asker.ask("What?", scan = false)
        until("an answer") { now.talk != null && !now.busy }
        asker.anew()
        until("it is gone") { station.controls.talks.isEmpty() }
        assertNull(now.talk)
    }

    @Test fun `what is said becomes a question, and the answer is spoken`() {
        asker.talk()
        until("it listens") { now.voice == Voice.LISTENING }
        asker.said(scan = false)
        until("it speaks") { voice.spoken.size == 2 }
        until("the end") { now.voice == Voice.IDLE }
        assertEquals("what is on the air", now.talk!!.turns.single().question)
        assertTrue(station.controls.talks.single().turns.single().spoken)
    }

    @Test fun `no words are no question`() {
        station.controls.understands = ""
        asker.talk(); asker.said(scan = false)
        until("a problem") { now.problem != null }
        assertTrue(station.controls.talks.isEmpty())
        assertEquals(Voice.IDLE, now.voice)
    }

    @Test fun `closing the microphone sends nothing`() {
        asker.talk()
        asker.quiet()
        assertTrue(voice.closed)
        assertEquals(Voice.IDLE, now.voice)
        assertTrue(station.requests.none { "voice" in it })
    }

    @Test fun `a microphone that does not open says so`() {
        voice.opens = false
        asker.talk()
        assertTrue("microphone" in now.problem!!)
    }
}
