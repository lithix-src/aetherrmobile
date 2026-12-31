package aetherrf.app

import aetherrf.app.sense.PhoneSenses
import aetherrf.app.store.KeystoreLocker
import aetherrf.app.store.LoginStore
import aetherrf.app.ui.App
import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Clock

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val senses = PhoneSenses(app)
    val model = AppModel(LoginStore(app.noBackupFilesDir, KeystoreLocker()), SensesSwitch(senses, senses::start, senses::stop), Clock.systemUTC(), viewModelScope)

    override fun onCleared() = model.inSight(false)
}

class MainActivity : ComponentActivity() {
    private val held by viewModels<AppViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            val shown by held.model.shown.collectAsStateWithLifecycle()
            // While joining, the owner's login is in the app. No screenshot and no list of recent apps gets that screen.
            val joining = shown.stage is Stage.Scan || shown.stage is Stage.Confirm
            LaunchedEffect(joining) {
                if (joining) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            App(shown, held.model)
        }
    }

    override fun onStart() {
        super.onStart()
        held.model.inSight(true)
    }

    override fun onStop() {
        held.model.inSight(false)
        super.onStop()
    }
}
