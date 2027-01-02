package aetherrf.app.keep

import aetherrf.app.MainActivity
import aetherrf.app.R
import aetherrf.app.Shown
import aetherrf.app.ui.asks
import aetherrf.app.ui.clock
import aetherrf.app.ui.notice
import aetherrf.core.Searching
import aetherrf.core.Wish
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import java.time.Duration
import java.time.Instant

/** The notifications: one while the phone takes part, one that says that it stopped, and one when the station asks for something. Two are about a phone that is looked for. None names the station or a place. */
class Notices(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(NotificationChannel(GOES_ON, "This phone takes part", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        manager.createNotificationChannel(NotificationChannel(STOPPED, "It stopped by itself", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(SEARCH, "This phone is looked for", NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(ASKS, "Your station asks", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun goesOn(shown: Shown): Notification {
        val (title, text) = notice(shown)
        return notification(GOES_ON, title, text).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setCategory(Notification.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(action("Open", open())).addAction(behindLock("Stop", service(1, KeepService.STOP))).build()
    }

    fun update(shown: Shown) = show(ID, goesOn(shown))

    fun stopped(title: String, text: String, press: String) =
        show(STOPPED_ID, notification(STOPPED, title, text).setAutoCancel(true).addAction(action(press, open())).build())

    /** The station asks, in the words of the app. A press opens the app, where the card is. It goes when it is too late for an answer. */
    fun asks(wish: Wish?, lasts: Duration) {
        manager.cancel(ASKS_ID) // So that Android tells of a second one too.
        if (wish != null) show(ASKS_ID, notification(ASKS, asks(wish), "Your station asks. Open the app to answer.").setAutoCancel(true).setTimeoutAfter(lasts.toMillis().coerceAtLeast(1)).build())
    }

    val mayAsk get() = sees(ASKS)
    val maySearch get() = sees(SEARCH)
    private fun sees(channel: String) = manager.areNotificationsEnabled() && manager.getNotificationChannel(channel).importance != NotificationManager.IMPORTANCE_NONE

    /** It stands there for as long as the station gets the exact place, because a search is never secret. */
    fun search(searching: Searching?) {
        if (searching == null) return manager.cancel(SEARCH_ID)
        val one = notification(SEARCH, "This phone is being looked for", "Your station gets its exact place, for at most 30 minutes in each search.").setOngoing(true).setOnlyAlertOnce(true)
        if (searching.ringing) one.addAction(action("Stop ringing", service(2, KeepService.HUSH)))
        show(SEARCH_ID, one.addAction(behindLock("End the search", service(3, KeepService.END_SEARCH))).build())
    }

    fun sentLast(at: Instant) = show(LAST_ID, notification(SEARCH, "The battery is low", "At ${clock(at)} this phone sent its exact place to your station, once. It is kept there for up to 24 hours.").setAutoCancel(true).build())

    fun clear() { manager.cancel(STOPPED_ID); manager.cancel(ASKS_ID) }

    @SuppressLint("NotificationPermission") // Without the permission Android shows nothing, and says nothing.
    private fun show(id: Int, one: Notification) = manager.notify(id, one)

    private fun notification(channel: String, title: String, text: String) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notice).setColor(context.getColor(R.color.lime)).setContentTitle(title).setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open())

    private fun service(code: Int, what: String) = PendingIntent.getService(context, code, Intent(context, KeepService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)
    private fun open(): PendingIntent = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
    private fun action(name: String, does: PendingIntent) = Notification.Action.Builder(null as Icon?, name, does).build()

    /** For what only the person with the key to this phone may do. Android asks for the screen lock first. */
    private fun behindLock(name: String, does: PendingIntent) = Notification.Action.Builder(null as Icon?, name, does).setAuthenticationRequired(true).build()

    companion object {
        const val ID = 1
        const val STOPPED_ID = 2
        const val ASKS_ID = 3
        const val SEARCH_ID = 4
        const val LAST_ID = 5
        private const val SEARCH = "search"
        private const val GOES_ON = "goes-on"
        private const val STOPPED = "stopped"
        private const val ASKS = "asks"
    }
}
