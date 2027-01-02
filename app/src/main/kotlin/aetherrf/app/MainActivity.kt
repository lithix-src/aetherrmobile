package aetherrf.app

import aetherrf.app.ui.App
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val model get() = (application as AetherApp).model

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        // The list of recent apps gets no picture, because the map can show exactly where this phone is. Before Android 13 the map itself sees to that.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        setContent {
            val shown by model.shown.collectAsStateWithLifecycle()
            // While joining, the owner's login is in the app. No screenshot and no list of recent apps gets that screen.
            val joining = shown.stage is Stage.Scan || shown.stage is Stage.Confirm
            LaunchedEffect(joining) {
                if (joining) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            App(shown, model)
        }
    }

    override fun onStart() {
        super.onStart()
        (application as AetherApp).notices.clear()
        model.inSight(true)
    }

    override fun onStop() {
        model.inSight(false)
        super.onStop()
    }
}
