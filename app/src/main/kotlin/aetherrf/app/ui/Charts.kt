package aetherrf.app.ui

import aetherrf.core.FieldAt
import aetherrf.core.Level
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant

/** A scale of tens around the levels, and never of less than 30 dB, so that small changes do not look large. */
fun scale(known: List<Int>): IntRange {
    if (known.isEmpty()) return -110..-80
    val low = Math.floorDiv(known.min() - 5, 10) * 10
    return low..maxOf(low + 30, -Math.floorDiv(-known.max() - 5, 10) * 10)
}

/** Draws a line through the points, and leaves a gap where there is none. A point alone between two gaps is a dot. */
private fun DrawScope.curve(points: List<Offset?>, widthDp: Double) {
    val path = Path()
    var before: Offset? = null
    points.forEachIndexed { i, at ->
        if (at != null && before == null) {
            path.moveTo(at.x, at.y)
            if (points.getOrNull(i + 1) == null) drawCircle(Ink.teal, widthDp.dp.toPx(), at)
        } else if (at != null) path.lineTo(at.x, at.y)
        before = at
    }
    drawPath(path, Ink.teal, style = Stroke(widthDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The strongest cell tower since the app was opened, up to an hour. */
@Composable
fun LevelChart(history: List<Level>, now: Instant) {
    val known = history.mapNotNull { it.strongestDbm }
    val said = if (known.isEmpty()) "No level of a cell tower yet" else "Strongest cell tower lately, between ${known.min()} and ${known.max()} dBm"
    val scale = scale(known)
    val (low, high) = scale.first to scale.last
    val newest = history.lastOrNull()?.at ?: now
    val span = Duration.between(history.firstOrNull()?.at ?: now, newest).toMillis().coerceAtLeast(60_000)
    Column(Modifier.semantics { contentDescription = said }) {
        Row(Modifier.fillMaxWidth().height(84.dp)) {
            Column(Modifier.width(34.dp).height(84.dp).padding(end = 6.dp), Arrangement.SpaceBetween) {
                for (v in listOf(high, (high + low) / 2, low)) Words(minus(v), Type.mono(10.5, color = Ink.dim).copy(textAlign = TextAlign.End), Modifier.fillMaxWidth())
            }
            Canvas(Modifier.weight(1f).height(84.dp).padding(vertical = 7.dp)) {
                for (i in 0..2) (size.height * i / 2).let { drawLine(Ink.line, Offset(0f, it), Offset(size.width, it), 1.dp.toPx()) }
                val points = history.map { one ->
                    one.strongestDbm?.let { dbm ->
                        val x = 1f - Duration.between(one.at, newest).toMillis().toFloat() / span
                        Offset(size.width * x, size.height * ((high - dbm).toFloat() / (high - low)).coerceIn(0f, 1f))
                    }
                }
                curve(points, 1.8)
                points.lastOrNull()?.let { drawCircle(Ink.lime, 4.dp.toPx(), it) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 34.dp, top = 2.dp), Arrangement.SpaceBetween) {
            Words(ago(Duration.ofMillis(span)), Type.mono(10.5, color = Ink.dim))
            Words("now", Type.mono(10.5, color = Ink.dim))
        }
    }
}

/** The magnetic field of the last hour, small. Its scale is never less than 10 µT, so that small changes do not look large. */
@Composable
fun FieldChart(fields: List<FieldAt>) {
    val known = fields.mapNotNull { it.microtesla }
    if (known.size < 2) return
    val middle = (known.min() + known.max()) / 2
    val span = maxOf(10.0, (known.max() - known.min()) * 1.2)
    val from = fields.first().at
    val all = Duration.between(from, fields.last().at).toMillis().coerceAtLeast(1)
    // The numbers stand above it in words.
    Canvas(Modifier.fillMaxWidth().height(30.dp)) {
        curve(fields.map { one ->
            one.microtesla?.let { Offset(size.width * Duration.between(from, one.at).toMillis() / all, (size.height * (0.5 - (it - middle) / span)).toFloat()) }
        }, 1.5)
    }
}

/** The spectrum of the station's look. A part without data is a gap. */
@Composable
fun SpectrumChart(points: List<Double?>, fromHz: Long, toHz: Long, said: String) {
    val known = points.filterNotNull()
    if (known.isEmpty()) return
    val low = known.min()
    val high = maxOf(known.max(), low + 20)
    Column(Modifier.semantics { contentDescription = said }) {
        Canvas(Modifier.fillMaxWidth().height(70.dp).padding(vertical = 3.dp)) {
            drawLine(Ink.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            curve(points.mapIndexed { i, v -> v?.let { Offset(size.width * i / (points.size - 1).coerceAtLeast(1), (size.height * (1 - (it - low) / (high - low))).toFloat()) } }, 1.5)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Words(mhz(fromHz), Type.mono(10.5, color = Ink.dim))
            Words(mhz(toHz) + " MHz", Type.mono(10.5, color = Ink.dim))
        }
    }
}
