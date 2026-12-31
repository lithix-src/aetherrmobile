package aetherrf.app

import aetherrf.app.sense.NetworkSense
import aetherrf.app.sense.PhoneSenses
import aetherrf.core.CellGroup
import aetherrf.core.CellLook
import aetherrf.core.Network
import aetherrf.core.Via
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.AppOpsManager
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.CellIdentityLteBuilder
import org.robolectric.shadows.CellInfoLteBuilder
import org.robolectric.shadows.CellSignalStrengthLteBuilder
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.time.Duration

/** What the app makes of Android's answers. The answers are Robolectric's, and no phone was asked. */
@RunWith(RobolectricTestRunner::class)
class PhoneSensesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val radio = shadowOf(app.getSystemService(TelephonyManager::class.java))
    private val senses = PhoneSenses(app)

    @Before fun ready() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 3_600_000)
    }

    private fun look(): CellLook {
        val answer = CoroutineScope(Dispatchers.Main).async { senses.cells() }
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); if (answer.isCompleted) return answer.getCompleted() }
        error("no answer")
    }

    private fun lte(pci: Int, rsrp: Int, ageMs: Long = 0): CellInfo = CellInfoLteBuilder.newBuilder()
        .setCellIdentity(CellIdentityLteBuilder.newBuilder().setPci(pci).build())
        .setCellSignalStrength(CellSignalStrengthLteBuilder.newBuilder().setRsrp(rsrp).build())
        .setTimeStampNanos((SystemClock.elapsedRealtime() - ageMs) * 1_000_000).build()

    @Test fun `it counts cells and keeps the strongest`() {
        radio.setCallbackCellInfos(listOf(lte(1, -104), lte(2, -91), lte(2, -95)))
        assertEquals(CellLook.Found(listOf(CellGroup("4g", 2, -91))), look())
    }

    @Test fun `an empty answer is none`() {
        radio.setCallbackCellInfos(emptyList())
        assertEquals(CellLook.Nothing, look())
    }

    @Test fun `an error is not none`() {
        radio.setRequestCellInfoUpdateErrorValues(TelephonyManager.CellInfoCallback.ERROR_MODEM_ERROR, RuntimeException("made up"))
        assertEquals(CellLook.NotLooked(WhyNot.NO_ANSWER), look())
    }

    @Test fun `each reason why it could not look is told apart`() {
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION)
        assertEquals(CellLook.NotLooked(WhyNot.NOT_ALLOWED), look())
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)
        assertEquals(CellLook.NotLooked(WhyNot.LOCATION_OFF), look())
        Settings.Global.putInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
        assertEquals(CellLook.NotLooked(WhyNot.AIRPLANE_MODE), look())
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, false)
        assertEquals(CellLook.NotLooked(WhyNot.NO_RADIO), look())
    }

    /** Android gives an empty list and no error to an app that may use the location only in sight. */
    @Test fun `out of sight without a service it could not look, which is not none`() {
        radio.setCallbackCellInfos(emptyList())
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_FINE_LOCATION, Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        assertEquals(CellLook.NotLooked(WhyNot.OUT_OF_SIGHT), look())
    }

    private fun at(latitude: Double, ageMs: Long = 0) = Location(LocationManager.GPS_PROVIDER).apply {
        this.latitude = latitude; longitude = 0.0; accuracy = 10f
        elapsedRealtimeNanos = (SystemClock.elapsedRealtime() - ageMs) * 1_000_000; time = System.currentTimeMillis() - ageMs
    }

    @Test fun `it tells of another square, and not of each step`() {
        val places = shadowOf(app.getSystemService(LocationManager::class.java))
        places.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        var told = 0
        val own = PhoneSenses(app) { told++ }
        own.start(Duration.ofMinutes(2))
        for ((latitude, news) in listOf(51.4779 to 0, 51.4781 to 0, 51.4879 to 1, 51.4881 to 1, 51.4779 to 2)) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
            places.simulateLocation(at(latitude))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("at $latitude", news, told)
        }
        own.stop()
    }

    @Test fun `a phone that goes to another network is not without one, and one that stays without is`() {
        val networks = app.getSystemService(ConnectivityManager::class.java)
        shadowOf(networks).setDefaultNetworkActive(false)
        shadowOf(networks).clearAllNetworks()
        val own = NetworkSense(app)
        own.start()
        val callback = shadowOf(networks).networkCallbacks.single()
        val wifi = ShadowNetwork.newInstance(1)
        val mobile = ShadowNetwork.newInstance(2)
        fun caps(transport: Int) = ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(transport) }
        fun ask(during: () -> Unit): Network {
            val answer = CoroutineScope(Dispatchers.Main).async { own.now() }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            assertFalse(answer.isCompleted)
            during()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
            return answer.getCompleted()
        }
        callback.onCapabilitiesChanged(wifi, caps(NetworkCapabilities.TRANSPORT_WIFI))
        callback.onLost(wifi)
        assertEquals(Network.Has(Via.CELLULAR, null), ask { callback.onCapabilitiesChanged(mobile, caps(NetworkCapabilities.TRANSPORT_CELLULAR)) })
        callback.onLost(mobile)
        assertEquals(Network.None, ask { })
        own.stop()
    }

    @Test fun `it knows no place before Android tells one, and none after it stopped`() {
        assertNull(senses.fix())
        senses.start()
        senses.stop()
        assertNull(senses.fix())
    }
}
