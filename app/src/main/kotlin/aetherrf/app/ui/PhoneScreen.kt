package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.HowOften
import aetherrf.core.PhoneState
import aetherrf.core.Sense
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.Instant
import java.util.Locale

@Composable
fun PhoneScreen(shown: Shown, does: DeskShown, now: Instant, model: AppModel) = Screen(shown) {
    val phone = shown.phone
    var sure by remember { mutableStateOf(false) }
    if (shown.reports) SwitchBar(if (phone.on) "This phone takes part" else "This phone is not taking part", "The switch stops everything at once", phone.on,
        if (phone.on) Ink.limeGround else Ink.raised, if (phone.on) Ink.limeLine else Ink.line2, model::takePart)
    phone.ended?.let { Problem(it.words) }
    if (shown.reports) {
        AskedForLess(phone)
        WhatItSenses(shown, model)
        Background(shown, model)
        NotSearched(shown, model)
        WhenItAsks(shown, model, now)
        WhatLeft(phone)
    }
    Card("STATION", Ink.near) {
        Column {
            TwoSides("Station", shown.host)
            TwoSides("This login", shown.loginName)
            TwoSides("It may", mayNow(shown, does))
            if (shown.reports) TwoSides("Waiting to be sent", if (phone.waiting == 0) "Nothing" else count(phone.waiting, "report", "reports"))
        }
        val less = if ("submit" in shown.scopes) false else !shown.reads || does.known && does.rights.run { !refresh || listen == null }
        if (less) Note("To do more from this phone, such as refresh, listen, watch and ask, disconnect and join again once with a code that allows it.", Ink.soft)
        shown.said?.let { Note(it, Ink.amberInk) }
        if (shown.reports) Button("Delete what this phone reported", Kind.DANGER, press = model::deleteReports)
        if (!sure) Button("Disconnect from the station", Kind.DANGER) { sure = true }
        else {
            Note("End the login “${shown.loginName}”? The station ends it and deletes what this phone reported, and then the phone forgets the station.", Ink.soft)
            Button("Disconnect now", Kind.DANGER, press = model::disconnect)
            Button("Stay") { sure = false }
        }
    }
}

@Composable
private fun WhatItSenses(shown: Shown, model: AppModel) {
    Card("WHAT IT SENSES", Ink.lime) {
        Column {
            for ((sense, icon, words) in listOf(
                Triple(Sense.CELLS, Icons.tower, "How many, and the strongest"), Triple(Sense.WIFI, Icons.wifi, "How many, and the strongest"),
                Triple(Sense.BLUETOOTH, Icons.bluetooth, "Only while the screen is on"), Triple(Sense.MAGNETIC, Icons.magnet, "Shown here. The station cannot take it yet"),
            )) {
                SwitchRow(icon, name(sense), if (sense in shown.phone.less.senses) "Your station asked to leave this out" else words, sense !in shown.off) { model.switchSense(sense, it) }
                Rule()
            }
            TwoSides("Connection", "How long the station takes to answer")
            TwoSides("Place", if (shown.offers.find) "A square of about 1 km, and exactly only to find this phone" else "A square of about 1 km")
        }
        Note("What is switched off is neither measured nor reported. What the station already has stays there for up to 7 days.")
    }
}

@Composable
private fun Background(shown: Shown, model: AppModel) {
    val phone = shown.phone
    Card("IN THE BACKGROUND", Ink.state) {
        SwitchRow(Icons.now, "Go on with the screen off", "With a notification all the time", shown.background, model::inBackground)
        if (shown.background && phone.on && !shown.kept) Note("Android lets the app go on out of sight only if the location is allowed. Until then it pauses when you leave it.", Ink.amberInk)
        if (shown.background) AllowNotice()
        Title("How often", Type.text(14, 600))
        Segments(HowOften.entries.map(::name), shown.often.ordinal) { model.howOften(HowOften.entries[it]) }
        Note(about(shown.often))
        Note("After a restart of the phone, Android needs one tap from you before it goes on.")
    }
}

@Composable
private fun WhatLeft(phone: PhoneState) {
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
}

/** What the login may do, and once it is known, what of that this station can do. */
private fun mayNow(shown: Shown, does: DeskShown): String {
    val rights = does.rights
    if (!shown.reads || !does.known) return may(shown.scopes).replaceFirstChar(Char::uppercase)
    return listOfNotNull("report".takeIf { shown.reports }, "read", "see places".takeIf { shown.seesPlaces }, "refresh".takeIf { rights.refresh }, "listen".takeIf { rights.listen != null },
        "watch".takeIf { rights.watch != null }, "ask".takeIf { rights.ask || rights.mayAsk }).joinToString(", ").replaceFirstChar(Char::uppercase)
}
