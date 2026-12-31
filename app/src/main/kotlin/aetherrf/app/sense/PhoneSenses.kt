package aetherrf.app.sense

import aetherrf.core.CellLook
import aetherrf.core.CellReading
import aetherrf.core.Cells
import aetherrf.core.FieldLook
import aetherrf.core.Fix
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.Network
import aetherrf.core.Senses
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoTdscdma
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import kotlin.coroutines.resume

/**
 * Whether Android gives this app the location at this moment. It allowed the location only while the app is used. Otherwise Android
 * answers with an empty list and without an error, which would read as “none”.
 */
@Suppress("DEPRECATION") // Android 12 to 16 have no other way to ask it.
internal fun mayUseLocationNow(context: Context) = context.getSystemService(AppOpsManager::class.java)
    .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_FINE_LOCATION, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

/** What this phone senses. It works between start and stop, and does nothing otherwise. changed is told of another network or square. */
class PhoneSenses(private val context: Context, changed: () -> Unit = {}) : Senses {
    private val networks = NetworkSense(context, changed)
    private val places = PlaceSense(context, changed = changed)
    private val wifi = WifiSense(context)
    private val bluetooth = BluetoothSense(context)
    private val magnet = FieldSense(context)

    fun start(placesEvery: Duration = Duration.ofSeconds(30)) { networks.start(); places.start(placesEvery) }
    fun stop() { networks.stop(); places.stop() }

    override suspend fun field(): FieldLook = magnet.look()
    override suspend fun network(): Network = networks.now()
    override fun fix(): Fix? = places.fix
    override suspend fun locate() = places.locate()

    override suspend fun nearby(kind: Nearby): NearbyLook = when (kind) {
        Nearby.WIFI -> wifi.look()
        Nearby.BLUETOOTH -> bluetooth.look()
    }

    override suspend fun cells(): CellLook {
        places.again() // The location may have been allowed or turned on meanwhile.
        whyNot()?.let { return CellLook.NotLooked(it) }
        val radio = context.getSystemService(TelephonyManager::class.java) ?: return CellLook.NotLooked(WhyNot.NO_RADIO)
        return withTimeoutOrNull(WAITS_MS) { ask(radio) } ?: CellLook.NotLooked(WhyNot.NO_ANSWER)
    }

    private fun whyNot(): WhyNot? = when {
        !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) -> WhyNot.NO_RADIO
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 -> WhyNot.AIRPLANE_MODE
        context.checkSelfPermission(ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED -> WhyNot.NOT_ALLOWED
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true -> WhyNot.LOCATION_OFF
        !mayUseLocationNow(context) -> WhyNot.OUT_OF_SIGHT
        else -> null
    }

    @SuppressLint("MissingPermission") // whyNot checks it.
    private suspend fun ask(radio: TelephonyManager): CellLook = suspendCancellableCoroutine { wait ->
        val answer = object : TelephonyManager.CellInfoCallback() {
            override fun onCellInfo(info: MutableList<CellInfo>) {
                if (wait.isActive) wait.resume(whyNot()?.let { CellLook.NotLooked(it) } ?: Cells.summarize(info.mapNotNull(::reading)))
            }

            // Without this, Android would turn an error into an empty list, and that would read as “none”.
            override fun onError(errorCode: Int, detail: Throwable?) {
                if (wait.isActive) wait.resume(CellLook.NotLooked(WhyNot.NO_ANSWER))
            }
        }
        try {
            radio.requestCellInfoUpdate(context.mainExecutor, answer)
        } catch (_: SecurityException) {
            wait.resume(CellLook.NotLooked(WhyNot.NOT_ALLOWED))
        } catch (_: UnsupportedOperationException) {
            wait.resume(CellLook.NotLooked(WhyNot.NO_RADIO))
        } catch (_: IllegalStateException) {
            wait.resume(CellLook.NotLooked(WhyNot.NO_ANSWER))
        }
    }

    companion object {
        private const val WAITS_MS = 5_000L

        /** Keeps the technology and the strength. The identity only tells two cells apart while they are counted. */
        fun reading(info: CellInfo): CellReading? {
            val technology = when (info) {
                is CellInfoNr -> "5g"
                is CellInfoLte -> "4g"
                is CellInfoWcdma, is CellInfoTdscdma -> "3g"
                is CellInfoGsm, is CellInfoCdma -> "2g"
                else -> return null
            }
            val age = SystemClock.elapsedRealtime() - info.timestampMillis
            return CellReading(technology, info.cellSignalStrength.dbm, age.coerceAtLeast(0), info.cellIdentity)
        }
    }
}
