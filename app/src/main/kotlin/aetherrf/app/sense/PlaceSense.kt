package aetherrf.app.sense

import aetherrf.core.Fix
import aetherrf.core.Place
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant

/** Where the phone is, from Android itself and without Google's services. The newest place is only in memory. */
class PlaceSense(private val context: Context, private val quality: Int = LocationRequest.QUALITY_BALANCED_POWER_ACCURACY, private val changed: () -> Unit = {}) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var exact: Boolean? = null // Null while it does not listen.
    private var every: Duration? = null
    private var told: Place? = null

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
    fun start(every: Duration) {
        val fine = allowed(ACCESS_FINE_LOCATION)
        val same = this.every == every && exact == fine
        this.every = every
        if (manager == null || same || !fine && !allowed(ACCESS_COARSE_LOCATION)) return
        manager.removeUpdates(listener)
        val request = LocationRequest.Builder(every.toMillis()).setQuality(quality).build()
        for (provider in providers(manager)) {
            manager.getLastKnownLocation(provider)?.let(::keep)
            manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
        }
        exact = fine
    }

    /** The location may have been allowed or turned on since the start. */
    fun again() { every?.let(::start) }

    private fun providers(manager: LocationManager) = manager.allProviders.let { all ->
        if (LocationManager.FUSED_PROVIDER in all) listOf(LocationManager.FUSED_PROVIDER)
        else listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in all }
    }

    /** Asks once for where the phone is now, if what it knows is getting old. Gives up after a while, for example indoors. */
    @SuppressLint("MissingPermission") // exact is null without it.
    suspend fun locate() {
        val known = fix
        if (manager == null || exact == null || known != null && Duration.between(known.at, Instant.now()) < FRESH) return
        val provider = providers(manager).firstOrNull(manager::isProviderEnabled) ?: return
        val request = LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY).setDurationMillis(WAITS_MS).build()
        val stop = CancellationSignal()
        try {
            withTimeoutOrNull(WAITS_MS) {
                val answer = CompletableDeferred<Location?>()
                manager.getCurrentLocation(provider, request, stop, context.mainExecutor) { answer.complete(it) }
                answer.await()?.let(::keep)
            }
        } catch (_: SecurityException) { // It was taken back meanwhile.
        } finally { stop.cancel() }
    }

    fun stop() {
        manager?.removeUpdates(listener)
        exact = null
        every = null
        told = null
        fix = null
    }

    private fun keep(location: Location) {
        if (!location.hasAccuracy()) return
        val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        val at = Instant.now().minusMillis(age.coerceAtLeast(0))
        if (fix?.at?.isAfter(at) == true) return
        fix = Fix(location.latitude, location.longitude, location.accuracy.toDouble(), at)
        val square = Place.of(location.latitude, location.longitude, location.accuracy.toDouble()) ?: return
        val before = told
        told = square
        if (before != null && !before.sameSquare(square)) changed()
    }

    private companion object {
        val FRESH: Duration = Duration.ofMinutes(1)
        const val WAITS_MS = 15_000L
    }
}
