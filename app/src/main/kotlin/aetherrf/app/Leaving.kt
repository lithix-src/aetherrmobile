package aetherrf.app

import aetherrf.app.ui.clock
import aetherrf.core.NoAnswer
import aetherrf.core.Refused
import aetherrf.core.StationClient
import java.time.Duration
import java.time.Instant

/** What came of ending the login of this phone at the station. */
internal sealed interface Left {
    /** The phone can forget the station. tell is what the person has to do there, if anything. */
    data class Gone(val tell: String? = null) : Left
    data class Stays(val why: String) : Left
}

/** Has the station end this login, which deletes what the phone reported. */
internal suspend fun StationClient.endLogin(loginName: String): Left = try {
    endOwnLogin()
    Left.Gone()
} catch (e: Refused) {
    when (e.status) {
        401 -> Left.Gone() // It was ended already.
        404 -> Left.Gone("This station is too old to end the login of this phone. End “$loginName” on its page, under Settings, Access & agents. What this phone reported stays there for up to 7 days.")
        else -> Left.Stays("The station refused: ${e.detail} The login is still valid.")
    }
} catch (_: NoAnswer) {
    Left.Stays("The station does not answer. So the login of this phone is still valid there, and what it reported is still there.")
}

/** An exact place that left the phone so long ago is gone at every station. */
internal fun mayBeKept(exactAt: Instant?, now: Instant) = exactAt != null && Duration.between(exactAt, now) < Duration.ofHours(24)

/** What is true after that at every station. An older one keeps the exact place until its time is over. */
internal fun deletedWords(exactAt: Instant?, now: Instant) = "The station deleted what this phone reported." +
    if (mayBeKept(exactAt, now)) " An older station may keep the exact place that this phone sent at ${clock(exactAt!!)}, for up to 24 hours. Disconnect removes that too." else ""

/** Deletes what the phone reported. Returns what is wrong, or null. */
internal suspend fun StationClient.deleteReported(sourceId: String): String? = try {
    leave(sourceId)
    null
} catch (e: Refused) {
    if (e.status == 404) null else "The station refused: ${e.detail}"
} catch (_: NoAnswer) {
    "The station does not answer, so nothing was deleted. Try again later."
}
