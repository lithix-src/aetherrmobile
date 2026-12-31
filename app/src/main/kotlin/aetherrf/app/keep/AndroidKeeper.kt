package aetherrf.app.keep

import aetherrf.core.Wish
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.PowerManager
import android.os.SystemClock
import java.time.Duration

/** A service with a notification, a lock that keeps the phone awake for one look, and an alarm for the next one. */
class AndroidKeeper(private val context: Context, private val notices: Notices, private val woken: () -> Unit) : Keeper {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aetherrf:look").apply { setReferenceCounted(false) }
    private val alarm = PendingIntent.getBroadcast(context, 0, Intent(context, Rang::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun rang() {
        hold() // Android keeps the phone awake only until this returns.
        woken()
    }

    override fun start(): Boolean {
        // A service of the kind “location” needs it, and Android would end the app without.
        if (context.checkSelfPermission(ACCESS_COARSE_LOCATION) != PERMISSION_GRANTED) return false
        try {
            context.startService(Intent(context, KeepService::class.java))
        } catch (_: IllegalStateException) { // The app went out of sight just now.
            return false
        }
        current = this
        return true
    }

    override fun stop() {
        alarms.cancel(alarm)
        if (current === this) current = null
        context.stopService(Intent(context, KeepService::class.java))
        letGo()
    }

    override fun hold() = lock.acquire(LONGEST_MS)
    override fun letGo() { if (lock.isHeld) lock.release() }

    /** Not to the second: Android may put it off, and a phone that lies still for long wakes at most about every 9 minutes. */
    override fun wakeAfter(time: Duration) =
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + time.toMillis(), alarm)

    override fun ended(why: String) = notices.stopped("This phone is not taking part any more", why, "Open")

    override fun asks(wish: Wish?, lasts: Duration) = notices.asks(wish, lasts)
    override fun mayTell() = notices.mayAsk

    private companion object {
        const val LONGEST_MS = 120_000L
        var current: AndroidKeeper? = null
    }

    /** The alarm. It cannot be sent by other apps, and does nothing if the phone does not take part any more. */
    class Rang : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { current?.rang() }
    }
}
