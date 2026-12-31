package aetherrf.app

import aetherrf.app.sense.PhoneFinder
import aetherrf.core.Exact
import aetherrf.core.Searching
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** What Android is asked for when the phone is looked for. Android is Robolectric's here: nothing made a sound and no phone was tried. */
@RunWith(RobolectricTestRunner::class)
class PhoneFinderTest {
    private val app = RuntimeEnvironment.getApplication() as AetherApp
    private val manager = app.getSystemService(LocationManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main)
    private var rang = 0
    private val finder = PhoneFinder(app, app.notices) { rang++ }

    @After fun close() { finder.quiet(); finder.show(null); scope.cancel() }

    private fun allowed() {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        shadowOf(manager).setLocationEnabled(true)
        for (one in manager.allProviders) shadowOf(manager).setProviderEnabled(one, true)
    }
    private fun exact(during: () -> Unit = {}): Exact {
        var got: Exact? = null
        scope.launch { got = finder.exact() }
        main.idle()
        during()
        main.idle()
        if (got == null) main.idleFor(Duration.ofSeconds(31))
        return got!!
    }
    private fun arrives() {
        for (name in manager.allProviders) shadowOf(manager).simulateLocation(name, Location(name).apply { latitude = 51.4779; longitude = -0.0015; accuracy = 12f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() })
    }

    @Test fun `without the permission, or with location off, it says which`() {
        assertEquals(Exact.Not("no_permission"), exact())
        allowed()
        shadowOf(manager).setLocationEnabled(false)
        assertEquals(Exact.Not("location_off"), exact())
    }

    @Test fun `it has the exact place, and stops listening when the search is over`() {
        allowed()
        finder.show(Searching("req_1"))
        val at = exact(::arrives) as Exact.At
        assertEquals(51.4779, at.fix.latitude, 0.0)
        assertEquals(12.0, at.fix.accuracyM, 0.01)
        fun listens() = manager.allProviders.any { shadowOf(manager).getLocationRequests(it).isNotEmpty() }
        assertTrue(listens())
        finder.show(null)
        assertFalse(listens())
    }

    @Test fun `no answer of Android is no place`() { allowed(); assertEquals(Exact.Not("try_later"), exact()) }

    @Test fun `it rings as loud as an alarm can, for two minutes, and puts the volume back`() {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        finder.ring()
        assertTrue(finder.ringing)
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
        main.idleFor(Duration.ofMinutes(2))
        assertFalse(finder.ringing)
        assertEquals(1, rang)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test fun `the battery is in percent`() {
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 9)
        assertEquals(9, finder.battery())
    }
}
