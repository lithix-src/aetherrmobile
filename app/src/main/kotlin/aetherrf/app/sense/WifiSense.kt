package aetherrf.app.sense

import aetherrf.core.Heard
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Counts the Wi-Fi networks around the phone. It joins none. */
class WifiSense(private val context: Context) {
    private val manager = context.getSystemService(WifiManager::class.java)

    @Suppress("DEPRECATION") // Android has no other way for an app to ask for a look.
    suspend fun look(): NearbyLook {
        whyNot()?.let { return NearbyLook.NotLooked(it) }
        val done = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // A look that failed gives only the old list. It may be the look of another app, so this one still waits.
                if (intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)) done.complete(Unit)
            }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        return try {
            when {
                !manager.startScan() -> NearbyLook.NotLooked(WhyNot.REFUSED)
                withTimeoutOrNull(WAITS_MS) { done.await() } == null -> NearbyLook.NotLooked(WhyNot.NO_ANSWER)
                else -> whyNot()?.let { NearbyLook.NotLooked(it) } ?: read()
            }
        } catch (_: SecurityException) { // It was taken back meanwhile.
            NearbyLook.NotLooked(whyNot() ?: WhyNot.NO_ANSWER)
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    @SuppressLint("MissingPermission") // whyNot checks it.
    private fun read() = Nearby.summarize(manager.scanResults.map(::heard))

    @Suppress("DEPRECATION") // Nothing else tells whether a phone looks while Wi-Fi is off.
    private fun whyNot(): WhyNot? = when {
        manager == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI) -> WhyNot.NO_WIFI
        // Many phones look for networks also while Wi-Fi is off, if their owner lets them.
        !manager.isWifiEnabled && !manager.isScanAlwaysAvailable -> WhyNot.WIFI_OFF
        context.checkSelfPermission(ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED -> WhyNot.NOT_ALLOWED
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true -> WhyNot.LOCATION_OFF
        !mayUseLocationNow(context) -> WhyNot.OUT_OF_SIGHT
        else -> null
    }

    private companion object {
        const val WAITS_MS = 10_000L

        /** One network can have several senders, so its name tells it apart. A hidden one has none, and then the sender does. Both are dropped after counting. */
        fun heard(one: ScanResult): Heard {
            @Suppress("DEPRECATION") val name = one.SSID.orEmpty().trim('\u0000')
            val age = SystemClock.elapsedRealtime() - one.timestamp / 1_000
            return Heard(one.level, age.coerceAtLeast(0), if (name.isEmpty()) one.BSSID.orEmpty() to true else name to false)
        }
    }
}
