package aetherrf.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun Words(text: String, style: TextStyle = Type.text(), modifier: Modifier = Modifier) = BasicText(text, modifier, style)

@Composable
fun Title(text: String, style: TextStyle = Type.head(), modifier: Modifier = Modifier) = BasicText(text, modifier.semantics { heading() }, style)

@Composable
fun Icon(which: ImageVector, color: Color, size: Int = 20) = Image(which, null, Modifier.size(size.dp), colorFilter = ColorFilter.tint(color))

/** A card with a colored edge, as on the station's page. */
@Composable
fun Card(label: String, color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp, 6.dp, 6.dp, 16.dp)).background(Ink.card)
            .drawBehind { drawRect(color, size = Size(6.dp.toPx(), size.height)) }.padding(start = 20.dp, top = 14.dp, end = 14.dp, bottom = 14.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        if (label.isNotEmpty()) Words(label, Type.mono(10.5, 600, color).copy(letterSpacing = Type.mono(10.5).fontSize * .12f))
        content()
    }
}

enum class Kind { MAIN, PLAIN, DANGER }

@Composable
fun Button(text: String, kind: Kind = Kind.PLAIN, enabled: Boolean = true, modifier: Modifier = Modifier, icon: ImageVector? = null, press: () -> Unit) {
    val (ground, line, ink) = when {
        !enabled -> Triple(Ink.raised, Ink.line, Ink.dim)
        kind == Kind.MAIN -> Triple(Ink.lime, Ink.lime, Ink.limeInk)
        kind == Kind.DANGER -> Triple(Color.Transparent, Ink.redLine, Ink.redInk)
        else -> Triple(Ink.raised, Ink.line2, Ink.ink)
    }
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(ground).border(1.dp, line, CircleShape)
            .clickable(enabled, role = Role.Button, onClick = press).padding(horizontal = 18.dp, vertical = 8.dp),
        Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, ink, 18) }
            Words(text, Type.text(15, 600, ink).copy(textAlign = TextAlign.Center))
        }
    }
}

/** The one switch that turns everything off. The whole bar can be pressed. */
@Composable
fun SwitchBar(title: String, below: String, on: Boolean, ground: Color, line: Color, press: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(ground).border(1.dp, line, shape).toggleable(on, role = Role.Switch, onValueChange = press)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Words(title, Type.head(17))
            Words(below, Type.text(13, color = Ink.soft))
        }
        Knob(on, 60, 34)
    }
}

@Composable
private fun Knob(on: Boolean, width: Int, height: Int) = Box(
    Modifier.size(width.dp, height.dp).clip(CircleShape).background(if (on) Ink.limeOn else Ink.raised).border(1.dp, if (on) Ink.lime else Ink.line2, CircleShape).padding(4.dp),
    if (on) Alignment.CenterEnd else Alignment.CenterStart,
) { Box(Modifier.size((height - 8).dp).background(if (on) Ink.lime else Ink.dim, CircleShape)) }

/** The switch of one sense. The whole row can be pressed. */
@Composable
fun SwitchRow(icon: ImageVector, title: String, below: String, on: Boolean, press: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = press).padding(vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Icon(icon, if (on) Ink.lime else Ink.soft, 22)
    Column(Modifier.weight(1f)) { Words(title, Type.text(14, 600)); Note(below, Ink.soft) }
    Knob(on, 48, 28)
}

/** One of a few choices. */
@Composable
fun Segments(names: List<String>, chosen: Int, press: (Int) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().height(44.dp).clip(shape).border(1.dp, Ink.line2, shape)) {
        names.forEachIndexed { i, name ->
            val here = i == chosen
            if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(Ink.line2))
            Box(Modifier.weight(1f).fillMaxHeight().background(if (here) Ink.limeOn else Ink.raised).selectable(here, role = Role.RadioButton) { press(i) }, Alignment.Center) {
                Words(name, Type.text(13, 600, if (here) Ink.lime else Ink.ink))
            }
        }
    }
}

@Composable
fun Pill(text: String, ground: Color = Ink.raised, ink: Color = Ink.soft) =
    Words(text, Type.mono(11.5, 500, ink), Modifier.clip(CircleShape).background(ground).padding(horizontal = 11.dp, vertical = 4.dp))

/** How much of a scale is filled. The number stands beside it in words, so it has none of its own. */
@Composable
fun Bar(part: Float, color: Color, modifier: Modifier = Modifier, ground: Color = Ink.raised) = Box(
    modifier.height(6.dp).clip(CircleShape).background(ground)
        .drawBehind { drawRect(color, size = Size(size.width * part.coerceIn(0f, 1f), size.height)) },
)

@Composable
fun TwoSides(left: String, right: String) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(16.dp)) {
    Words(left, Type.text(13.5, color = Ink.soft))
    Words(right, Type.text(13.5, 500).copy(textAlign = TextAlign.End), Modifier.weight(1f))
}

@Composable
fun Note(text: String, color: Color = Ink.dim) = Words(text, Type.text(13, color = color))

@Composable
fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.line))

@Composable
fun Top(dot: Color, words: String) = Column {
    Row(Modifier.fillMaxWidth().height(56.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(
            Modifier.fillMaxHeight().clip(RoundedCornerShape(bottomStart = 26.dp)).background(Ink.frame).padding(start = 16.dp, end = 20.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.mark, Ink.lime, 26)
            Words("AetherRF", Type.head(20))
        }
        Row(Modifier.padding(end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Words(words, Type.text(14, color = Ink.soft))
        }
    }
    Row(Modifier.fillMaxWidth().height(5.dp), Arrangement.spacedBy(2.dp)) {
        for ((part, color) in listOf(62f to Ink.frame, 26f to Ink.frame2, 12f to Ink.limeLine)) Spacer(Modifier.weight(part).fillMaxHeight().background(color))
    }
}

@Composable
fun Gap(width: Int) = Spacer(Modifier.width(width.dp))

/** A button only as wide as its words. label is what a screen reader says, if the words alone are not enough. */
@Composable
fun Small(text: String, kind: Kind = Kind.PLAIN, icon: ImageVector? = null, on: Boolean = false, enabled: Boolean = true, label: String? = null, press: () -> Unit) {
    val (ground, line, ink) = when {
        !enabled -> Triple(Ink.raised, Ink.line, Ink.dim)
        on -> Triple(Ink.limeOn, Ink.lime, Ink.ink)
        kind == Kind.MAIN -> Triple(Ink.lime, Ink.lime, Ink.limeInk)
        kind == Kind.DANGER -> Triple(Ink.redGround, Ink.redLine, Ink.redInk)
        else -> Triple(Ink.raised, Ink.line2, Ink.ink)
    }
    Row(
        Modifier.heightIn(min = 44.dp).clip(CircleShape).background(ground).border(1.dp, line, CircleShape)
            .clickable(enabled, role = Role.Button, onClick = press).semantics { label?.let { contentDescription = it }; if (on) selected = true }.padding(horizontal = 15.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, ink, 17) }
        if (text.isNotEmpty()) Words(text, Type.text(13, 600, ink))
    }
}

/** Things beside each other, on as many lines as they need. */
@Composable
fun Flow(content: @Composable FlowRowScope.() -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), content = content)

/** The small colored word on top of a card, with something short at the other side. */
@Composable
fun Label(text: String, color: Color, right: String = "") = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Words(text, Type.mono(10.5, 600, color).copy(letterSpacing = Type.mono(10.5).fontSize * .12f), Modifier.weight(1f))
    if (right.isNotEmpty()) Words(right, Type.text(12.5, color = Ink.dim))
}

/** Something with a name and a line below, and what belongs to it at the right. */
@Composable
fun Line(title: String, below: String, left: (@Composable () -> Unit)? = null, right: @Composable RowScope.() -> Unit = {}) = Column {
    Rule()
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        left?.invoke()
        Column(Modifier.weight(1f)) { Words(title, Type.text(14, 600)); if (below.isNotEmpty()) Words(below, Type.text(12.5, color = Ink.dim)) }
        right()
    }
}
