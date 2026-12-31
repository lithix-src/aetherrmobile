package aetherrf.app.play

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Plays samples as they arrive, on a thread of its own. It stays a little behind, so that an uneven network makes no gaps, and never far. */
class Speaker(val rate: Int, attributes: AudioAttributes) {
    private val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
    private val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(0)
    private val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(least, rate)).build()
    private val waiting = LinkedBlockingQueue<ByteArray>()
    private val bytes = AtomicInteger()
    @Volatile private var over = false

    private val writer = thread(name = "speaker", isDaemon = true) {
        var written = 0
        var plays = false
        try {
            while (!over) {
                val next = waiting.take()
                bytes.addAndGet(-next.size)
                if (!plays && written + next.size >= rate * 2 * LEAD_MS / 1000) { plays = true; track.play() }
                written += next.size
                track.write(next, 0, next.size)
            }
        } catch (_: InterruptedException) {
        } catch (_: IllegalStateException) { // It was released meanwhile.
        }
        track.release()
    }

    fun play(pcm: ByteArray) {
        // The oldest goes first if the phone was busy, so that what is heard stays near to now.
        while (bytes.get() > rate * 2 * MOST_MS / 1000) bytes.addAndGet(-(waiting.poll() ?: break).size)
        bytes.addAndGet(pcm.size)
        waiting += pcm
    }

    fun volume(part: Float) { track.setVolume(part) }

    fun stop() {
        over = true
        runCatching { track.pause(); track.flush() }
        writer.interrupt()
    }

    private companion object {
        const val LEAD_MS = 250
        const val MOST_MS = 1_500
    }
}
