package aetherrf.app.play

import aetherrf.core.Asker
import aetherrf.core.Ears
import aetherrf.core.playable
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** The microphone from one press to the next, and the voice of the station. What was heard is only in memory. */
class PhoneEars(private val context: Context) : Ears {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(VOICE).build()
    private var record: AudioRecord? = null
    private var reader: Thread? = null
    @Volatile private var open = false
    private var heard = ByteArrayOutputStream()
    @Volatile private var voice: AudioTrack? = null

    @SuppressLint("MissingPermission") // It is checked in the first line.
    override fun open(): Boolean {
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PERMISSION_GRANTED) return false
        close()
        val least = AudioRecord.getMinBufferSize(Asker.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (least <= 0) return false
        val mic = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Asker.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(least, Asker.RATE)).also { it.startRecording() }
        } catch (_: IllegalArgumentException) { return false } catch (_: IllegalStateException) { return false }
        if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) { mic.release(); return false }
        record = mic
        open = true
        val into = ByteArrayOutputStream().also { heard = it }
        reader = thread(name = "microphone", isDaemon = true) {
            val piece = ByteArray(3_200)
            while (open && into.size() < MOST_BYTES) {
                val n = mic.read(piece, 0, piece.size)
                if (n <= 0) break
                into.write(piece, 0, n)
            }
        }
        return true
    }

    override fun close(): ByteArray {
        open = false
        val mic = record ?: return ByteArray(0)
        record = null
        runCatching { mic.stop() }
        reader?.join(500)
        mic.release()
        return heard.toByteArray().also { heard = ByteArrayOutputStream() }
    }

    override suspend fun speak(wav: ByteArray) {
        val sound = Sound.read(wav) ?: return
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sound.rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder().setAudioAttributes(VOICE).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(sound.pcm.size).build()
        audio.requestAudioFocus(focus)
        try {
            track.write(sound.pcm, 0, sound.pcm.size)
            voice = track
            track.play()
            delay(sound.pcm.size * 1000L / 2 / sound.rate + 150)
        } finally {
            voice = null
            track.release()
            audio.abandonAudioFocusRequest(focus)
        }
    }

    override fun quiet() { runCatching { voice?.pause() } }

    /** 16-bit sound of one channel, as the station sends it. */
    class Sound(val rate: Int, val pcm: ByteArray) {
        companion object {
            fun read(wav: ByteArray): Sound? {
                if (wav.size < 44 || wav.decodeToString(0, 4) != "RIFF") return null
                val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                var at = 12
                var rate = 0
                while (at + 8 <= wav.size) {
                    val size = b.getInt(at + 4)
                    when (wav.decodeToString(at, at + 4)) {
                        "fmt " -> if (at + 24 <= wav.size) rate = b.getInt(at + 12)
                        "data" -> return if (!playable(rate)) null else wav.copyOfRange(at + 8, if (size < 0 || size > wav.size - at - 8) wav.size else at + 8 + size).takeIf { it.isNotEmpty() }?.let { Sound(rate, it) }
                    }
                    if (size < 0 || size > wav.size - at - 8) return null
                    at += 8 + size + size % 2
                }
                return null
            }
        }
    }

    private companion object {
        val VOICE: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        const val MOST_BYTES = Asker.RATE * 2 * 30
    }
}
