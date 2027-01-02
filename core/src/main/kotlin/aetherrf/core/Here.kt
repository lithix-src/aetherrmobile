package aetherrf.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

/** What arrives at the station now, of every kind, and what is new since it last looked. */
@Serializable
data class Here(
    val as_of: String, val kinds: List<KindHere>, val news: List<News> = emptyList(), val news_summary: String = "",
    val looked_at: String? = null, val every_seconds: Int = 0, val round: Round? = null,
) {
    val now: Instant get() = moment(as_of)
    val lookedAt: Instant? get() = looked_at?.let(::moment)
    init { now; lookedAt } // So that no screen has to read one that is none.
}

@Serializable
data class KindHere(val kind: String, val title: String, val summary: String, @SerialName("now") private val many: Int = 0, val looked_at: String? = null) {
    /** null if nobody looked. That is not none. */
    val count: Int? get() = many.takeIf { looked_at != null }
}

@Serializable
data class News(val kind: String, val state: String, val title: String, val why: String, val actions: List<String> = emptyList(), val frequency_hz: Long? = null)

/** One refresh: the station looks at everything once, step by step. */
@Serializable
data class Round(val id: String, val state: String, val done: Int = 0, val total: Int = 0, val seconds_left: Int = 0, val reason: String? = null, val steps: List<Step> = emptyList()) {
    val goesOn: Boolean get() = state == "running" || state == "waiting"
    val doing: String? get() = steps.firstOrNull { it.state == "running" }?.title

    @Serializable
    data class Step(val title: String, val state: String, val reason: String? = null)
}

/** The broadcasts of one kind that arrive at the station, best first. */
@Serializable
data class ChannelKind(val type: String, val title: String, val summary: String, val channels: List<Channel> = emptyList(), val can_play: Boolean = false,
    /** On the air, and it could not be received when someone tried in the last hours. */
    val unreadable: List<Channel> = emptyList(),
    /** How many the station left out, because it lists at most 50 of a kind. */
    val more: Int = 0,
) {
    val all get() = channels + unreadable
}

@Serializable
data class Channel(val frequency_hz: Long, val title: String, val channel: Int? = null, val name: String? = null, val state: String = "here", val programs: List<Program> = emptyList(),
    /** Who looked for it in the last 7 days. Empty at a station that does not say this. */
    val detected_by: List<Detected> = emptyList(),
) {
    /** by is station, or source for another device. found_at is absent if nobody knows. */
    @Serializable data class Detected(val by: String, val name: String, val state: String, val source_id: String? = null, val basis: String? = null, val found_at: String? = null) { init { found_at?.let(::moment) } }
    /** channel is what a television shows, such as 9.1. */
    @Serializable data class Program(val number: Int, val channel: String? = null, val name: String? = null)
}

/** One line of how things are: good, attention or unknown. */
@Serializable
data class Item(val topic: String, val state: String, val title: String, val detail: String = "")

@Serializable internal data class Channels(val kinds: List<ChannelKind>)
@Serializable internal data class Situation(val items: List<Item>)

suspend fun StationClient.here(): Here? = newer { json.decode<Here>(get("/v1/refresh")) }

/** Returns null if the station does not have this yet. A login that ended is still a refusal. */
internal suspend fun <T> newer(read: suspend () -> T): T? = try {
    read()
} catch (e: Refused) {
    if (e.status in listOf(400, 403, 404, 501)) null else throw e
}
