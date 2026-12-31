package aetherrf.app.sense

import aetherrf.core.Heard
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.WhyNot
import android.Manifest.permission.BLUETOOTH_SCAN
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Counts the Bluetooth devices that announce themselves. It connects to none, and asks none for anything. */
@SuppressLint("MissingPermission") // whyNot checks it.
class BluetoothSense(private val context: Context) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val starts = ArrayDeque<Long>()

    suspend fun look(): NearbyLook {
        whyNot()?.let { return NearbyLook.NotLooked(it) }
        val scanner = adapter?.bluetoothLeScanner ?: return NearbyLook.NotLooked(WhyNot.BLUETOOTH_OFF)
        if (tooOften()) return NearbyLook.NotLooked(WhyNot.REFUSED)
        val strongest = HashMap<String, Int>() // By address, and only until they are counted.
        val failed = CompletableDeferred<WhyNot>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) { strongest.merge(result.device.address, result.rssi, ::stronger) }
            override fun onBatchScanResults(results: List<ScanResult>) = results.forEach { onScanResult(0, it) }
            override fun onScanFailed(errorCode: Int) {
                failed.complete(if (errorCode == SCAN_FAILED_SCANNING_TOO_FREQUENTLY) WhyNot.REFUSED else WhyNot.NO_ANSWER)
            }
        }
        val problem = try {
            scanner.startScan(null, settings(), callback)
            withTimeoutOrNull(LOOKS_MS) { failed.await() }
        } catch (_: IllegalStateException) { // Bluetooth went off just now.
            WhyNot.BLUETOOTH_OFF
        } catch (_: SecurityException) {
            WhyNot.NEARBY_NOT_ALLOWED
        } finally {
            try { scanner.stopScan(callback) } catch (_: IllegalStateException) { } catch (_: SecurityException) { }
        }
        // If something ended the look early, what it heard until then is not a whole look.
        (problem ?: whyNot())?.let { return NearbyLook.NotLooked(it) }
        return Nearby.summarize(strongest.map { (address, dbm) -> Heard(dbm, 0, address) })
    }

    private fun stronger(a: Int, b: Int) = if (a == UNKNOWN_DBM) b else if (b == UNKNOWN_DBM) a else maxOf(a, b)

    private fun whyNot(): WhyNot? = when {
        adapter == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) -> WhyNot.NO_BLUETOOTH
        !adapter.isEnabled -> WhyNot.BLUETOOTH_OFF
        context.checkSelfPermission(BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED -> WhyNot.NEARBY_NOT_ALLOWED
        // Android pauses a search for all devices then, and says nothing.
        !context.getSystemService(PowerManager::class.java).isInteractive -> WhyNot.SCREEN_OFF
        else -> null
    }

    /** After five starts in 30 seconds Android finds nothing and gives no error, which would read as “none”. */
    private fun tooOften(): Boolean {
        val now = SystemClock.elapsedRealtime()
        while (starts.isNotEmpty() && now - starts.first() > WINDOW_MS) starts.removeFirst()
        if (starts.size >= MOST_STARTS) return true
        starts.addLast(now)
        return false
    }

    private fun settings() = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).apply {
        // Newer devices announce themselves in a longer form, which not every phone can hear.
        if (adapter?.isLeExtendedAdvertisingSupported == true) setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
    }.build()

    private companion object {
        const val LOOKS_MS = 6_000L
        const val WINDOW_MS = 30_000L
        const val MOST_STARTS = 5
        const val UNKNOWN_DBM = 127
    }
}
