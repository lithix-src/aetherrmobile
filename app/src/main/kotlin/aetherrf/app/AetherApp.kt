package aetherrf.app

import aetherrf.app.keep.AndroidKeeper
import aetherrf.app.keep.Notices
import aetherrf.app.play.AndroidPlayer
import aetherrf.app.play.PhoneEars
import aetherrf.app.sense.PhoneFinder
import aetherrf.app.sense.PhoneSenses
import aetherrf.app.sense.PhoneWhereabouts
import aetherrf.app.store.KeystoreLocker
import aetherrf.app.store.LoginStore
import aetherrf.app.store.ReportStore
import aetherrf.core.numbers
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.time.Clock

/** Holds the one model, which the screens and the service share. It outlives both. */
class AetherApp : Application() {
    val notices by lazy { Notices(this) }

    /** The picture of a television channel goes from here to the screen that shows it. */
    val player by lazy { AndroidPlayer(this) { model.desk.value?.tuner?.pause(true) } }

    /** Tests put their own here before anything asks for it. */
    internal var made: AppModel? = null
    val model: AppModel get() = made ?: make().also { made = it }

    private fun make(): AppModel {
        lateinit var model: AppModel
        val keeper = AndroidKeeper(this, notices) { model.changed() }
        // A change may come while the phone sleeps, and it has to stay awake for the look that follows.
        val senses = PhoneSenses(this) { keeper.hold(); model.changed() }
        val locker = KeystoreLocker()
        val media = Media(player, PhoneEars(this))
        model = AppModel(
            LoginStore(noBackupFilesDir, locker), SensesSwitch(senses, senses::start, senses::stop), Clock.systemUTC(),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), keeper = keeper, outbox = ReportStore(File(noBackupFilesDir, "waiting"), locker),
            media = media, whereabouts = PhoneWhereabouts(this), finder = PhoneFinder(this, notices) { model.changed() }, version = numbers(packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()),
        )
        return model
    }
}
