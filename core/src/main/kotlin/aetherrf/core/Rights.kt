package aetherrf.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

/** What this login may do at the station beside reading and reporting. The app offers nothing else, and the station checks it again. */
data class Rights(
    val refresh: Boolean = false,
    /** Whether the agent may start scans for a question. */
    val scan: Boolean = false,
    val cancel: Boolean = false,
    /** The recipes to listen and to watch with, or null. */
    val listen: String? = null,
    val watch: String? = null,
    /** Whether there is an agent to ask. */
    val ask: Boolean = false,
    /** Whether this login could ask if the owner had chosen a model. */
    val mayAsk: Boolean = false,
    val agent: String = "",
)

private const val AUDIO = "broadcast_audio"
private const val TELEVISION = "broadcast_tv"

suspend fun StationClient.rights(): Rights = coroutineScope {
    val me = async { me() }
    val profiles = async { json.decode<Profiles>(get("/v1/profiles")).profiles }
    val who = me.await()
    fun may(scope: String) = who.kind == "owner" || scope in who.scopes
    val mine = profiles.await().filter { who.kind == "owner" || it.id in who.profiles }
    fun play(kind: String) = mine.firstOrNull { it.`class` == kind }?.id.takeIf { may("submit") && may("live") }
    Rights(
        refresh = may("submit") && (who.kind == "owner" || Joiner.FINDER in who.profiles), scan = may("submit"), cancel = may("cancel"), listen = play(AUDIO), watch = play(TELEVISION),
        ask = who.discuss != null, mayAsk = "discuss" in who.scopes, agent = who.discuss?.agent_name.orEmpty(),
    )
}

/**
 * The recipes that listening and watching need, for the owner's login of a code. A station has none for television until someone
 * adds one, and its own page adds it with the first press. So the app adds what is missing, with the same values.
 */
internal suspend fun StationClient.recipesToPlay(): List<String> {
    val there = try { json.decode<Profiles>(get("/v1/profiles")).profiles } catch (_: Refused) { return emptyList() }
    val able = try { json.decode<Capabilities>(get("/v1/capabilities")).profile_classes.filter { it.available }.map { it.`class` } } catch (_: Refused) { emptyList() }
    // The gains that the station already measures with, or its own usual ones. Never the amplifier or the bias-tee.
    val gains = there.firstNotNullOfOrNull { it.spectrum_sweep?.gains }.let { Gains(it?.lna_gain_db ?: 16, it?.vga_gain_db ?: 20) }
    suspend fun recipe(kind: String, id: String, body: Recipe): String? {
        there.firstOrNull { it.`class` == kind }?.let { return it.id }
        if (kind !in able || there.any { it.id == id }) return null
        return try { put("/v1/admin/profiles/$id", json.encodeToString(body)); id } catch (_: Refused) { null }
    }
    return listOfNotNull(
        recipe(AUDIO, "listen", Recipe("Listen to a broadcast", AUDIO, broadcast_audio = Tuned(98_100_000, 30, gains))),
        recipe(TELEVISION, "watch", Recipe("Watch television", TELEVISION, broadcast_tv = Tuned(539_000_000, 30, gains))),
    )
}

@Serializable private data class Profiles(val profiles: List<Profile>)
@Serializable private data class Profile(val id: String, val `class`: String, val spectrum_sweep: Sweep? = null)
@Serializable private data class Sweep(val gains: Gains? = null)
@Serializable private data class Capabilities(val profile_classes: List<AClass>)
@Serializable private data class AClass(val `class`: String, val available: Boolean)
@Serializable private data class Recipe(val title: String, val `class`: String, val max_duration_seconds: Int, val broadcast_audio: Tuned? = null, val broadcast_tv: Tuned? = null) {
    constructor(title: String, kind: String, broadcast_audio: Tuned? = null, broadcast_tv: Tuned? = null) : this(title, kind, 60, broadcast_audio, broadcast_tv)
}
@Serializable private data class Tuned(val frequency_hz: Long, val seconds: Int, val gains: Gains)
@Serializable private data class Gains(val lna_gain_db: Int, val vga_gain_db: Int, val amp_enabled: Boolean, val bias_tee_enabled: Boolean) {
    constructor(lna: Int, vga: Int) : this(lna, vga, false, false)
}

/** Lets the station look at everything once. If it does already, that is the answer. */
suspend fun StationClient.refresh(): Here = json.decode(post("/v1/refresh", "{}"))
suspend fun StationClient.endRefresh() { delete("/v1/refresh") }

/** A piece of the station's own map. It is public there, and comes from no one else. */
suspend fun StationClient.mapTile(name: String, west: Double, south: Double): BaseTile = BaseTile.parse(get("/assets/map/$name.json"), west, south)

/** Why the station did not do something, in words. */
fun why(reason: String?): String = when (reason) {
    "emergency_stop" -> "The owner stopped the station’s radio."
    "receiver_busy", "start_deadline_passed" -> "The station’s radio was busy for too long. Try again."
    "queue_full" -> "Too many requests are waiting at the station already."
    "adapter_unavailable" -> "No radio of this station can do this."
    "live_time_limit" -> "It reached the longest time that the station allows. What was recorded is kept."
    "live_unattended" -> "The station heard nothing from this phone any more, and ended it."
    "station_stopping" -> "The station was switched off."
    "cancel_requested", "live_finished" -> "Someone ended it at the station."
    "grant_revoked", "client_revoked", "grant_expired" -> "The login of this phone was ended at the station."
    "device_not_found", "usb_disconnected", "timeout", "unresponsive", "tool_failure" -> "The station’s radio has a fault. The station’s page says what to do."
    "device_busy" -> "Another program uses the station’s radio."
    "round_ended", "made_way" -> "It was ended before everything was looked at."
    null -> "The station gave no reason."
    else -> "The station says: ${reason.replace('_', ' ')}."
}
