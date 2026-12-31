package aetherrf.app.sense

import aetherrf.app.keep.Notices
import aetherrf.core.Exact
import aetherrf.core.Finder
import aetherrf.core.Searching
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import android.location.LocationRequest
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.time.Duration
import java.time.Instant

/** What Android has for a phone that is looked for. Its places are apart from what is reported and from the map, and end with the search. */
class PhoneFinder(private val context: Context, private val notices: Notices, private val rang: () -> Unit) : Finder {
    private val places = PlaceSense(context, LocationRequest.QUALITY_HIGH_ACCURACY)
    private val power = context.getSystemService(PowerManager::class.java)
    private var searching = false

    override fun mayShow() = notices.maySearch

    override fun show(searching: Searching?) {
        this.searching = searching != null
        notices.search(searching)
        if (searching == null) places.stop()
    }

    override fun sentLast(at: Instant) = notices.sentLast(at)

    override suspend fun exact(): Exact {
        if (listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION).none { context.checkSelfPermission(it) == PERMISSION_GRANTED }) return Exact.Not("no_permission")
        if (context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true) return Exact.Not("location_off")
        places.start(EVERY)
        val fix = try { places.locate(WAITS_MS); places.fix } finally { if (!searching) places.stop() }
        if (fix != null && Duration.between(fix.at, Instant.now()) <= LASTS) return Exact.At(fix)
        val saver = power.isPowerSaveMode && !power.isInteractive && power.locationPowerSaveMode != PowerManager.LOCATION_MODE_NO_CHANGE
        return Exact.Not(if (saver) "battery_saver" else "try_later")
    }

    override fun battery(): Int? = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

    // Ringing

    private val audio = context.getSystemService(AudioManager::class.java)
    private val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aetherrf:ring").apply { setReferenceCounted(false) }
    private val main = Handler(Looper.getMainLooper())
    private val end = Runnable { quiet(); rang() }
    private var sound: Ringtone? = null
    private var volume = 0

    override var ringing = false
        private set

    /** As an alarm, so that it is heard also when the phone is set to silent. */
    override fun ring() {
        quiet()
        ringing = true
        awake.acquire(RINGS_MS + 5_000)
        main.postDelayed(end, RINGS_MS)
        volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        louder(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
        val which = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        sound = RingtoneManager.getRingtone(context, which)?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            isLooping = true
            play()
        }
    }

    override fun quiet() {
        if (!ringing) return
        ringing = false
        main.removeCallbacks(end)
        sound?.stop()
        sound = null
        louder(volume) // As it was before.
        if (awake.isHeld) awake.release()
    }

    private fun louder(to: Int) = try { audio.setStreamVolume(AudioManager.STREAM_ALARM, to, 0) } catch (_: SecurityException) { } // “Do not disturb” can forbid it.

    private companion object {
        val EVERY: Duration = Duration.ofMinutes(1)
        val LASTS: Duration = Duration.ofMinutes(2)
        const val WAITS_MS = 30_000L
        const val RINGS_MS = 120_000L
    }
}
