package aetherrf.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sinh

/** Where a place is on the map. The world is a square from 0 to 1, with 0, 0 in the northwest, as on the station's page. */
object Mercator {
    private const val EDGE = 85.05 // Nearer to the poles this projection has no end.
    fun x(lon: Double) = (lon + 180) / 360
    fun y(lat: Double): Double { val s = sin(lat.coerceIn(-EDGE, EDGE) * PI / 180); return 0.5 - ln((1 + s) / (1 - s)) / (4 * PI) }
    fun lon(x: Double) = x * 360 - 180
    fun lat(y: Double) = atan(sinh(PI * (1 - 2 * y))) * 180 / PI

    /** The same place one turn around the world, if that is nearer to middle. */
    fun near(x: Double, middle: Double) = x - round(x - middle)
}

/** What is in sight: the point in the middle, and how many pixels wide the whole world is. Sizes are in the same pixels. */
data class MapWindow(val x: Double, val y: Double, val width: Double) {
    val zoom get() = log2(width / TILE)

    fun zoomed(by: Double, w: Float, h: Float) = copy(width = width * by).bound(w, h)
    fun moved(dx: Float, dy: Float, w: Float, h: Float) = copy(x = x - dx / width, y = y - dy / width).bound(w, h)

    fun bound(w: Float, h: Float): MapWindow {
        val wide = maxOf(w.toDouble(), h.toDouble(), widthAt(LEAST), min(width, widthAt(MOST)))
        val half = h / 2 / wide
        return MapWindow(x - floor(x), y.coerceIn(half, max(half, 1 - half)), wide)
    }

    companion object {
        private const val TILE = 256
        private const val LEAST = 2.0
        private const val MOST = 12.5
        fun widthAt(zoom: Double) = TILE * 2.0.pow(zoom)

        /**
         * The view that has all places, given as latitude and longitude. It looks for the widest part of the world without
         * any, so that places on both sides of the 180th meridian stay together.
         */
        fun around(places: List<Pair<Double, Double>>, w: Float, h: Float): MapWindow? {
            if (places.isEmpty()) return null
            val xs = places.map { Mercator.x(it.second) }.sorted()
            var gap = 1 - xs.last() + xs.first()
            var first = 0
            for (i in 1 until xs.size) if (xs[i] - xs[i - 1] > gap) { gap = xs[i] - xs[i - 1]; first = i }
            val ys = places.map { Mercator.y(it.first) }
            val across = max(1 - gap, 1e-9)
            val width = minOf(widthAt(8.5), w * 0.72 / across, h * 0.72 / max(ys.max() - ys.min(), 1e-9))
            return MapWindow(xs[first] + across / 2, (ys.min() + ys.max()) / 2, width).bound(w, h)
        }
    }
}

/** A piece of the station's own map. Each line has x and y in turn, as parts of the world. */
class BaseTile(
    val land: List<DoubleArray>, val lakes: List<DoubleArray>, val borders: List<DoubleArray>, val states: List<DoubleArray>,
    val names: List<Name>, val tiles: Set<String>,
) {
    class Name(val name: String, val kind: Kind, val x: Double, val y: Double, val zoom: Double)
    enum class Kind { TOWN, AIRPORT, PORT }

    /** One tile of a view. turn is how many times around the world it has to be moved. */
    data class Wanted(val name: String, val west: Double, val south: Double, val turn: Int)

    companion object {
        private const val SIZE = 15 // Degrees.
        /** From this zoom on, the tiles have more than the picture of the whole world. */
        const val DETAIL = 4.2

        fun wanted(view: MapWindow, w: Float, h: Float, world: BaseTile): List<Wanted> {
            val west = Mercator.lon(view.x - w / 2 / view.width); val east = Mercator.lon(view.x + w / 2 / view.width)
            val north = Mercator.lat(view.y - h / 2 / view.width); val south = Mercator.lat(view.y + h / 2 / view.width)
            fun from(v: Double) = floor(v / SIZE).toInt() * SIZE
            return (from(south)..90 step SIZE).takeWhile { it < north }.flatMap { lat ->
                (from(west)..from(east) step SIZE).map { lon ->
                    val real = Math.floorMod(lon + 180, 360) - 180
                    Wanted("${lat}_$real", real.toDouble(), lat.toDouble(), (lon - real) / 360)
                }
            }.filter { it.name in world.tiles }
        }

        fun parse(text: String, west: Double, south: Double): BaseTile {
            val tile = json.decode<Raw>(text)
            fun x(v: Int) = Mercator.x(west + v / tile.per_degree)
            fun y(v: Int) = Mercator.y(south + v / tile.per_degree)
            fun lines(all: List<IntArray>) = all.map { line ->
                var px = 0; var py = 0
                DoubleArray(line.size / 2 * 2).also { for (i in it.indices step 2) { px += line[i]; py += line[i + 1]; it[i] = x(px); it[i + 1] = y(py) } }
            }
            fun names(all: List<JsonArray>, kind: Kind) = all.map { n ->
                fun number(i: Int) = n[i].toString().toDouble()
                Name((n[0] as JsonPrimitive).content, kind, x(number(1).toInt()), y(number(2).toInt()), number(3) / 10)
            }
            return BaseTile(lines(tile.land), lines(tile.lakes), lines(tile.borders), lines(tile.states),
                names(tile.towns, Kind.TOWN) + names(tile.airports, Kind.AIRPORT) + names(tile.ports, Kind.PORT), tile.tiles.toSet())
        }
    }

    @Serializable
    private class Raw(
        val per_degree: Double, val land: List<IntArray> = emptyList(), val lakes: List<IntArray> = emptyList(), val borders: List<IntArray> = emptyList(), val states: List<IntArray> = emptyList(),
        val tiles: List<String> = emptyList(), val towns: List<JsonArray> = emptyList(),
        val airports: List<JsonArray> = emptyList(), val ports: List<JsonArray> = emptyList(),
    )
}
