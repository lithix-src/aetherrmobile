package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.CellLook
import aetherrf.core.ChannelKind
import aetherrf.core.Dial
import aetherrf.core.Dialed
import aetherrf.core.Listed
import aetherrf.core.Medium
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.OnAir
import aetherrf.core.Phase
import aetherrf.core.Seen
import aetherrf.core.Sense
import aetherrf.core.StationView
import aetherrf.core.broadcasts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant

private const val MOST = 40
private const val FIRST = 8

/** Any broadcast, also one that no list has. */
@Composable
fun DialCard(view: StationView, does: DeskShown, desk: Desk) = Card("ANY OTHER", Ink.lime) {
    var text by rememberSaveable { mutableStateOf("") }
    var said by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val read = Dial.read(text, view.channels)
    val what = (read as? Dialed.Plays)?.broadcast
    fun go() {
        val may = what != null && (if (what.medium == Medium.WATCH) does.rights.watch else does.rights.listen) != null
        said = when {
            read is Dialed.Cannot -> read.words
            what == null -> null
            !may -> if (what.medium == Medium.WATCH) "This is a television channel, and this login cannot watch at this station." else "This is a radio station, and this login cannot listen at this station."
            else -> { focus.clearFocus(); desk.listen(what); null }
        }
    }
    Title("Type a frequency or a channel")
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(
            text, { text = it.take(MOST); said = null }, Modifier.weight(1f).semantics { contentDescription = "Frequency or channel" }, textStyle = Type.text(15), singleLine = true, cursorBrush = SolidColor(Ink.lime),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
            decorationBox = { field ->
                val shape = RoundedCornerShape(8.dp)
                Box(Modifier.background(Ink.ground, shape).border(1.dp, Ink.line2, shape).heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 10.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) Words("98.5 or 25", Type.text(15, color = Ink.dim))
                    field()
                }
            },
        )
        val watch = what?.medium == Medium.WATCH
        Small(if (what == null) "Play" else if (watch) "Watch" else "Listen", Kind.MAIN, enabled = text.isNotBlank(), label = "Play what you typed") { go() }
    }
    val problem = said
    when {
        problem != null -> Note(problem, Ink.amberInk)
        what != null -> Note(if (what.medium == Medium.WATCH) "Television, ${listOfNotNull(Dial.channel(Dial.TELEVISION, what.frequencyHz).title, what.title.takeIf { it != Dial.channel(Dial.TELEVISION, what.frequencyHz).title }).joinToString(", ")}" else "Radio, ${exact(what.frequencyHz)} MHz", Ink.soft)
        else -> Note("MHz for FM and weather radio, such as 98.5 or 162.55. For television the channel on the air, 2 to 36, or a number such as 9.1 that the station has received.")
    }
}

/** The broadcasts of one type, each with who found it. */
@Composable
fun Arrives(view: StationView, kind: ChannelKind, title: String, label: String, air: OnAir?, desk: Desk, now: Instant) = Card(label, Ink.lime) {
    var open by rememberSaveable(kind.type) { mutableStateOf(false) }
    val all = view.broadcasts(kind.type)
    Title(title)
    if (all.isEmpty()) return@Card Note(kind.summary, Ink.soft)
    if (kind.channels.isEmpty()) Note(kind.summary, Ink.soft)
    // What only another device found is never hidden behind a press.
    val first = all.filterIndexed { i, one -> i < FIRST || one.onlyOthers }
    if (!open) Flow { for (one in first) Play(one, kind.type, air, desk) }
    else for (one in all) Line(one.channel.name ?: one.channel.title, (listOf(station(one.station)) + one.others.map { witness(it, now) }).joinToString("\n")) { Play(one, kind.type, air, desk) }
    Small(if (open) "Show less" else if (all.size > first.size) "All ${all.size}, and who found them" else "Who found them") { open = !open }
    if (open && kind.more > 0) Note("${kind.more} weaker ones are only on the station’s page. You can type them above.")
}

@Composable
private fun Play(one: Listed, type: String, air: OnAir?, desk: Desk) {
    val channel = one.channel
    val what = broadcast(channel, type)
    val on = air != null && air.phase != Phase.ENDED && Dial.near(air.broadcast.frequencyHz) == Dial.near(channel.frequency_hz)
    val names = one.others.filter { it.state == Seen.FOUND }.map { it.name }
    val only = names.takeIf { one.onlyOthers }
    val label = listOfNotNull(channel.title.takeIf { what.medium == Medium.WATCH || only != null }, only?.let { "found by ${it.joinToString()}" }).joinToString(", ").ifEmpty { null }
    Small(channel.name ?: channel.channel?.toString() ?: exact(channel.frequency_hz), icon = if (only != null) Icons.phone else null, on = on, label = label) { desk.listen(what) }
}

/** What this phone and other devices find themselves. None of it can be played, so none of it has a button. */
@Composable
fun NearCard(shown: Shown, view: StationView, desk: Desk, now: Instant) = Card("FOUND BY PHONES AND DEVICES", Ink.teal) {
    Title("Found, with nothing to play")
    val phone = shown.phone
    if (!phone.on) Line("This phone", "Switched off, under Phone") else for (sense in listOf(Sense.CELLS, Sense.WIFI, Sense.BLUETOOTH)) {
        val words = when {
            sense in shown.off -> "Switched off, under Phone"
            sense == Sense.CELLS -> when (val look = phone.cells) {
                null -> "Looking for the first time"
                is CellLook.Found -> count(look.count, "cell", "cells") + (look.strongestDbm?.let { ", strongest ${dbm(it)}" } ?: "")
                CellLook.Nothing -> "Looked, and found none"
                is CellLook.NotLooked -> "Could not look. ${look.why.words}"
            }
            else -> Nearby.entries.first { it.sense == sense }.let { kind ->
                when (val look = phone.nearby[kind]) {
                    null -> "Looking for the first time"
                    is NearbyLook.Found -> things(kind, look.count) + (look.strongestDbm?.let { ", strongest ${dbm(it)}" } ?: "")
                    NearbyLook.Nothing -> "Looked, and found none"
                    is NearbyLook.NotLooked -> "Could not look. ${look.why.words}"
                }
            }
        }
        Line(name(sense), words) { Pill("This phone") }
    }
    val others = view.elsewhere
    for (one in others?.devices.orEmpty()) if (one.source != desk.sourceId) Line(one.name, "${counts(one.findings)}. ${ago(java.time.Duration.between(one.findings.maxOf { it.at }, now))}")
    for (one in others?.others.orEmpty()) Line("${exact(one.frequencyHz)} MHz", (listOf(one.title) + one.witnesses.map { witness(it, now) }).joinToString("\n"))
    Note("Mobile, Wi-Fi and Bluetooth are private. They are only counted, without names.")
}
