package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.DeskShown
import aetherrf.app.Reach
import aetherrf.app.Shown
import aetherrf.core.ConnectionLook
import aetherrf.core.PhoneState
import androidx.compose.runtime.Composable
import java.time.Duration
import java.time.Instant

@Composable
fun NowScreen(shown: Shown, does: DeskShown, now: Instant, model: AppModel, ways: Ways) = Screen(shown) {
    val phone = shown.phone
    if (shown.reports) TakesPart(phone, now, model::takePart)
    shown.ownerStays?.let { OwnerStays(it, shown.ownerHere, shown.said, model::endOwner) }
    phone.ended?.let { Problem(it.words) }
    phone.problem?.let { Problem(it) }
    AskedForLess(phone)
    LastPlace(shown.lastPlaceAt, now)
    NotSearched(shown, model)
    TheStation(shown)
    val view = shown.station
    if (view != null) {
        view.here?.let { HereCard(it, does, shown.readAt ?: now, now, model::refresh, ways) }
        DetectedCard(view, does, ways)
    }
    if (!shown.reads) Card("THE STATION", Ink.near) {
        Title("This login only reports")
        Note("The station lets this phone send what it measures, and shows it nothing. The map and all else are on the station’s page.", Ink.soft)
    }
    if (!shown.reports) Card("THIS PHONE", Ink.state) {
        Title("This login does not report")
        Note("The phone reads no sensor and sends nothing.", Ink.soft)
    } else if (phone.on) SensesCard(phone, shown.off + phone.less.senses, now, shown.offers.find)
    else Card("THIS PHONE", Ink.state) {
        Title("Off means off")
        Note("The phone reads no sensor and sends nothing. What it reported before stays at the station for up to 7 days.", Ink.soft)
        shown.said?.takeIf { shown.ownerStays == null }?.let { Note(it, Ink.amberInk) }
        Button("Take part", Kind.MAIN) { model.takePart(true) }
        Button("Delete what it reported", Kind.DANGER, press = model::deleteReports)
    }
    if (view != null && view.situation.isNotEmpty()) HowCard(view.situation)
}

/** What stands between this phone and the station, or how old its answers are. Nothing if all is well. */
@Composable
fun TheStation(shown: Shown) {
    val view = shown.station
    val readAt = shown.readAt
    when (shown.reach) {
        Reach.LOGIN_ENDED -> Problem("The login of this phone was ended at the station. Disconnect under Phone, and join again with a new code.")
        Reach.REFUSED -> Problem("The station refused to tell. It may be starting, or be of another version than this app knows.")
        Reach.SILENT -> if (view == null) Problem("The station does not answer. Is Tailscale on, on this phone and on the station’s computer? Or is this phone out of the station’s own network?")
        Reach.STRANGER -> Problem("What answers at this address could not prove to be your station, so nothing was sent to it. You may be in another network. If the station made a new certificate, for example for a new address, disconnect under Phone and join again with a new code.")
        else -> if (view == null && shown.reads) Note("Asking the station", Ink.soft)
    }
    if (view == null || readAt == null) return
    if (shown.reach != Reach.ONLINE) Problem("The station as it was at ${clock(readAt)}. It is not live.")
    if (view.simulated) Pill("Made up: the station simulates", Ink.amberGround, Ink.amberInk)
    radio(view.radio)?.let { Problem(it) }
}

@Composable
fun TakesPart(phone: PhoneState, now: Instant, press: (Boolean) -> Unit) {
    val sent = phone.sentAt?.let { "Last report ${ago(Duration.between(it, now))}" }
    val waits = count(phone.waiting, "report waits", "reports wait")
    when {
        !phone.on -> SwitchBar("This phone is not taking part", "Nothing is measured or sent", false, Ink.raised, Ink.line2, press)
        phone.less.paused -> SwitchBar("Paused, because your station asked", if (phone.waiting > 0) "$waits here for up to 24 hours." else "Nothing is reported until it takes that back", true, Ink.amberGround, Ink.amberLine, press)
        phone.connection is ConnectionLook.None ->
            SwitchBar("No network", "$waits here until there is a network, for up to 24 hours.", true, Ink.amberGround, Ink.amberLine, press)
        phone.connection is ConnectionLook.Silent ->
            SwitchBar("The station does not answer", "$waits here until it answers, for up to 24 hours.", true, Ink.amberGround, Ink.amberLine, press)
        else -> SwitchBar("This phone takes part", if (phone.waiting > 0) waits else sent ?: "Looking for the first time", true, Ink.limeGround, Ink.limeLine, press)
    }
    if (phone.dropped > 0) Note("${count(phone.dropped, "report", "reports")} waited too long and could not be sent any more.")
}
