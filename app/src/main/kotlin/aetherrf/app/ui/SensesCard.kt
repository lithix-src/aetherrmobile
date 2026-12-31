package aetherrf.app.ui

import aetherrf.core.CellGroup
import aetherrf.core.CellLook
import aetherrf.core.ConnectionLook
import aetherrf.core.FieldLook
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.PhoneState
import aetherrf.core.Sense
import aetherrf.core.WhyNot
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/** What the phone itself senses now, small. The curves of the last hour open below. */
@Composable
fun SensesCard(phone: PhoneState, off: Set<Sense>, now: Instant, findable: Boolean = false) = Card("THIS PHONE SENSES", Ink.teal) {
    var curves by rememberSaveable { mutableStateOf(false) }
    val cellsWhy = (phone.cells as? CellLook.NotLooked)?.why
    Pair {
        Tile(Icons.tower, name(Sense.CELLS)) { if (Sense.CELLS in off) SwitchedOff() else Cells(phone.cells) }
        Tile(Icons.wifi, name(Sense.WIFI)) { if (Sense.WIFI in off) SwitchedOff() else Around(Nearby.WIFI, phone.nearby[Nearby.WIFI], cellsWhy) }
    }
    Pair {
        Tile(Icons.bluetooth, name(Sense.BLUETOOTH)) { if (Sense.BLUETOOTH in off) SwitchedOff() else Around(Nearby.BLUETOOTH, phone.nearby[Nearby.BLUETOOTH], cellsWhy) }
        Tile(Icons.connection, "Connection") { Connection(phone.connection) }
    }
    Field(phone, Sense.MAGNETIC in off)
    Note(if (phone.place != null) "Place known. ${if (findable) "Reports have only a square of about 1 km. The exact place is sent only to find this phone" else "Only a square of about 1 km leaves this phone"}." else "Place not known well enough. Reports go without one.")
    if (curves) Curves(phone, off, now)
    Small(if (curves) "Hide the curves" else "Show the curves") { curves = !curves }
}

@Composable
private fun Pair(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun RowScope.Tile(icon: ImageVector, name: String, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.weight(1f).fillMaxHeight().background(Ink.raised, RoundedCornerShape(8.dp)).padding(10.dp), Arrangement.spacedBy(4.dp),
) { Named(icon, name); content() }

@Composable
private fun ColumnScope.Cells(look: CellLook?) = when (look) {
    null -> Note("Looking", Ink.soft)
    is CellLook.Found -> {
        Words(look.strongestDbm?.let(::dbm) ?: count(look.count, "tower", "towers"), Type.head(21))
        Note("Strongest of ${look.count}", Ink.soft)
        look.strongestDbm?.let { Level((it + 130) / 80f) }
        Unit
    }
    CellLook.Nothing -> Note("Looked, and found none", Ink.soft)
    is CellLook.NotLooked -> { Title("Could not look", Type.head(17)); CouldNot(look.why) }
}

@Composable
private fun ColumnScope.Around(kind: Nearby, look: NearbyLook?, cellsWhy: WhyNot?) = when (look) {
    null -> Note("Looking", Ink.soft)
    is NearbyLook.Found -> {
        // The number and its word are one text, so that a screen reader says them together.
        Words(things(kind, look.count), Type.head(21))
        Note(look.strongestDbm?.let { "Strongest ${dbm(it)}" } ?: "No level", Ink.soft)
        look.strongestDbm?.let { Level((it + 110) / 80f) }
        Unit
    }
    NearbyLook.Nothing -> Note("Looked, and found none", Ink.soft)
    is NearbyLook.NotLooked -> {
        Title("Could not look", Type.head(17))
        // The tile of the cell towers says the same then, and has the button.
        CouldNot(look.why, offer = look.why != cellsWhy)
    }
}

@Composable
private fun Level(part: Float) = Bar(part, Ink.teal, Modifier.fillMaxWidth().padding(top = 4.dp), ground = Ink.line)

@Composable
private fun Connection(look: ConnectionLook?) {
    val big = when (look) {
        is ConnectionLook.Reached -> "${look.delayMs} ms"
        is ConnectionLook.None -> "None"
        is ConnectionLook.Silent -> "No answer"
        null -> "Asking"
    }
    Words(big, Type.head(21))
    Note(when (look) {
        is ConnectionLook.Reached -> "To the station over ${via(look.via)}" + (look.speedKbps?.let { ". Android expects ${speed(it)}" } ?: "")
        is ConnectionLook.None -> "Since ${clock(look.since)}. This place is reported as one without a network."
        is ConnectionLook.Silent -> "The phone has a network, and the station has not answered since ${clock(look.since)}. Nobody knows why, so it is not reported as a dead spot."
        null -> "How long the station takes to answer"
    }, Ink.soft)
}

/** It is only shown, because the station has no place for it. */
@Composable
private fun ColumnScope.Field(phone: PhoneState, off: Boolean) {
    if (off) return Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Named(Icons.magnet, name(Sense.MAGNETIC)); SwitchedOff() }
    when (val look = phone.field) {
        null -> Named(Icons.magnet, "${name(Sense.MAGNETIC)}: looking")
        is FieldLook.NotLooked -> { Named(Icons.magnet, "${name(Sense.MAGNETIC)}: could not look"); CouldNot(look.why) }
        is FieldLook.Measured -> {
            Named(Icons.magnet, "${name(Sense.MAGNETIC)} ${look.microtesla.roundToInt()} µT, stays on this phone")
            if (!look.reliable) Note("The phone is not sure of this value. Move it in the shape of an 8.", Ink.amberInk)
        }
    }
}

@Composable
private fun ColumnScope.Curves(phone: PhoneState, off: Set<Sense>, now: Instant) {
    if (Sense.CELLS !in off) {
        Rule()
        Title("Cell towers", Type.text(14, 600))
        if (phone.history.any { it.strongestDbm != null }) LevelChart(phone.history, now) else Note("No level of a cell tower yet.", Ink.soft)
        (phone.cells as? CellLook.Found)?.groups?.forEach { Group(it) }
    }
    if (Sense.MAGNETIC !in off) {
        Rule()
        Title("Magnetic field", Type.text(14, 600))
        val lately = phone.fields.mapNotNull { it.microtesla }.map { it.roundToInt() }
        Note(if (lately.isEmpty()) "Nothing measured yet." else if (lately.min() == lately.max()) "Lately the same" else "Lately ${lately.min()} to ${lately.max()} µT", Ink.soft)
        FieldChart(phone.fields)
    }
}

@Composable
private fun Group(one: CellGroup) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Words(one.technology.uppercase(Locale.ROOT), Type.mono(12.5, 600), Modifier.width(30.dp))
    Words(count(one.count, "tower", "towers"), Type.text(13, color = Ink.soft), Modifier.width(70.dp))
    Bar(one.strongestDbm?.let { (it + 130) / 80f } ?: 0f, Ink.teal, Modifier.weight(1f))
    Words(one.strongestDbm?.let(::dbm) ?: "no level", Type.mono(12).copy(textAlign = TextAlign.End), Modifier.width(74.dp))
}
