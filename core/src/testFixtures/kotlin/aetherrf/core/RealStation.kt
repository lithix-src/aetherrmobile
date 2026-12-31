package aetherrf.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The station's own test program, with a scripted radio. AETHERRF_TEST_STATION names the built file. */
class RealStation(program: String) : AutoCloseable {
    private val process = ProcessBuilder(program, "-mode", "simulation", "-television", "-model=agent", "-hears=what is on the air").redirectError(ProcessBuilder.Redirect.DISCARD).start()
    private val ready = Json.parseToJsonElement(process.inputStream.bufferedReader().readLine() ?: error("the station did not start")).jsonObject
    val url = ready.getValue("url").jsonPrimitive.content
    val ownerSecret = ready.getValue("token").jsonPrimitive.content

    override fun close() { process.destroy(); process.waitFor() }

    companion object { val program: String? = System.getenv("AETHERRF_TEST_STATION")?.takeIf { it.isNotBlank() } }
}
