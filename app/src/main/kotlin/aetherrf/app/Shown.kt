package aetherrf.app

import aetherrf.core.HowOften
import aetherrf.core.Offers
import aetherrf.core.PhoneState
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
) {
    val reports get() = "report" in scopes
    val reads get() = "observe" in scopes
    val seesPlaces get() = reads && "locate" in scopes
}
