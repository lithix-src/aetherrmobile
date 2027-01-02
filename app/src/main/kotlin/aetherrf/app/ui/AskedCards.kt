package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Shown
import aetherrf.app.mayBeKept
import aetherrf.core.LookAgain
import aetherrf.core.PhoneState
import aetherrf.core.Press
import aetherrf.core.Searches
import aetherrf.core.Searching
import aetherrf.core.Wish
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant

/** What the station asks for stays in reach on every screen, the oldest first. Nothing happens until someone presses. */
@Composable
fun Asked(all: List<Wish>, open: (aetherrf.core.Screen) -> Unit, answer: (String, Press) -> Unit) {
    val one = all.firstOrNull { !it.busy } ?: all.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().background(Ink.raised).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
        Label(if (one.agent) "YOUR STATION’S AGENT ASKS" else "AN OWNER OF YOUR STATION ASKS", Ink.lime, if (all.size > 1) "${all.size - 1} more" else "")
        Title(asks(one), Type.head(17))
        about(one)?.let { Note(it, Ink.soft) }
        if (one.busy) Note("On its way to the station", Ink.soft)
        else Flow {
            fun press(what: Press) = answer(one.id, what)
            when (one.kind) {
                Wish.Kind.LOOK -> { Small("Look now", Kind.MAIN) { press(Press.YES) }; Small("Not now") { press(Press.NO) } }
                Wish.Kind.SHOW -> { Small("Open", Kind.MAIN) { press(Press.YES); one.screen?.let(open) }; Small("Not now") { press(Press.NO) } }
                Wish.Kind.ASK -> { Small("Yes", Kind.MAIN) { press(Press.YES) }; Small("No") { press(Press.NO) }; Small("Not sure") { press(Press.UNSURE) } }
            }
        }
    }
}

/** Root looks for this phone. It is on every screen, because a search is never secret. */
@Composable
fun LookedFor(search: Searching, hush: () -> Unit, end: () -> Unit) =
    Column(Modifier.fillMaxWidth().background(Ink.amberGround).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
        Label("THIS PHONE IS BEING LOOKED FOR", Ink.amberInk, search.sentAt?.let { "sent ${clock(it)}" }.orEmpty())
        Note("Somebody unlocked root at your station. It gets the exact place of this phone about once a minute, for at most 30 minutes in each search.", Ink.soft)
        Flow {
            if (search.ringing) Small("Stop ringing", Kind.MAIN, press = hush)
            Small("End the search", Kind.DANGER, press = end)
        }
    }

/** The one exact place that a low battery sent. */
@Composable
fun LastPlace(at: Instant?, now: Instant) {
    if (at != null && Duration.between(at, now) < Duration.ofHours(24)) Note("With a low battery, this phone sent its exact place to your station at ${clock(at)}, once.", Ink.amberInk)
}

/** Somebody ended a search on the phone, and that holds until they allow it again. */
@Composable
fun NotSearched(shown: Shown, model: AppModel) {
    if (shown.offers.run { find && searches == Searches.REFUSED }) Card("NOBODY CAN LOOK FOR THIS PHONE", Ink.amber) {
        Note("Someone ended a search here, so the phone refuses every other one. It still sends its exact place once when the battery runs low.", Ink.soft)
        Button("Allow searches again") { model.offer(shown.offers.anew()) }
    }
}

/** What an owner asked this phone to do less. The person's own switches stay as they are. */
@Composable
fun AskedForLess(phone: PhoneState) { if (phone.on) less(phone.less)?.let { Note(it, Ink.amberInk) } }

/** What the station may ask for. Everything is off until someone turns it on here. */
@Composable
fun WhenItAsks(shown: Shown, model: AppModel, now: Instant) {
    val offers = shown.offers
    val phone = shown.phone
    Card("WHEN YOUR STATION ASKS", Ink.lime) {
        Note("An owner of your station, or its agent while it answers them, can ask this phone for something. You choose what for.", Ink.soft)
        Title("Look again", Type.text(14, 600))
        Segments(listOf("Off", "After a tap", "By itself"), offers.look.ordinal) { model.offer(offers.copy(look = LookAgain.entries[it])) }
        Note(when (offers.look) {
            LookAgain.OFF -> "The phone looks only as often as you chose above."
            LookAgain.TAP -> "A card asks you, and the phone looks when you press it."
            LookAgain.ITSELF -> "The phone looks and reports without a tap, once an owner said at the station that it trusts this phone." +
                when (phone.trusted) { true -> " It does."; false -> " Until then a card asks you."; null -> "" }
        })
        Column {
            Rule()
            SwitchRow(Icons.place, "Show me something", "A card that opens a screen of this app", offers.show) { model.offer(offers.copy(show = it)) }
            Rule()
            SwitchRow(Icons.sound, "Ask me what I receive", "Whether a broadcast comes in where you are", offers.ask) { model.offer(offers.copy(ask = it)) }
            Rule()
            SwitchRow(Icons.place, "Can be found", "Its exact place, only while root looks for it", offers.find) { model.offer(offers.copy(find = it)) }
            if (offers.any) {
                Rule()
                SwitchRow(Icons.now, "Answer at once", "Also with the screen off. It needs more battery", offers.atOnce) { model.offer(offers.copy(atOnce = it)) }
            }
        }
        if (offers.find) {
            Note("Whoever unlocks root at your station can then see exactly where this phone is, for at most 30 minutes in each search, and let it ring. The phone shows it each time, and you can end it. Then it refuses every other search until you allow it again. When the battery falls to 10 percent, the phone also sends its exact place once, and the station keeps it for up to 24 hours.")
            if (phone.trusted == false) Note("Not yet: an owner first has to trust this phone, on the station’s page under Settings, Devices.", Ink.amberInk)
            if (!shown.searchable) { Note("Not yet: this phone may not show notifications. A search is never secret, so without them it cannot be found.", Ink.amberInk); AllowNotice() }
        }
        if (!offers.find && mayBeKept(shown.exactAt, now)) Note("This phone sent its exact place at ${clock(shown.exactAt!!)}. Your station forgets it now that this is off. An older station may keep it for up to 24 hours, and Disconnect removes it there too.", Ink.amberInk)
        if (offers.any) {
            if (phone.on && phone.trusted == null) Note("Your station cannot ask yet. It may need an update.", Ink.amberInk)
            Note(when {
                !shown.background -> "It works only while the app is open, because this phone does not go on with the screen off."
                offers.atOnce -> "Out of sight a notification tells you, if Android may show one."
                else -> "While the app is open it answers at once. Out of sight it hears of it with its next check, about every ${shown.often.every.toMinutes()} minutes, and a notification tells you."
            })
        }
    }
}
