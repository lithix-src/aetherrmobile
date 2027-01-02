package aetherrf.app.play

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import java.io.InterruptedIOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong

/** What arrives of a video, in the order in which it came. The player reads it once, from the beginning, and waits when it is empty. */
@OptIn(UnstableApi::class)
class Pipe {
    private val pieces = LinkedBlockingQueue<ByteArray>()
    private val waiting = AtomicLong()
    /** The player does not read any more, or much too slowly. */
    val full get() = waiting.get() > MOST_BYTES
    fun add(piece: ByteArray) { if (piece.isNotEmpty()) { waiting.addAndGet(piece.size.toLong()); pieces += piece } }
    fun end() { pieces += END }

    fun source(): DataSource = object : BaseDataSource(true) {
        private var now = ByteArray(0)
        private var at = 0
        private var opened = false

        override fun open(dataSpec: DataSpec): Long {
            transferInitializing(dataSpec)
            opened = true
            transferStarted(dataSpec)
            return C.LENGTH_UNSET.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (now === END) return C.RESULT_END_OF_INPUT
            if (at == now.size) {
                // The player interrupts its own thread when it stops.
                now = try { pieces.take() } catch (_: InterruptedException) { throw InterruptedIOException() }
                at = 0
                waiting.addAndGet(-now.size.toLong())
                if (now === END) return C.RESULT_END_OF_INPUT
            }
            val n = minOf(length, now.size - at)
            now.copyInto(buffer, offset, at, at + n)
            at += n
            bytesTransferred(n)
            return n
        }

        override fun getUri(): Uri = ADDRESS
        override fun close() { if (opened) { opened = false; transferEnded() } }
    }

    companion object {
        private val END = ByteArray(0)
        private const val MOST_BYTES = 48L * 1024 * 1024
        /** A name for the player's own use. Nothing is asked for there. */
        val ADDRESS: Uri = Uri.parse("live:television")
        fun extractor(): Extractor = FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED, 0)
    }
}
