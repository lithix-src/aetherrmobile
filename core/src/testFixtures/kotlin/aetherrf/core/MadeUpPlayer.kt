package aetherrf.core

import java.util.concurrent.CopyOnWriteArrayList

/** Counts what a real player would make heard and seen. */
class MadeUpPlayer : Player {
    @Volatile var sound = 0
    @Volatile var rate = 0
    @Volatile var pieces = 0
    @Volatile var type: String? = null
    @Volatile var paused = false
    @Volatile var stopped = false
    @Volatile var volume = 1f
    override fun sound(pcm: ByteArray, rateHz: Int) { sound += pcm.size; rate = rateHz; stopped = false }
    override fun video(first: Boolean, mediaType: String?, data: ByteArray) { if (first) type = mediaType else pieces++; stopped = false }
    override fun pause(on: Boolean) { paused = on }
    override fun volume(part: Float) { volume = part }
    override fun stop() { stopped = true; paused = false }
}

class MadeUpVoice : Ears {
    @Volatile var opens = true
    @Volatile var closed = false
    val spoken: MutableList<Int> = CopyOnWriteArrayList()
    override fun open() = opens
    override fun close(): ByteArray { closed = true; return ByteArray(32_000) }
    override suspend fun speak(wav: ByteArray) { spoken += wav.size }
    override fun quiet() = Unit
}
