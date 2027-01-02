package aetherrf.core

import kotlinx.serialization.Serializable
import java.time.Instant

/** Whether the station may have this phone look again: never, after a tap, or by itself. For the last one the station has to trust the phone too. */
enum class LookAgain { OFF, TAP, ITSELF }

/** What becomes of a search of root: it may begin, or the person ended one and no other may begin. ANEW is from when they allow it again until the station knows. */
enum class Searches { ALLOWED, REFUSED, ANEW }

/** What the person lets the station ask for. Everything is off until they turn it on. */
@Serializable
data class Offers(
    val look: LookAgain = LookAgain.OFF, val show: Boolean = false, val ask: Boolean = false,
    /** Keeps a connection open while the app is out of sight, so that nothing has to wait for the next check. */
    val atOnce: Boolean = false,
    /** Root may look for the phone, and gets its exact place then, and once before the battery is empty. */
    val find: Boolean = false,
    val searches: Searches = Searches.ALLOWED,
) {
    val any get() = look != LookAgain.OFF || show || ask || find

    /** The person ended a search. The phone stays one that can be found, so that its last place still comes before the battery is empty. */
    fun refused() = copy(searches = Searches.REFUSED)
    fun anew() = copy(searches = Searches.ANEW)
    /** Turning it off and on again allows it too. */
    fun after(was: Offers) = if (find && !was.find && searches == Searches.REFUSED) anew() else this
}

/** What the station asks this phone to leave out. It stands beside what the person chose, and never replaces it: of both, the smaller one counts. */
@Serializable
data class Less(val paused: Boolean = false, val paceSeconds: Long? = null, val off: Set<String> = emptySet()) {
    val any get() = paused || paceSeconds != null || off.isNotEmpty()
    val senses get() = off.mapNotNull { SENSES[it] }.toSet()

    companion object {
        /** The station's names. It has more than these: connection, signal and place, which have no switch in the app. */
        internal val SENSES = mapOf("cellular" to Sense.CELLS, "wifi" to Sense.WIFI, "bluetooth" to Sense.BLUETOOTH)
        internal const val CONNECTION = "connection"
        internal const val SIGNAL = "signal"
        internal const val PLACE = "place"
    }
}

/** The numbers at the beginning of a version, because the station takes nothing else, or null. */
fun numbers(version: String): String? = Regex("""^\d{1,5}(\.\d{1,5}){0,3}""").find(version)?.value

@Serializable internal data class SenseSaid(val sense: String, val state: String)
@Serializable internal data class OfferSaid(val offer: String, val how: String)

/** What this phone says about itself. It has no field for a name, a number or a model. */
@Serializable
internal data class DeviceSaid(val kind: String, val version: String?, val pace_seconds: Long, val paused: Boolean, val senses: List<SenseSaid>, val offers: List<OfferSaid>? = null)

/** trusted is only there at a station that can ask a phone for something. */
@Serializable
internal data class DeviceAnswer(val paused: Boolean = false, val pace_seconds: Long? = null, val off: Set<String> = emptySet(), val trusted: Boolean? = null)

internal suspend fun StationClient.say(what: DeviceSaid): DeviceAnswer = json.decode(put("/v1/me/device", json.encodeToString(what)))

/** A station that was refused begins no search until find was missing once. So it is left out of one check when the person allows it again. */
internal fun Offers.said(): List<OfferSaid>? = listOfNotNull(
    when (look) { LookAgain.OFF -> null; LookAgain.TAP -> OfferSaid("look", "tap"); LookAgain.ITSELF -> OfferSaid("look", "itself") },
    OfferSaid("show", "tap").takeIf { show }, OfferSaid("ask", "tap").takeIf { ask }, OfferSaid("find", "itself").takeIf { find && searches != Searches.ANEW },
).ifEmpty { null }

/** What the phone can find now. One that it does not have is left out, and one that Android does not allow just now is not off. */
internal fun sensesSaid(phone: PhoneState, off: Set<Sense>, less: Less, asks: Boolean): List<SenseSaid> {
    fun state(name: String, why: WhyNot? = null) = SenseSaid(name, if (Less.SENSES[name] in off || name in less.off) "off" else if (why != null) "cannot" else "on")
    val cells = (phone.cells as? CellLook.NotLooked)?.why
    val nearby = Nearby.entries.associateWith { (phone.nearby[it] as? NearbyLook.NotLooked)?.why }
    val noPlace = (listOf(cells) + nearby.values).firstOrNull { it in NO_PLACE }.takeIf { phone.place == null }
    return listOf(state(Less.CONNECTION), state("cellular", cells)) +
        nearby.filterValues { it != WhyNot.NO_WIFI && it != WhyNot.NO_BLUETOOTH }.map { (kind, why) -> state(kind.kind, why) } +
        listOfNotNull(state(Less.PLACE, noPlace), state(Less.SIGNAL).takeIf { asks })
}
private val NO_PLACE = setOf(WhyNot.NOT_ALLOWED, WhyNot.LOCATION_OFF, WhyNot.OUT_OF_SIGHT)

/** When one sense last looked, and why it could not. */
internal data class Looked(val at: Instant, val why: WhyNot?)

/** What became of a look that the station asked for. */
sealed interface Again {
    /** Its report arrived. */
    data class Done(val at: Instant) : Again
    data class Cannot(val reason: String) : Again
    /** Not yet: the report waits, for example for a network. */
    data object Later : Again
}

/** The station's word for why nothing could look. */
internal fun reason(why: Collection<WhyNot>): String = when {
    why.any { it.asked } -> "try_later"
    else -> when (why.firstOrNull()) {
        WhyNot.NOT_ALLOWED, WhyNot.NEARBY_NOT_ALLOWED -> "no_permission"
        WhyNot.LOCATION_OFF -> "location_off"
        WhyNot.SCREEN_OFF -> "screen_off"
        WhyNot.OUT_OF_SIGHT -> "not_open"
        else -> "sense_off"
    }
}
