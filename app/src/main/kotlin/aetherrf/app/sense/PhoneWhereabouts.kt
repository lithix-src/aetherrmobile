package aetherrf.app.sense

import aetherrf.core.Own
import aetherrf.core.Whereabouts
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import android.location.LocationRequest
import java.time.Duration

/** Where the phone is, as exactly as it can tell, while someone looks at the map. It is apart from what is reported, and ends with the map. */
class PhoneWhereabouts(private val context: Context) : Whereabouts {
    private val places = PlaceSense(context, LocationRequest.QUALITY_HIGH_ACCURACY)

    override fun start() = places.start(EVERY)
    override fun stop() = places.stop()

    override fun now(): Own {
        if (listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION).none { context.checkSelfPermission(it) == PERMISSION_GRANTED }) return Own.Not(WhyNot.NOT_ALLOWED)
        if (context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true) return Own.Not(WhyNot.LOCATION_OFF)
        places.again() // It may have been allowed meanwhile.
        return places.fix?.let { Own.At(it) } ?: Own.Looking
    }

    private companion object { val EVERY: Duration = Duration.ofSeconds(5) }
}
