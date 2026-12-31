package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.HowOften
import aetherrf.core.Rights
import aetherrf.core.Sense
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale

@Composable
fun PhoneScreen(shown: Shown, does: DeskShown, model: AppModel) = Screen(shown) {
    val phone = shown.phone
    var sure by remember { mutableStateOf(false) }
    SwitchBar(if (phone.on) "This phone takes part" else "This phone is not taking part", "The switch stops everything at once", phone.on,
        if (phone.on) Ink.limeGround else Ink.raised, if (phone.on) Ink.limeLine else Ink.line2, model::takePart)
    phone.ended?.let { Problem(it.words) }
    Card("WHAT IT SENSES", Ink.lime) {
        Column {
            for ((sense, icon, words) in listOf(
                Triple(Sense.CELLS, Icons.tower, "How many, and the strongest"), Triple(Sense.WIFI, Icons.wifi, "How many, and the strongest"),
                Triple(Sense.BLUETOOTH, Icons.bluetooth, "Only while the screen is on"), Triple(Sense.MAGNETIC, Icons.magnet, "Shown here. The station cannot take it yet"),
            )) {
                SwitchRow(icon, name(sense), words, sense !in shown.off) { model.switchSense(sense, it) }
                Rule()
            }
            TwoSides("Connection", "How long the station takes to answer")
            TwoSides("Place", "A square of about 1 km")
        }
        Note("What is switched off is neither measured nor reported. What the station already has stays there for up to 7 days.")
    }
    Card("IN THE BACKGROUND", Ink.state) {
        SwitchRow(Icons.now, "Go on with the screen off", "With a notification all the time", shown.background, model::inBackground)
        if (shown.background && phone.on && !shown.kept) Note("Android lets the app go on out of sight only if the location is allowed. Until then it pauses when you leave it.", Ink.amberInk)
        if (shown.background) AllowNotice()
        Title("How often", Type.text(14, 600))
        Segments(HowOften.entries.map(::name), shown.often.ordinal) { model.howOften(HowOften.entries[it]) }
        Note(about(shown.often))
        Note("After a restart of the phone, Android needs one tap from you before it goes on.")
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
            TwoSides("It may", may(does.rights))
            TwoSides("Waiting to be sent", if (phone.waiting == 0) "Nothing" else count(phone.waiting, "report", "reports"))
        }
        val less = does.rights.run { !refresh || listen == null }
        if (does.known && less) Note("To refresh, listen, watch and ask from this phone, disconnect and join again once with a new code. Phones that joined before version 0.4 only look.", Ink.soft)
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

private fun may(rights: Rights) = listOfNotNull("Read, see places, report", "refresh".takeIf { rights.refresh }, "listen".takeIf { rights.listen != null }, "watch".takeIf { rights.watch != null },
    "ask".takeIf { rights.ask || rights.mayAsk }).joinToString(", ")
