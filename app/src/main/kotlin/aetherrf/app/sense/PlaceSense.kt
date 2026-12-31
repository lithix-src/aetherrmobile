package aetherrf.app.sense

import aetherrf.core.Fix
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.SystemClock
import java.time.Instant

/** Where the phone is, from Android itself and without Google's services. The newest place is only in memory. */
class PlaceSense(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var exact: Boolean? = null // Null while it does not listen.

    @Volatile var fix: Fix? = null
        private set

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = keep(location)
        // Android calls these when location is turned off and on. Nothing has to be done.
        override fun onProviderDisabled(provider: String) = Unit
        override fun onProviderEnabled(provider: String) = Unit
    }

    private fun allowed(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // It is checked first.
    fun start() {
        val fine = allowed(ACCESS_FINE_LOCATION)
        if (manager == null || exact == fine || !fine && !allowed(ACCESS_COARSE_LOCATION)) return
        manager.removeUpdates(listener)
        val all = manager.allProviders
        val use = if (LocationManager.FUSED_PROVIDER in all) listOf(LocationManager.FUSED_PROVIDER)
            else listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in all }
        val request = LocationRequest.Builder(EVERY_MS).setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY).build()
        for (provider in use) {
            manager.getLastKnownLocation(provider)?.let(::keep)
            manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
        }
        exact = fine
    }

    fun stop() {
        manager?.removeUpdates(listener)
        exact = null
        fix = null
    }

    private fun keep(location: Location) {
        if (!location.hasAccuracy()) return
        val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        val at = Instant.now().minusMillis(age.coerceAtLeast(0))
        if (fix?.at?.isAfter(at) != true) fix = Fix(location.latitude, location.longitude, location.accuracy.toDouble(), at)
    }

    private companion object { const val EVERY_MS = 30_000L }
}
