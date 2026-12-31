package aetherrf.app

import aetherrf.core.NoAnswer
import aetherrf.core.Refused
import aetherrf.core.StationClient
import aetherrf.core.StationReader
import aetherrf.core.here
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.Clock

/** Reads the station again and again while the app is in sight, and puts it into what is shown. */
class StationLook(private val shown: MutableStateFlow<Shown>, private val clock: Clock, private val pace: AppModel.Pace) {
    /** It never returns. learn is called each time the station was read. */
    suspend fun follow(station: StationClient, learn: () -> Unit) {
        val reader = StationReader(station)
        while (true) {
            try {
                if (shown.value.reads) {
                    val view = reader.read()
                    shown.update { it.copy(station = view, readAt = clock.instant(), reach = Reach.ONLINE) }
                    learn()
                    // While the station looks at everything, only that is followed. Then all of it is read again.
                    if (round(station)) continue
                } else {
                    // A login that only reports may know nothing of the station but that it is there.
                    station.health()
                    shown.update { it.copy(reach = Reach.ONLINE) }
                }
            } catch (e: NoAnswer) {
                shown.update { it.copy(reach = if (e.badCertificate) Reach.STRANGER else Reach.SILENT) }
            } catch (e: Refused) {
                shown.update { it.copy(reach = if (e.status == 401) Reach.LOGIN_ENDED else Reach.REFUSED) }
            }
            // Without a network there is nothing to wait for but the network, so it looks again sooner.
            delay(if (shown.value.reach == Reach.ONLINE) pace.readMs else pace.readMs / 6)
        }
    }

    /** Returns whether a refresh was under way and has ended. */
    private suspend fun round(station: StationClient): Boolean {
        fun goesOn() = shown.value.station?.here?.round?.goesOn == true
        if (!goesOn()) return false
        while (goesOn()) {
            delay(pace.followMs)
            val here = station.here() ?: return true
            shown.update { it.copy(station = it.station?.copy(here = here)) }
        }
        return true
    }
}
