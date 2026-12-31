package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Shown
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale

@Composable
fun PhoneScreen(shown: Shown, model: AppModel) = Screen(shown) {
    val phone = shown.phone
    var sure by remember { mutableStateOf(false) }
    SwitchBar(if (phone.on) "This phone takes part" else "This phone is not taking part", "The switch stops everything at once", phone.on,
        if (phone.on) Ink.limeGround else Ink.raised, if (phone.on) Ink.limeLine else Ink.line2, model::takePart)
    phone.ended?.let { Problem(it.words) }
    Card("WHAT IT SENSES", Ink.lime) {
        Column {
            TwoSides("Cell towers", "How many, and the strongest")
            TwoSides("Wi-Fi", "How many, and the strongest")
            TwoSides("Bluetooth", "How many, and the strongest")
            TwoSides("Connection", "How long the station takes to answer")
            TwoSides("Place", "A square of about 1 km")
        }
        Note("It reports every 5 minutes, and sooner after you moved to another square or changed the network. Only while the app is open: reporting with the screen off comes in a later version, as does the map.")
    }
    val last = phone.lastSent
    Card(if (last == null) "WHAT LEFT THIS PHONE" else "WHAT LEFT THIS PHONE AT ${phone.sentAt?.let { clock(it) }}", Ink.teal) {
        if (last == null) Note("Nothing since the app was opened.", Ink.soft)
        else {
            Column {
                last.findings.forEach { one -> lines(one).let { TwoSides(it.first, it.second) } }
                TwoSides("Place", last.place?.let { String.format(Locale.ROOT, "%.2f, %.2f", it.latitude, it.longitude).replace('-', '−') } ?: "None")
            }
            Note("Everything that the last report said. It has no names and no addresses.")
        }
    }
    Card("STATION", Ink.near) {
        Column {
            TwoSides("Station", shown.host)
            TwoSides("This login", shown.loginName)
            TwoSides("It may", "Read, see places, report")
            TwoSides("Waiting to be sent", if (phone.waiting == 0) "Nothing" else count(phone.waiting, "report", "reports"))
        }
        shown.said?.let { Note(it, Ink.amberInk) }
        Button("Delete what this phone reported", Kind.DANGER, press = model::deleteReports)
        if (!sure) Button("Disconnect from the station", Kind.DANGER) { sure = true }
        else {
            Note("This phone then forgets the station. What it reported stays there for up to 7 days, unless you delete it first. End the login “${shown.loginName}” on the station’s page, under Settings, Access & agents.", Ink.soft)
            Button("Disconnect now", Kind.DANGER, press = model::disconnect)
            Button("Stay") { sure = false }
        }
    }
}
