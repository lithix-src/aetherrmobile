package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.core.BaseTile
import aetherrf.core.MapWindow
import aetherrf.core.Mercator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/** One piece of the map, ready to be drawn. The colors are those of the station's page. */
class DrawnTile(val tile: BaseTile) {
    // The paths are in small units from the corner of the tile, so that the rounding of a Float stays below a pixel.
    private val lines = tile.land + tile.lakes + tile.borders + tile.states
    val left = lines.minOfOrNull { it.filterIndexed { i, _ -> i % 2 == 0 }.minOrNull() ?: 1.0 } ?: 0.0
    val top = lines.minOfOrNull { it.filterIndexed { i, _ -> i % 2 == 1 }.minOrNull() ?: 1.0 } ?: 0.0
    val land = path(tile.land, true)
    val lakes = path(tile.lakes, true).apply { fillType = PathFillType.EvenOdd }
    val borders = path(tile.borders, false)
    val states = path(tile.states, false)

    private fun path(lines: List<DoubleArray>, closed: Boolean) = Path().apply {
        for (line in lines) {
            for (i in line.indices step 2) {
                val x = ((line[i] - left) * UNITS).toFloat(); val y = ((line[i + 1] - top) * UNITS).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            if (closed) close()
        }
    }

    companion object { const val UNITS = 1e5 }
}

private val SEA = Color(0xFF0A151C)
private val LAND = Color(0xFF1F2C33)
private val BORDER = Color(0xFF60747F)
private val STATE = Color(0xFF33444D)
private val GRID = Color(0xFF14242D)
private val DEGREES = Color(0xFF5D737E)
private val TOWN = Color(0xFF9FB0B8)
private val MARK = Color(0xFF7E929C)
private val HALO = Color(0xFF121B20)

/** Where a point of the world is on this picture. */
fun DrawScope.at(view: MapWindow, x: Double, y: Double) = Offset(((Mercator.near(x, view.x) - view.x) * view.width + size.width / 2).toFloat(), ((y - view.y) * view.width + size.height / 2).toFloat())

/** Draws the map without what is on it. If some pieces of a near view are missing, the picture of the whole world stands in for them. */
fun DrawScope.base(view: MapWindow, tiles: Map<String, DrawnTile>, words: TextMeasurer) {
    drawRect(SEA)
    val labels = grid(view, words)
    val world = tiles[Desk.WORLD]
    if (world != null) {
        val wanted = if (view.zoom >= BaseTile.DETAIL) BaseTile.wanted(view, size.width, size.height, world.tile) else emptyList()
        val near = wanted.isNotEmpty() && wanted.all { it.name in tiles }
        val parts = if (near) wanted.map { tiles.getValue(it.name) to it.turn } else (-1..1).filter { (it + 1 - view.x) * view.width > -size.width / 2 && (it - view.x) * view.width < size.width / 2 }.map { world to it }
        val scale = (view.width / DrawnTile.UNITS).toFloat()
        val line = Stroke(1.dp.toPx() / scale)
        fun each(paint: DrawScope.(DrawnTile) -> Unit) = parts.forEach { (tile, turn) ->
            withTransform({
                translate(((tile.left + turn - view.x) * view.width + size.width / 2).toFloat(), ((tile.top - view.y) * view.width + size.height / 2).toFloat())
                scale(scale, scale, Offset.Zero)
            }) { paint(tile) }
        }
        // The line around the land has its color. It only closes the hair between two pieces.
        each { drawPath(it.land, LAND); drawPath(it.land, LAND, style = line) }
        each { drawPath(it.lakes, SEA) }
        each { drawPath(it.states, STATE, style = line); drawPath(it.borders, BORDER, style = line) }
        if (near) names(view, parts, words)
    }
    labels()
}

private val STEPS = listOf(30.0, 15.0, 10.0, 5.0, 2.0, 1.0, .5, .2, .1)
private fun degrees(v: Double, plus: Char, minus: Char) = String.format(Locale.ROOT, "%.1f", abs(v)).removeSuffix(".0") + "°" + if (v > 0.01) plus else if (v < -0.01) minus else ""

private fun DrawScope.grid(view: MapWindow, words: TextMeasurer): () -> Unit {
    val step = STEPS.lastOrNull { it / 360 * view.width >= 90.dp.toPx() } ?: STEPS.first()
    val style = Type.mono(9.5, color = DEGREES)
    val said = mutableListOf<Pair<String, Offset>>()
    var lon = ceil(Mercator.lon(view.x - size.width / 2 / view.width) / step) * step
    while (true) {
        val x = ((Mercator.x(lon) - view.x) * view.width + size.width / 2).toFloat()
        if (x > size.width) break
        drawLine(GRID, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        said += degrees(((lon + 180) % 360 + 360) % 360 - 180, 'E', 'W') to Offset(x + 4.dp.toPx(), size.height - 16.dp.toPx())
        lon += step
    }
    var lat = ceil(Mercator.lat(view.y + size.height / 2 / view.width) / step) * step
    while (lat < 85) {
        val y = ((Mercator.y(lat) - view.y) * view.width + size.height / 2).toFloat()
        if (y < 0) break
        drawLine(GRID, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        said += degrees(lat, 'N', 'S') to Offset(6.dp.toPx(), y - 14.dp.toPx())
        lat += step
    }
    // The upper edge has the buttons.
    return { for ((text, where) in said) if (where.y > 56.dp.toPx() && where.x < size.width - 34.dp.toPx() && (where.x > 40.dp.toPx() || where.y < size.height - 34.dp.toPx())) drawText(words, text, where, style, maxLines = 1, softWrap = false) }
}

private fun DrawScope.names(view: MapWindow, parts: List<Pair<DrawnTile, Int>>, words: TextMeasurer) {
    val taken = mutableListOf<Rect>()
    val all = parts.flatMap { (tile, turn) -> tile.tile.names.filter { it.zoom <= view.zoom + 0.6 }.map { it to turn } }.sortedBy { it.first.zoom }
    for ((one, turn) in all) {
        val at = Offset(((one.x + turn - view.x) * view.width + size.width / 2).toFloat(), ((one.y - view.y) * view.width + size.height / 2).toFloat())
        if (at.x < 0 || at.y < 0 || at.x > size.width || at.y > size.height - 20.dp.toPx()) continue
        val town = one.kind == BaseTile.Kind.TOWN
        val ink = if (town) TOWN else MARK
        val text = words.measure(one.name, Type.text(if (town) 11 else 10, 500, ink), softWrap = false, maxLines = 1)
        val box = Rect(at.x - 4.dp.toPx(), at.y - 8.dp.toPx(), at.x + text.size.width + 10.dp.toPx(), at.y + 8.dp.toPx())
        if (taken.any { it.overlaps(box) }) continue
        taken += box
        if (town) drawCircle(ink, 1.8.dp.toPx(), at) else drawRect(ink, at - Offset(2.dp.toPx(), 2.dp.toPx()), Size(4.dp.toPx(), 4.dp.toPx()))
        val where = at + Offset(6.dp.toPx(), -text.size.height / 2f)
        drawText(text, HALO, where, drawStyle = Stroke(3.dp.toPx()))
        drawText(text, ink, where, drawStyle = Fill) // Else it keeps the style of the line around it.
    }
}
