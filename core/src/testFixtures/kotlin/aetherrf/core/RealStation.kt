package aetherrf.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The station's own test program, with a scripted radio. AETHERRF_TEST_STATION names the built file. */
class RealStation(program: String, vararg more: String) : AutoCloseable {
    private val process = ProcessBuilder(program, "-mode", "simulation", "-television", "-model=agent", "-hears=what is on the air", *more).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    private val ready = Json.parseToJsonElement(process.inputStream.bufferedReader().readLine() ?: error("the station did not start")).jsonObject
    val url = ready.getValue("url").jsonPrimitive.content
    /** The encrypted port with the station's own certificate, with -direct. */
    val direct = ready["phone"]?.jsonPrimitive?.content.orEmpty()
    val ownerSecret = ready.getValue("token").jsonPrimitive.content

    /** Asks as the station's own computer, which always has root. */
    val ownComputer = StationClient(ready["control"]?.jsonPrimitive?.content.orEmpty() + "/owner", null)

    override fun close() { process.destroy(); process.waitFor() }

    companion object { val program: String? = System.getenv("AETHERRF_TEST_STATION")?.takeIf { it.isNotBlank() } }
}
