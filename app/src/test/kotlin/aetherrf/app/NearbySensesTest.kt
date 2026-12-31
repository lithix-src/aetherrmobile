package aetherrf.app

import aetherrf.app.sense.PhoneSenses
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_SCAN
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBluetoothDevice
import java.time.Duration

/** What the app makes of Android's answers about Wi-Fi and Bluetooth. The answers are Robolectric's, and no phone was asked. */
@RunWith(RobolectricTestRunner::class)
class NearbySensesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val bluetooth = app.getSystemService(BluetoothManager::class.java).adapter
    private val main = shadowOf(Looper.getMainLooper())
    private val senses = PhoneSenses(app)

    @Before fun ready() {
        for (one in listOf(PackageManager.FEATURE_WIFI, PackageManager.FEATURE_BLUETOOTH_LE)) shadowOf(app.packageManager).setSystemFeature(one, true)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, BLUETOOTH_SCAN)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(true)
        @Suppress("DEPRECATION") wifi.setWifiEnabled(true)
        shadowOf(bluetooth).setEnabled(true)
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 3_600_000)
    }

    private fun begin(kind: Nearby) = CoroutineScope(Dispatchers.Main).async { senses.nearby(kind) }.also { main.idle() }
    private fun Deferred<NearbyLook>.answer(): NearbyLook {
        repeat(30) { if (isCompleted) return getCompleted(); main.idleFor(Duration.ofSeconds(1)) }
        error("no answer")
    }

    private fun network(name: String, address: String, dbm: Int, ageMs: Long = 0) = ScanResult().apply {
        @Suppress("DEPRECATION") run { SSID = name }
        BSSID = address; level = dbm; timestamp = (SystemClock.elapsedRealtime() - ageMs) * 1_000
    }

    private fun wifiAnswers(updated: Boolean, vararg found: ScanResult): NearbyLook {
        val look = begin(Nearby.WIFI)
        shadowOf(wifi).setScanResults(found.toList())
        app.sendBroadcast(Intent(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).putExtra(WifiManager.EXTRA_RESULTS_UPDATED, updated))
        return look.answer()
    }

    @Test fun `it counts networks by name, and each hidden one`() = assertEquals(
        NearbyLook.Found(4, -48),
        wifiAnswers(true, network("one", "02:00:00:00:00:01", -60), network("one", "02:00:00:00:00:02", -48), network("two", "02:00:00:00:00:03", -80),
            network("", "02:00:00:00:00:04", -70), network("", "02:00:00:00:00:05", -75)),
    )

    @Test fun `no network after a whole look is none`() = assertEquals(NearbyLook.Nothing, wifiAnswers(true))

    @Test fun `a look that failed is not none, and old networks are no answer`() {
        assertEquals(NearbyLook.NotLooked(WhyNot.NO_ANSWER), wifiAnswers(false, network("one", "02:00:00:00:00:01", -60)))
        assertEquals(NearbyLook.NotLooked(WhyNot.TOO_OLD), wifiAnswers(true, network("one", "02:00:00:00:00:01", -60, ageMs = 90_000)))
        assertEquals(NearbyLook.NotLooked(WhyNot.NO_ANSWER), begin(Nearby.WIFI).answer())
    }

    @Test fun `Android may refuse a look for Wi-Fi`() {
        shadowOf(wifi).setStartScanSucceeds(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.REFUSED), begin(Nearby.WIFI).answer())
    }

    @Test fun `it also looks while Wi-Fi is off, if the phone's owner lets it`() {
        @Suppress("DEPRECATION") wifi.setWifiEnabled(false)
        shadowOf(wifi).setIsScanAlwaysAvailable(true)
        assertEquals(NearbyLook.Nothing, wifiAnswers(true))
    }

    /** Android tells every app about every look, also one that another app asked for and that failed. */
    @Test fun `a failed look of another app does not end this one`() {
        val look = begin(Nearby.WIFI)
        app.sendBroadcast(Intent(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).putExtra(WifiManager.EXTRA_RESULTS_UPDATED, false))
        main.idle()
        shadowOf(wifi).setScanResults(listOf(network("one", "02:00:00:00:00:01", -60)))
        app.sendBroadcast(Intent(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).putExtra(WifiManager.EXTRA_RESULTS_UPDATED, true))
        assertEquals(NearbyLook.Found(1, -60), look.answer())
    }

    @Test fun `each reason why it could not look for Wi-Fi is told apart`() {
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION)
        assertEquals(NearbyLook.NotLooked(WhyNot.NOT_ALLOWED), begin(Nearby.WIFI).answer())
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.LOCATION_OFF), begin(Nearby.WIFI).answer())
        @Suppress("DEPRECATION") wifi.setWifiEnabled(false)
        shadowOf(wifi).setIsScanAlwaysAvailable(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.WIFI_OFF), begin(Nearby.WIFI).answer())
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI, false)
        assertEquals(NearbyLook.NotLooked(WhyNot.NO_WIFI), begin(Nearby.WIFI).answer())
    }

    private val searches get() = shadowOf(bluetooth.bluetoothLeScanner).scanCallbacks
    private fun heard(address: String, dbm: Int) {
        val device: BluetoothDevice = ShadowBluetoothDevice.newInstance(address)
        val result = android.bluetooth.le.ScanResult(device, 0, 1, 0, 0, 0, dbm, 0, null, SystemClock.elapsedRealtimeNanos())
        for (one in searches.toList()) one.onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, result)
    }

    @Test fun `it counts each Bluetooth device once, and then stops looking`() {
        val look = begin(Nearby.BLUETOOTH)
        heard("02:00:00:00:00:01", -70); heard("02:00:00:00:00:01", -62); heard("02:00:00:00:00:02", -90)
        assertEquals(NearbyLook.Found(2, -62), look.answer())
        assertTrue(searches.isEmpty())
    }

    @Test fun `no Bluetooth device after a whole look is none`() = assertEquals(NearbyLook.Nothing, begin(Nearby.BLUETOOTH).answer())

    @Test fun `the switch ends a look for Bluetooth at once`() {
        val look = begin(Nearby.BLUETOOTH)
        assertEquals(1, searches.size)
        look.cancel()
        main.idle()
        assertTrue(searches.isEmpty())
    }

    @Test fun `an error of Bluetooth is not none`() {
        val look = begin(Nearby.BLUETOOTH)
        searches.toList().forEach { it.onScanFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR) }
        assertEquals(NearbyLook.NotLooked(WhyNot.NO_ANSWER), look.answer())
    }

    /** From the sixth start in 30 seconds on, Android finds nothing and does not say why. */
    @Test fun `starting too often is not none`() {
        repeat(5) { begin(Nearby.BLUETOOTH).cancel(); main.idle() }
        assertEquals(NearbyLook.NotLooked(WhyNot.REFUSED), begin(Nearby.BLUETOOTH).answer())
        main.idleFor(Duration.ofSeconds(31))
        assertEquals(NearbyLook.Nothing, begin(Nearby.BLUETOOTH).answer())
    }

    @Test fun `a screen or Bluetooth that goes off during the look is not none`() {
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        val look = begin(Nearby.BLUETOOTH)
        power.turnScreenOn(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.SCREEN_OFF), look.answer())
        power.turnScreenOn(true)
        val next = begin(Nearby.BLUETOOTH)
        shadowOf(bluetooth).setEnabled(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.BLUETOOTH_OFF), next.answer())
    }

    @Test fun `each reason why it could not look for Bluetooth is told apart`() {
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.SCREEN_OFF), begin(Nearby.BLUETOOTH).answer())
        shadowOf(app).denyPermissions(BLUETOOTH_SCAN)
        assertEquals(NearbyLook.NotLooked(WhyNot.NEARBY_NOT_ALLOWED), begin(Nearby.BLUETOOTH).answer())
        shadowOf(bluetooth).setEnabled(false)
        assertEquals(NearbyLook.NotLooked(WhyNot.BLUETOOTH_OFF), begin(Nearby.BLUETOOTH).answer())
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE, false)
        assertEquals(NearbyLook.NotLooked(WhyNot.NO_BLUETOOTH), begin(Nearby.BLUETOOTH).answer())
    }
}
