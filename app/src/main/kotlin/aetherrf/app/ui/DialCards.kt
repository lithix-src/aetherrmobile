package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.CellLook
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant

private const val MOST = 40
private val KINDS = listOf(Triple(Dial.TELEVISION, "TV", "channels"), Triple(Dial.FM, "FM", "stations"), Triple(Dial.WEATHER, "Weather", "stations"))

/** One kind of broadcast at a time, all of it as numbers in a grid. */
@Composable
fun ChooseCard(view: StationView, does: DeskShown, air: OnAir?, desk: Desk, now: Instant) = Card("", Ink.lime) {
    val kinds = KINDS.filter { (type) -> (if (type == Dial.TELEVISION) does.rights.watch else does.rights.listen) != null }
    // What plays when the screen opens is what someone wants to see first.
    var chosen by rememberSaveable { mutableStateOf(air?.let { Dial.near(it.broadcast.frequencyHz)?.first }) }
    val (type, _, many) = kinds.firstOrNull { it.first == chosen } ?: kinds.first()
    if (kinds.size > 1) Segments(kinds.map { it.second }, kinds.indexOfFirst { it.first == type }) { chosen = kinds[it].first }
    DialField(view, does, desk) { chosen = it }
    val kind = view.channels.firstOrNull { it.type == type }
    if (kind == null) return@Card Note(if (view.channels.isEmpty()) "This station does not list what arrives. Update it to choose here, or type a frequency." else "The station has no list of these.", Ink.soft)
    val all = view.broadcasts(type).sortedBy { it.channel.frequency_hz } // People look for a number, not for the strongest.
    if (all.isEmpty()) return@Card Note(kind.summary, Ink.soft)
    if (kind.channels.isEmpty()) Note(kind.summary, Ink.soft)
    Grid(all, type, air, desk)
    val dim = all.any { it.dim }
    val others = all.any { it.onlyOthers }
    if (dim || others) Note(listOfNotNull("Dimmed: not in the station’s newest look.".takeIf { dim }, "With a phone: only another device found it.".takeIf { others }).joinToString(" "))
    if (kind.more > 0) Note("${kind.more} weaker ones are only on the station’s page. You can type them above.")
    WhoFound(all, many, now)
}

private val Listed.dim get() = station != "here" && !onlyOthers
private fun number(one: Listed) = one.channel.channel?.toString() ?: exact(one.channel.frequency_hz)

@Composable
private fun Grid(all: List<Listed>, type: String, air: OnAir?, desk: Desk) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val across = (maxWidth / TILE.dp).toInt().coerceAtLeast(4)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in all.chunked(across)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (one in row) Tile(one, type, air, desk, Modifier.weight(1f))
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private const val TILE = 58 // Five of them fit beside each other on a phone.

@Composable
private fun Tile(one: Listed, type: String, air: OnAir?, desk: Desk, modifier: Modifier) {
    val channel = one.channel
    val on = air != null && air.phase != Phase.ENDED && Dial.near(air.broadcast.frequencyHz) == Dial.near(channel.frequency_hz)
    val names = one.others.filter { it.state == Seen.FOUND }.map { it.name }
    val label = listOfNotNull(channel.title, channel.name, if (one.onlyOthers) "found by ${names.joinToString()}" else if (one.dim) "not in the station’s newest look" else null).joinToString(", ")
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.height(48.dp).clip(shape).background(if (on) Ink.limeOn else if (one.dim) Ink.card else Ink.raised).border(1.dp, if (on) Ink.lime else if (one.dim) Ink.line else Ink.line2, shape)
            .clickable(role = Role.Button) { desk.listen(broadcast(channel, type)) }.semantics { contentDescription = label; if (on) selected = true }.padding(horizontal = 3.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (one.onlyOthers) Icon(Icons.phone, Ink.teal, 12)
            OneLine(number(one), Type.text(15, 600, if (one.dim && !on) Ink.dim else Ink.ink))
        }
        channel.name?.let { OneLine(it, Type.text(10, color = Ink.soft)) }
    }
}

/** Who found what, closed until someone asks. Only what differs has a line of its own. */
@Composable
private fun WhoFound(all: List<Listed>, many: String, now: Instant) {
    var open by rememberSaveable { mutableStateOf(false) }
    Small(if (open) "Hide who found them" else "Who found them") { open = !open }
    if (!open) return
    for ((state, these) in all.groupBy { it.station }.entries.sortedBy { it.key != "here" }) Note("${station(state)}: ${if (state == "here") "${these.size} $many" else these.joinToString { number(it) }}", Ink.soft)
    for (one in all) if (one.others.isNotEmpty()) Line(one.channel.name ?: one.channel.title, one.others.joinToString("\n") { witness(it, now) })
}

/** Any broadcast, also one that no list has. */
@Composable
private fun DialField(view: StationView, does: DeskShown, desk: Desk, opened: (String) -> Unit) {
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
            else -> { focus.clearFocus(); text = ""; Dial.near(what.frequencyHz)?.let { opened(it.first) }; desk.listen(what); null }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(
            text, { text = it.take(MOST); said = null }, Modifier.weight(1f).semantics { contentDescription = "Frequency or channel" }, textStyle = Type.text(15), singleLine = true, cursorBrush = SolidColor(Ink.lime),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
            decorationBox = { field ->
                val shape = RoundedCornerShape(8.dp)
                Box(Modifier.background(Ink.ground, shape).border(1.dp, Ink.line2, shape).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 9.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) OneLine("Any other: 98.5 or 25", Type.text(15, color = Ink.dim))
                    field()
                }
            },
        )
        val watch = what?.medium == Medium.WATCH
        Small(if (what == null) "Play" else if (watch) "Watch" else "Listen", Kind.MAIN, enabled = text.isNotBlank(), label = "Play what you typed") { go() }
    }
    val problem = said
    if (problem != null) Note(problem, Ink.amberInk)
    else if (what != null) {
        val plain = Dial.near(what.frequencyHz)!!.let { Dial.channel(it.first, it.second).title }
        Note((if (what.medium == Medium.WATCH) "Television, " else "Radio, ") + listOfNotNull(plain, what.title.takeIf { it != plain }).joinToString(", "), Ink.soft)
    }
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
