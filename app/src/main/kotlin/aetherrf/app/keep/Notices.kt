package aetherrf.app.keep

import aetherrf.app.MainActivity
import aetherrf.app.R
import aetherrf.app.Shown
import aetherrf.app.ui.asks
import aetherrf.app.ui.notice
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

/** The notifications: one while the phone takes part, one that says that it stopped, and one when the station asks for something. None names the station or a place. */
class Notices(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(NotificationChannel(GOES_ON, "This phone takes part", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        manager.createNotificationChannel(NotificationChannel(STOPPED, "It stopped by itself", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(ASKS, "Your station asks", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun goesOn(shown: Shown): Notification {
        val (title, text) = notice(shown)
        val stop = PendingIntent.getService(context, 1, Intent(context, KeepService::class.java).setAction(KeepService.STOP), PendingIntent.FLAG_IMMUTABLE)
        return notification(GOES_ON, title, text).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setCategory(Notification.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(action("Open", open())).addAction(action("Stop", stop)).build()
    }

    fun update(shown: Shown) = show(ID, goesOn(shown))

    fun stopped(title: String, text: String, press: String) =
        show(STOPPED_ID, notification(STOPPED, title, text).setAutoCancel(true).addAction(action(press, open())).build())

    /** The station asks, in the words of the app. A press opens the app, where the card is. It goes when it is too late for an answer. */
    fun asks(wish: Wish?, lasts: Duration) {
        manager.cancel(ASKS_ID) // So that Android tells of a second one too.
        if (wish != null) show(ASKS_ID, notification(ASKS, asks(wish), "Your station asks. Open the app to answer.").setAutoCancel(true).setTimeoutAfter(lasts.toMillis().coerceAtLeast(1)).build())
    }

    val mayAsk get() = manager.areNotificationsEnabled() && manager.getNotificationChannel(ASKS).importance != NotificationManager.IMPORTANCE_NONE

    fun clear() { manager.cancel(STOPPED_ID); manager.cancel(ASKS_ID) }

    @SuppressLint("NotificationPermission") // Without the permission Android shows nothing, and says nothing.
    private fun show(id: Int, one: Notification) = manager.notify(id, one)

    private fun notification(channel: String, title: String, text: String) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notice).setColor(context.getColor(R.color.lime)).setContentTitle(title).setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open())

    private fun open(): PendingIntent = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
    private fun action(name: String, does: PendingIntent) = Notification.Action.Builder(null as Icon?, name, does).build()

    companion object {
        const val ID = 1
        const val STOPPED_ID = 2
        const val ASKS_ID = 3
        private const val GOES_ON = "goes-on"
        private const val STOPPED = "stopped"
        private const val ASKS = "asks"
    }
}
