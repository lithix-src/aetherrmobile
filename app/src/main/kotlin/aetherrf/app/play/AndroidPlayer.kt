package aetherrf.app.play

import aetherrf.core.Fragments
import aetherrf.core.Player
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Sound and television on this phone. onInterrupted is called when a call, another app or unplugged headphones ask for silence. */
@OptIn(UnstableApi::class)
class AndroidPlayer(private val context: Context, private val onInterrupted: () -> Unit) : Player {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(ATTRIBUTES)
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onInterrupted() }.build()
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = onInterrupted() }
    private var holds = false

    private var paused = false
    private var volume = 1f
    private var speaker: Speaker? = null

    private var first: ByteArray? = null
    private val fragments = Fragments()
    private var pipe: Pipe? = null
    private var video: ExoPlayer? = null
    private var surface: SurfaceView? = null
    private val mutableProblem = MutableStateFlow<String?>(null)
    /** Why the phone shows no picture although one arrives. */
    val problem: StateFlow<String?> = mutableProblem.asStateFlow()

    override fun sound(pcm: ByteArray, rateHz: Int) {
        if (paused) return // It goes on with what is on the air then.
        hold()
        val now = speaker?.takeIf { it.rate == rateHz } ?: Speaker(rateHz, ATTRIBUTES).also { speaker?.stop(); speaker = it; it.volume(volume) }
        now.play(pcm)
    }

    override fun video(first: Boolean, mediaType: String?, data: ByteArray) {
        if (first) { closeVideo(); this.first = data; fragments.begin(data); return }
        val head = this.first ?: return
        if (paused) return
        // Too far behind, after a gap in the network: it starts anew with the newest picture.
        if ((video?.totalBufferedDuration ?: 0) > TOO_FAR_MS || pipe?.full == true) closeVideo()
        val to = pipe ?: openVideo(head)
        fragments.next(data)?.let(to::add)
        video?.let { it.setPlaybackSpeed(if (it.totalBufferedDuration > BEHIND_MS) CATCH_UP else 1f) }
    }

    private fun openVideo(head: ByteArray): Pipe {
        hold()
        fragments.restart()
        val made = Pipe().apply { add(head) }
        val source = ProgressiveMediaSource.Factory({ made.source() }, ExtractorsFactory { arrayOf(Pipe.extractor()) })
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0)).createMediaSource(MediaItem.fromUri(Pipe.ADDRESS))
        val patience = DefaultLoadControl.Builder().setBufferDurationsMs(BUFFER_MS, BUFFER_MS, LEAD_MS, LEAD_MS).setPrioritizeTimeOverSizeThresholds(true).build()
        video = ExoPlayer.Builder(context).setLoadControl(patience).build().also {
            it.volume = volume
            it.setVideoSurfaceView(surface)
            it.addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlayerError(error: PlaybackException) { mutableProblem.value = "This phone cannot play the picture (${error.errorCodeName})."; closeVideo() }
                override fun onRenderedFirstFrame() { mutableProblem.value = null }
            })
            it.setMediaSource(source)
            it.playWhenReady = true
            it.prepare()
        }
        pipe = made
        return made
    }

    private fun closeVideo() {
        pipe?.end()
        pipe = null
        video?.release()
        video = null
    }

    /** Where the picture goes, or null when no screen shows it. The sound goes on. */
    fun show(on: SurfaceView?) { surface = on; video?.setVideoSurfaceView(on) }

    override fun pause(on: Boolean) {
        if (paused == on) return
        paused = on
        if (on) { speaker?.stop(); speaker = null; closeVideo(); release() }
    }

    override fun volume(part: Float) { volume = part; speaker?.volume(part); video?.volume = part }

    override fun stop() {
        speaker?.stop(); speaker = null
        closeVideo(); first = null
        paused = false
        mutableProblem.value = null
        release()
    }

    private fun hold() {
        if (holds) return
        holds = true
        audio.requestAudioFocus(focus)
        ContextCompat.registerReceiver(context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun release() {
        if (!holds) return
        holds = false
        audio.abandonAudioFocusRequest(focus)
        context.unregisterReceiver(unplugged)
    }

    private companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        const val LEAD_MS = 1_500
        const val BUFFER_MS = 30_000
        const val BEHIND_MS = 4_000L
        const val TOO_FAR_MS = 15_000L
        const val CATCH_UP = 1.08f
    }
}
