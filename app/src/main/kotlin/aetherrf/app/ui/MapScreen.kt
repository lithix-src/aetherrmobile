package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.BaseTile
import aetherrf.core.Listened
import aetherrf.core.MapView
import aetherrf.core.MapWindow
import aetherrf.core.Mercator
import aetherrf.core.Own
import aetherrf.core.Sender
import aetherrf.core.Square
import aetherrf.core.StationPlace
import aetherrf.core.Whereabouts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos

private const val AGAIN_MS = 30_000L
private const val SOON_MS = 5_000L
private const val EARTH_ROUND_M = 40_075_017.0
private val BLUE = Color(0xFF8FA0FF)
private val RED = Color(0xFFE5636B)

/** Where this phone and the station are, who said where, and where this phone had a network or none. Nothing here uses the station's radio. */
@Composable
fun MapScreen(shown: Shown, does: DeskShown, desk: Desk, now: Instant, whereabouts: Whereabouts) = Screen(shown) {
    var senders by rememberSaveable { mutableStateOf(true) }
    var phone by rememberSaveable { mutableStateOf(true) }
    var lastHour by rememberSaveable { mutableStateOf(false) }
    var part by rememberSaveable { mutableStateOf(0) }
    var asked by remember { mutableStateOf(false) } // Until someone leaves the map.
    val wanted = shown.phone.on || asked
    val own = ownPlace(wanted, whereabouts)
    Unpictured(wanted)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(desk, lifecycle) {
        // Out of sight Android may cut the network, so nothing is read then, and what is under way ends.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val reading = desk.readMap()
                val read = try { reading.await() } finally { reading.cancel() }
                delay(if (read) AGAIN_MS else SOON_MS)
            }
        }
    }
    Title("Map", Type.head(22))
    Flow {
        Small("Aircraft and ships", on = senders) { senders = !senders }
        Small("This phone", on = phone) { phone = !phone }
        Small("Last hour", on = lastHour) { lastHour = !lastHour }
    }
    val view = does.map
    val heard = view?.senders.orEmpty().filter { senders }
    val squares = view?.squares.orEmpty().filter { phone && (!lastHour || Duration.between(it.at, view!!.now).toMinutes() < 60) }
    WorldMap(heard, squares, own as? Own.At, view?.station as? StationPlace.At, view?.now ?: now, now, desk)
    does.mapProblem?.let { Note(it, Ink.amberInk) }
    WhereYouAre(own, wanted, view?.station, now, shown.offers.find) { asked = true }
    Card("", Ink.near) {
        Segments(listOf("Findings", "Heard ${heard.size}", "Key"), part) { part = it }
        when {
            view == null -> Note("Asking the station", Ink.soft)
            part == 0 -> Findings(squares, phone, lastHour)
            part == 1 -> Heard(view, heard, senders)
            else -> Key()
        }
    }
}

@Composable
private fun Findings(squares: List<Square>, on: Boolean, lastHour: Boolean) {
    if (!on) return Note("This phone is switched off above.", Ink.soft)
    if (squares.isEmpty()) return Note("This phone has reported nothing with a place in the last ${if (lastHour) "hour" else "7 days"}. That is not the same as a network everywhere.", Ink.soft)
    val (reached, not) = squares.partition { it.network }
    Line("No network", "Reported by this phone, squares of about 1 km") { Pill(count(not.size, "place", "places"), if (not.isEmpty()) Ink.raised else Ink.redGround, if (not.isEmpty()) Ink.soft else Ink.redInk) }
    val delays = reached.mapNotNull { it.delayMs }.sorted()
    Line("Reaches the station", listOfNotNull(reached.mapNotNull { it.via }.distinct().joinToString(" or ", transform = ::via).takeIf { it.isNotEmpty() }, delays.getOrNull(delays.size / 2)?.let { "$it ms" }).joinToString(", ").replaceFirstChar(Char::uppercase)) {
        Pill(count(reached.size, "place", "places"), Ink.limeGround, Ink.lime)
    }
    Note("Squares are where this phone reported from in the last ${if (lastHour) "hour" else "7 days"}. Other phones are not shown.")
}

@Composable
private fun Heard(view: MapView, heard: List<Sender>, on: Boolean) {
    if (!on) return Note("Aircraft and ships are switched off above.", Ink.soft)
    for (one in heard.sortedByDescending { it.at }) Line(one.name, one.detail) { Words(ago(Duration.between(one.at, view.now)), Type.text(12.5, color = Ink.dim)) }
    fun said(of: Listened?, many: String) = when {
        of == null -> "Nobody listened for $many in the last hour. That is not the same as none."
        of.heard == 0 -> "The station listened for $many in the last hour, and heard none."
        of.withPosition < of.heard -> "${of.heard} $many heard in the last hour, and ${of.withPosition} said where."
        else -> null
    }
    listOfNotNull(said(view.aircraft, "aircraft"), said(view.ships, "ships")).forEach { Note(it, Ink.soft) }
    Note("Each is at the last place that it sent itself. Nothing is moved on.")
}

@Composable
private fun Key() {
    val words = rememberTextMeasurer()
    @Composable fun sign(title: String, below: String, draw: DrawScope.() -> Unit) = Line(title, below, left = { Canvas(Modifier.size(26.dp)) { draw() } })
    val here = Instant.EPOCH
    sign("You", "A circle around it says how far off it may be. Pale after 2 minutes without news") { me(center, 0f, false) }
    sign("The station", "Once someone told it where it is") { station(center, 0f) }
    fun one(kind: Sender.Kind) = Sender(kind, "", 0.0, 0.0, here, 45.0, "")
    sign("An aircraft", "It points where it flies. Pale after 5 minutes") { marker(one(Sender.Kind.AIRCRAFT), center, true, words) }
    sign("A ship", "It points where it goes") { marker(one(Sender.Kind.SHIP), center, true, words) }
    sign("A buoy or beacon", "It marks a place for ships. Some are only on charts, and nothing floats there") { marker(one(Sender.Kind.MARK), center, true, words) }
    sign("A station on land", "It speaks on the ships’ channels, such as one of the coast guard") { marker(one(Sender.Kind.LAND), center, true, words) }
    sign("Reaches the station", "This phone reported from this square") { square(center, size.width * .7f, true) }
    sign("No network", "This phone had none there") { square(center, size.width * .7f, false) }
}

@Composable
private fun WorldMap(senders: List<Sender>, squares: List<Square>, own: Own.At?, station: StationPlace.At?, asOf: Instant, clock: Instant, desk: Desk) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var mine by remember { mutableStateOf<MapWindow?>(null) } // Until someone moves the map, it follows what is on it.
    val tiles by desk.tiles.collectAsState()
    val drawn = remember { mutableStateMapOf<String, DrawnTile>() }
    LaunchedEffect(tiles) {
        for ((name, tile) in tiles) if (name !in drawn) drawn[name] = withContext(Dispatchers.Default) { DrawnTile(tile) }
        drawn.keys.toList().forEach { if (it !in tiles) drawn -= it }
    }
    val words = rememberTextMeasurer(cacheSize = 128)
    val (w, h) = size.width.toFloat() to size.height.toFloat()
    val all = senders.map { it.latitude to it.longitude } + squares.map { it.latitude to it.longitude } +
        listOfNotNull(own?.fix?.let { it.latitude to it.longitude }, station?.let { it.latitude to it.longitude })
    val view = if (size == IntSize.Zero) null else mine?.bound(w, h) ?: MapWindow.around(all, w, h) ?: MapWindow(.5, .35, 0.0).bound(w, h)
    val now by rememberUpdatedState(view)
    val world = tiles[Desk.WORLD]
    LaunchedEffect(view, world) {
        if (world == null || view == null) return@LaunchedEffect desk.wantTiles(emptyList())
        delay(120) // Not for every step of a movement.
        desk.wantTiles(if (view.zoom >= BaseTile.DETAIL) BaseTile.wanted(view, w, h, world) else emptyList())
    }
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.fillMaxWidth().height(320.dp).clip(shape).background(Ink.card).onSizeChanged { size = it }) {
        val planes = senders.count { it.kind == Sender.Kind.AIRCRAFT }; val ships = senders.count { it.kind == Sender.Kind.SHIP }; val others = senders.size - planes - ships
        val said = "Map with ${count(planes, "aircraft", "aircraft")}, ${count(ships, "ship", "ships")}${if (others > 0) ", ${count(others, "other", "others")}" else ""} and ${count(squares.size, "square", "squares")} of this phone" +
            listOfNotNull(", and you".takeIf { own != null }, ", and the station".takeIf { station != null }).joinToString("")
        Canvas(Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = said }.pointerInput(Unit) {
            detectTransformGestures { middle, pan, zoom, _ ->
                val from = now ?: return@detectTransformGestures
                val (wide, high) = this.size.width.toFloat() to this.size.height.toFloat()
                // What is between the fingers stays there.
                val dx = (wide / 2 - middle.x) * (zoom - 1); val dy = (high / 2 - middle.y) * (zoom - 1)
                mine = from.zoomed(zoom.toDouble(), wide, high).moved(pan.x + dx, pan.y + dy, wide, high)
            }
        }) {
            if (view == null) return@Canvas
            base(view, drawn, words)
            for (one in squares.sortedByDescending { it.network }) {
                val at = at(view, Mercator.x(one.longitude), Mercator.y(one.latitude))
                square(at, maxOf(10.dp.toPx(), (one.size / 360 * view.width).toFloat()), one.network)
            }
            // On the ground a pixel stands for less, the farther from the equator.
            fun pixels(metres: Double, lat: Double) = (metres / (EARTH_ROUND_M * cos(lat * PI / 180)) * view.width).toFloat()
            fun at(lat: Double, lon: Double) = at(view, Mercator.x(lon), Mercator.y(lat))
            station?.let { station(at(it.latitude, it.longitude), pixels(it.accuracyM, it.latitude)) }
            own?.let { me(at(it.fix.latitude, it.fix.longitude), pixels(it.fix.accuracyM, it.fix.latitude), it.old(clock)) }
            for (one in senders) marker(one, at(view, Mercator.x(one.longitude), Mercator.y(one.latitude)), Duration.between(one.at, asOf).toMinutes() < 5, words)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), Arrangement.spacedBy(8.dp)) {
            Small("", icon = Icons.plus, label = "Closer") { view?.let { mine = it.zoomed(2.0, w, h) } }
            Small("", icon = Icons.minus, label = "Farther") { view?.let { mine = it.zoomed(.5, w, h) } }
            own?.let { me -> Small("", icon = Icons.place, label = "Center on me") { view?.let { mine = MapWindow(Mercator.x(me.fix.longitude), Mercator.y(me.fix.latitude), maxOf(it.width, MapWindow.widthAt(10.0))).bound(w, h) } } }
            Small("Show all") { mine = null }
        }
    }
}

private fun DrawScope.square(at: Offset, side: Float, network: Boolean) {
    val color = if (network) BLUE else RED
    val from = at - Offset(side / 2, side / 2)
    drawRect(color.copy(alpha = .65f), from, Size(side, side))
    drawRect(color, from, Size(side, side), style = Stroke(1.dp.toPx()))
}

private fun DrawScope.marker(one: Sender, at: Offset, fresh: Boolean, words: TextMeasurer) {
    val color = when (one.kind) { Sender.Kind.AIRCRAFT, Sender.Kind.RESCUE -> Ink.teal; Sender.Kind.BEACON -> Ink.redInk; Sender.Kind.MARK, Sender.Kind.LAND -> Ink.state; Sender.Kind.SHIP -> Ink.near }.copy(alpha = if (fresh) 1f else .5f)
    val u = 1.dp.toPx()
    val shape = Path().apply {
        val points = when (one.kind) {
            Sender.Kind.SHIP -> listOf(0f to -8f, 4.5f to -2f, 4.5f to 7f, -4.5f to 7f, -4.5f to -2f)
            Sender.Kind.MARK, Sender.Kind.BEACON -> listOf(0f to -6f, 6f to 0f, 0f to 6f, -6f to 0f)
            Sender.Kind.LAND -> listOf(-5f to -5f, 5f to -5f, 5f to 5f, -5f to 5f)
            else -> listOf(0f to -10f, 1.6f to -3f, 9f to 2f, 9f to 4f, 1.6f to 2f, 1.2f to 6f, 4f to 8f, 4f to 9.5f, 0f to 8.5f, -4f to 9.5f, -4f to 8f, -1.2f to 6f, -1.6f to 2f, -9f to 4f, -9f to 2f, -1.6f to -3f)
        }
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(at.x + x * u, at.y + y * u) else lineTo(at.x + x * u, at.y + y * u) }
        close()
    }
    rotate(if (one.kind == Sender.Kind.MARK || one.kind == Sender.Kind.LAND) 0f else (one.course ?: 0.0).toFloat(), at) { drawPath(shape, color) }
    if (one.name.isEmpty()) return
    val text = words.measure(one.name, Type.mono(11, 600), softWrap = false, maxLines = 1)
    // It stands on the side where there is room.
    val where = Offset(if (at.x + 13 * u + text.size.width < size.width) at.x + 13 * u else at.x - 13 * u - text.size.width, at.y - text.size.height / 2f)
    drawText(text, Ink.ground, where, drawStyle = Stroke(3 * u))
    drawText(text, Ink.ink, where, drawStyle = Fill)
}
