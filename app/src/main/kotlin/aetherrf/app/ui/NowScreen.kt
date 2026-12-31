package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Reach
import aetherrf.app.Shown
import aetherrf.core.CellGroup
import aetherrf.core.CellLook
import aetherrf.core.ConnectionLook
import aetherrf.core.PhoneState
import aetherrf.core.StationView
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.util.Locale

@Composable
fun NowScreen(shown: Shown, now: Instant, model: AppModel) = Screen(shown) {
    val phone = shown.phone
    TakesPart(phone, now, model::takePart)
    shown.ownerStays?.let { OwnerStays(it, shown.said, model::endOwner) }
    phone.ended?.let { Problem(it.words) }
    phone.problem?.let { Problem(it) }
    if (phone.on) {
        CellsCard(phone, now)
        ConnectionCard(phone, now)
        PlaceLine(phone)
    } else Card("THIS PHONE", Ink.state) {
        Title("Off means off")
        Note("The phone reads no sensor and sends nothing. What it reported before stays at the station for up to 7 days.", Ink.soft)
        shown.said?.takeIf { shown.ownerStays == null }?.let { Note(it, Ink.amberInk) }
        Button("Take part", Kind.MAIN) { model.takePart(true) }
        Button("Delete what it reported", Kind.DANGER, press = model::deleteReports)
    }
    StationCard(shown, now)
}

@Composable
fun TakesPart(phone: PhoneState, now: Instant, press: (Boolean) -> Unit) {
    val sent = phone.sentAt?.let { "Last report ${ago(Duration.between(it, now))}" }
    val waits = count(phone.waiting, "report waits", "reports wait")
    when {
        !phone.on -> SwitchBar("This phone is not taking part", "Nothing is measured or sent", false, Ink.raised, Ink.line2, press)
        AppModel.noNetwork(phone) ->
            SwitchBar("No network", "$waits here while the app stays open. They are sent when there is a network.", true, Ink.amberGround, Ink.amberLine, press)
        phone.connection is ConnectionLook.Silent ->
            SwitchBar("The station does not answer", "$waits here while the app stays open.", true, Ink.amberGround, Ink.amberLine, press)
        else -> SwitchBar("This phone takes part", if (phone.waiting > 0) waits else sent ?: "Looking for the first time", true, Ink.limeGround, Ink.limeLine, press)
    }
    if (phone.dropped > 0) Note("${count(phone.dropped, "report", "reports")} waited too long and could not be sent any more.")
}

@Composable
private fun CellsCard(phone: PhoneState, now: Instant) = Card("MEASURED", Ink.teal) {
    val look = phone.cells
    val level = (look as? CellLook.Found)?.strongestDbm
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Title("Cell towers")
            Note(when (look) {
                null -> "Looking"
                is CellLook.Found -> "Strongest of ${look.count}"
                CellLook.Nothing -> "Looked, and found none"
                is CellLook.NotLooked -> "Could not look"
            }, Ink.soft)
        }
        if (level != null) Row(verticalAlignment = Alignment.Bottom) {
            Words(minus(level), Type.head(38))
            Words(" dBm", Type.head(16, 500, Ink.soft), Modifier.padding(bottom = 4.dp))
        }
    }
    if (look is CellLook.NotLooked) CouldNot(look.why)
    if (phone.history.any { it.strongestDbm != null }) LevelChart(phone.history, now)
    if (look is CellLook.Found) look.groups.forEach { Group(it) }
}

@Composable
private fun Group(one: CellGroup) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Words(one.technology.uppercase(Locale.ROOT), Type.mono(12.5, 600), Modifier.width(30.dp))
    Words(count(one.count, "tower", "towers"), Type.text(13, color = Ink.soft), Modifier.width(70.dp))
    Bar(one.strongestDbm?.let { (it + 130) / 80f } ?: 0f, Ink.teal, Modifier.weight(1f))
    Words(one.strongestDbm?.let(::dbm) ?: "no level", Type.mono(12).copy(textAlign = TextAlign.End), Modifier.width(74.dp))
}

/** Says why the phone could not look, and offers what helps. */
@Composable
private fun CouldNot(why: WhyNot) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refused = it[ACCESS_FINE_LOCATION] != true }
    Note(why.words, Ink.soft)
    when (why) {
        WhyNot.NOT_ALLOWED ->
            if (refused) Button("Open the settings") { openSettings(context) } else Button("Allow the exact location") { ask.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
        WhyNot.LOCATION_OFF -> Button("Turn location on") { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        else -> Unit
    }
}

@Composable
private fun ConnectionCard(phone: PhoneState, now: Instant) = Card("", Ink.teal) {
    val look = phone.connection
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.connection, Ink.soft, 18)
        Words("Connection", Type.text(13, color = Ink.soft))
    }
    val (big, unit) = when (look) {
        is ConnectionLook.Reached -> "${look.delayMs}" to " ms"
        is ConnectionLook.None -> "None" to ""
        is ConnectionLook.Silent -> "No answer" to ""
        null -> "Asking" to ""
    }
    Row(verticalAlignment = Alignment.Bottom) { Words(big, Type.head(28)); Words(unit, Type.head(14, 500, Ink.soft), Modifier.padding(bottom = 3.dp)) }
    Note(when (look) {
        is ConnectionLook.Reached -> "To the station over ${via(look.via)}" + (look.speedKbps?.let { ". Android expects ${speed(it)}" } ?: "")
        is ConnectionLook.None -> "Since ${clock(look.since)}. This place is reported as one without a network."
        is ConnectionLook.Silent -> "The phone has a network, and the station has not answered since ${clock(look.since)}. Nobody knows why, so it is not reported as a dead spot."
        null -> "How long the station takes to answer"
    }, Ink.soft)
}

@Composable
private fun PlaceLine(phone: PhoneState) = Row(
    Modifier.fillMaxWidth().background(Ink.card, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(Icons.place, Ink.soft)
    if (phone.place != null) Note("Place known. Only a square of about 1 km leaves this phone.", Ink.soft)
    else Note("Place not known well enough. Reports go without one.", Ink.soft)
}

@Composable
private fun StationCard(shown: Shown, now: Instant) = Card("THE STATION RECEIVES", Ink.near) {
    val view = shown.station
    val readAt = shown.readAt
    when (shown.reach) {
        Reach.LOGIN_ENDED -> Note("The login of this phone was ended at the station. Disconnect under Phone, and join again with a new code.", Ink.amberInk)
        Reach.REFUSED -> Note("The station refused to tell. It may be starting, or be of another version than this app knows.", Ink.amberInk)
        Reach.SILENT -> if (view == null) Note("The station does not answer. Is Tailscale on, on this phone and on the station’s computer?", Ink.amberInk)
        else -> if (view == null) Note("Asking the station", Ink.soft)
    }
    if (view == null || readAt == null) return@Card
    if (shown.reach != Reach.ONLINE) Note("As it was at ${clock(readAt)}. It is not live.", Ink.amberInk)
    Received(view, Duration.between(readAt, now).toMinutes().coerceAtLeast(0))
}

@Composable
private fun Received(view: StationView, sinceRead: Long) {
    if (view.simulated) Pill("Made up: the station simulates", Ink.amberGround, Ink.amberInk)
    radio(view.radio)?.let { Note(it, Ink.amberInk) }
    val look = view.look ?: return Note("The station has not looked in the last 24 hours. That is not the same as nothing there.", Ink.soft)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Title(look.band, modifier = Modifier.weight(1f))
        Pill(count(look.signals, "signal", "signals"))
    }
    val top = look.strongest.firstOrNull()
    SpectrumChart(look.curve, look.fromHz, look.toHz, "${look.band} as the station measured it." + (top?.let { " The strongest is at ${mhz(it.frequencyHz)} MHz." } ?: ""))
    if (look.curve.isEmpty()) Note("The spectrum of this look is not kept any more.")
    if (look.signals == 0) Note("The station looked, and nothing stood out.", Ink.soft)
    Column {
        for (one in look.strongest) {
            Rule()
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Words("${mhz(one.frequencyHz)} MHz", Type.text(13.5, 600), Modifier.width(86.dp))
                Bar((one.aboveNoiseDb / 45).toFloat(), Ink.near, Modifier.weight(1f))
                Words(db(one.aboveNoiseDb), Type.mono(12).copy(textAlign = TextAlign.End), Modifier.width(58.dp))
            }
        }
    }
    val minutes = look.minutesAgo + sinceRead
    Note("Looked ${if (minutes == 0L) "just now" else ago(Duration.ofMinutes(minutes))}." + if (look.strongest.isEmpty()) "" else " Decibels above the noise.")
}
