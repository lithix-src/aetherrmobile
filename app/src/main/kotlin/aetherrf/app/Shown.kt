package aetherrf.app

import aetherrf.core.HowOften
import aetherrf.core.Offers
import aetherrf.core.PhoneState
import aetherrf.core.Searching
import aetherrf.core.Sense
import aetherrf.core.StationView
import aetherrf.core.Wish
import java.time.Instant

sealed interface Stage {
    data class Scan(val problem: String? = null) : Stage

    /** problem is null while the station is asked, and stays so if it answered: then ready is true. */
    data class Confirm(
        val host: String, val ready: Boolean = false, val problem: String? = null, val busy: Boolean = false,
        /** The code works once, and the station chose what the login may do. */
        val once: Boolean = false,
        /** The code names the station's own certificate. */
        val ownCertificate: Boolean = false,
        /** The code can never work any more. */
        val over: Boolean = false,
    ) : Stage
    data object Allow : Stage

    /** The station is asked to end the login of this phone. problem says why it did not. */
    data class Leaving(val problem: String? = null) : Stage
    data object Home : Stage
}

/** How the last look at the station ended. */
enum class Reach { ASKING, ONLINE, SILENT, STRANGER, LOGIN_ENDED, REFUSED }

data class Shown(
    val stage: Stage,
    val phone: PhoneState = PhoneState(on = false),
    val station: StationView? = null,
    /** When station was read. It may be old while the station cannot be reached. */
    val readAt: Instant? = null,
    val reach: Reach = Reach.ASKING,
    val host: String = "",
    val loginName: String = "",
    /** What the station lets this login do. */
    val scopes: Set<String> = emptySet(),
    /** The owner's login of the code, if it could not be ended. */
    val ownerStays: String? = null,
    val said: String? = null,
    /** The senses that are switched off by themselves. */
    val off: Set<Sense> = emptySet(),
    /** Whether the phone should go on while the app is out of sight, and whether Android lets it. */
    val background: Boolean = true,
    val kept: Boolean = false,
    val often: HowOften = HowOften.USUAL,
    /** What the station may ask this phone for, and what it asks for now. */
    val offers: Offers = Offers(),
    val asks: List<Wish> = emptyList(),
    /** Root looks for this phone now. Without notifications it cannot be found, because that is never secret. */
    val search: Searching? = null,
    val searchable: Boolean = true,
    val lastPlaceAt: Instant? = null,
) {
    val reports get() = "report" in scopes
    val reads get() = "observe" in scopes
    val seesPlaces get() = reads && "locate" in scopes
}

// What the first screens say when a code does not help.
internal const val NO_CODE = "This is not the code of a station. It starts with https://, and the station makes it for a device."
internal const val OWNERS = "This code signs in an owner, and this app never becomes one. Make a code for the app: on the station’s page under Map, Sources, Add a device."
internal const val HALF = "The app ended before the station had answered. Try again. The same code still works for this phone, and for no other."

/** followMs is how often a refresh of the station is followed, and askS how long one call waits for what the station asks. */
class Pace(val lookMs: Long = 10_000, val readMs: Long = 60_000, val followMs: Long = 2_000, val askS: Int = 60)
