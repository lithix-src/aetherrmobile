package aetherrf.core

import java.nio.ByteBuffer
import kotlin.math.roundToLong

/**
 * Moves the pieces of a video that began earlier, so that the first one that arrives is at zero. A player would otherwise wait for
 * the time before it. Picture and sound move by the same time, and nothing else in the pieces changes.
 */
class Fragments {
    private var scales = emptyMap<Int, Long>()
    private var earlier: Double? = null

    fun begin(first: ByteArray) { scales = scales(first); earlier = null }

    /** The next piece that comes is the first one again, because the player starts anew. */
    fun restart() { earlier = null }

    /** Returns null for a piece that cannot be read. It is left out. */
    fun next(piece: ByteArray): ByteArray? {
        val at = times(piece, scales) ?: return null
        val by = earlier ?: at.minOf { it.seconds }.also { earlier = it }
        if (by <= 0.0) return piece
        val moved = piece.copyOf()
        val out = ByteBuffer.wrap(moved)
        for (one in at) {
            val to = (one.ticks - (by * one.scale).roundToLong()).coerceAtLeast(0)
            if (one.wide) out.putLong(one.at, to) else out.putInt(one.at, to.toInt())
        }
        return moved
    }

    private class Time(val at: Int, val wide: Boolean, val ticks: Long, val scale: Long) { val seconds get() = ticks.toDouble() / scale }

    companion object {
        private const val DEEPEST = 8 // A video has 4.
        private val parents = setOf("moov", "trak", "mdia", "moof", "traf")

        /** When a piece begins, in seconds. */
        fun from(first: ByteArray, piece: ByteArray): Double? = times(piece, scales(first))?.minOf { it.seconds }

        private fun scales(first: ByteArray): Map<Int, Long> {
            val out = mutableMapOf<Int, Long>()
            var id = 0
            boxes(first) { kind, b, at, size ->
                if (kind == "tkhd" && size >= 24) id = b.getInt(at + if (b.get(at).toInt() == 1) 20 else 12)
                if (kind == "mdhd" && size >= 24) out[id] = b.getInt(at + if (b.get(at).toInt() == 1) 20 else 12).toLong() and 0xffffffffL
            }
            return out
        }

        private fun times(piece: ByteArray, scales: Map<Int, Long>): List<Time>? {
            val out = mutableListOf<Time>()
            var scale = 0L
            val whole = boxes(piece) { kind, b, at, size ->
                if (kind == "tfhd" && size >= 8) scale = scales[b.getInt(at + 4)] ?: 0
                if (kind == "tfdt" && size >= 8 && scale > 0) {
                    val wide = b.get(at).toInt() == 1 && size >= 12
                    out += Time(at + 4, wide, if (wide) b.getLong(at + 4) else b.getInt(at + 4).toLong() and 0xffffffffL, scale)
                }
            }
            return out.takeIf { whole && it.isNotEmpty() }
        }

        /** Calls each for every box, with where its content begins and how long that is. Returns false if the data ends too early. */
        private fun boxes(data: ByteArray, each: (kind: String, b: ByteBuffer, at: Int, size: Int) -> Unit): Boolean {
            val b = ByteBuffer.wrap(data)
            fun walk(from: Int, to: Int, depth: Int): Boolean {
                if (depth > DEEPEST) return false
                var at = from
                while (at < to) {
                    if (to - at < 8) return false
                    val size = b.getInt(at)
                    if (size < 8 || size > to - at) return false
                    val kind = String(data, at + 4, 4, Charsets.ISO_8859_1)
                    if (kind in parents) { if (!walk(at + 8, at + size, depth + 1)) return false } else each(kind, b, at + 8, size - 8)
                    at += size
                }
                return true
            }
            return walk(0, data.size, 0)
        }
    }
}
