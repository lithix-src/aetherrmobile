package aetherrf.app.keep

import aetherrf.app.AetherApp
import aetherrf.app.ui.notice
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/** While it runs, Android lets the app go on out of sight. It does nothing but show the notification: the model does the work. */
class KeepService : Service() {
    private val app get() = application as AetherApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var follows: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val model = app.model
        if (intent?.action == STOP) {
            model.takePart(false)
            stopSelf()
        } else if (intent?.action == HUSH || intent?.action == END_SEARCH) {
            if (intent.action == HUSH) model.hush() else model.endSearch()
            if (!model.shown.value.kept) stopSelf()
        } else if (!model.shown.value.kept) {
            // Android ended the app and starts only the service again. From here it would not let the app look, so a tap is needed.
            if (intent == null && model.goesOn) app.notices.stopped("Not taking part any more", "Android ended the app, and lets it go on only after a tap.", AGAIN)
            stopSelf()
        } else try {
            startForeground(Notices.ID, app.notices.goesOn(model.shown.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            if (follows == null) follows = scope.launch { model.shown.distinctUntilChangedBy(::notice).collect { if (it.kept) app.notices.update(it) } }
        } catch (_: SecurityException) { // The location was taken back just now.
            refused()
        } catch (_: IllegalStateException) { // The app went out of sight before Android came to it.
            refused()
        }
        return START_STICKY
    }

    private fun refused() { app.model.notKept(); stopSelf() }

    override fun onDestroy() = scope.cancel()
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val STOP = "aetherrf.app.STOP"
        const val HUSH = "aetherrf.app.HUSH"
        const val END_SEARCH = "aetherrf.app.END_SEARCH"
        const val AGAIN = "Take part again"
    }
}

/** After a restart of the phone, or an update of the app, Android does not let the app look until someone opens it. So this only says so. */
class StartedAgain : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val since = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> "restart"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "update"
            else -> return
        }
        val app = context.applicationContext as AetherApp
        if (app.model.goesOn && !app.model.shown.value.kept) app.notices.stopped("Not taking part since the $since", "Android lets the app go on only after a tap.", KeepService.AGAIN)
    }
}
