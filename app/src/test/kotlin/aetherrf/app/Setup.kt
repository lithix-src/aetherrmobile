package aetherrf.app

import aetherrf.app.keep.Keeper
import aetherrf.app.store.Locker
import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.HandClock
import aetherrf.core.Joiner
import aetherrf.core.Login
import aetherrf.core.MadeUpFinder
import aetherrf.core.MadeUpPlayer
import aetherrf.core.MadeUpSenses
import aetherrf.core.MadeUpVoice
import aetherrf.core.MadeUpWhereabouts
import aetherrf.core.Outbox
import aetherrf.core.SimulatedStation
import aetherrf.core.StationClient
import aetherrf.core.Wish
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.security.GeneralSecurityException
import java.time.Duration
import kotlin.experimental.xor

/** Not a real cipher: tests on a computer have no Android Keystore. */
class MadeUpLocker : Locker {
    override fun lock(plain: ByteArray) = byteArrayOf(7) + plain.map { it xor 42 }
    override fun open(locked: ByteArray): ByteArray {
        if (locked.firstOrNull() != 7.toByte()) throw GeneralSecurityException("damaged")
        return locked.drop(1).map { it xor 42 }.toByteArray()
    }
}

class MadeUpKeeper(@Volatile var allows: Boolean = false) : Keeper {
    var running = false
    var awake = false
    var wakes: Duration? = null
    var ended: String? = null
    var starts = 0
    override fun start(): Boolean { if (allows) { running = true; starts++ }; return allows }
    override fun stop() { running = false; wakes = null }
    override fun hold() { awake = true }
    override fun letGo() { awake = false }
    override fun wakeAfter(time: Duration) { wakes = time }
    override fun ended(why: String) { ended = why }
    /** What the person was told that the station asks for, and how often. */
    var asked: Wish? = null
    var tells = 0
    var mayTell = true
    override fun asks(wish: Wish?, lasts: Duration) { asked = wish; if (wish != null) tells++ }
    override fun mayTell() = mayTell
}

/** The app with a made-up station, made-up senses and a clock that a test moves. */
class Setup(folder: File) : AutoCloseable {
    val clock = HandClock()
    val station = SimulatedStation { clock.instant() }
    val senses = MadeUpSenses(clock)
    var sensing = false
    val store = LoginStore(folder, MadeUpLocker())
    /** Android as it would keep the app going. Off unless a test says otherwise, so the app pauses out of sight. */
    val keeper = MadeUpKeeper()
    val outbox = Outbox.InMemory()
    val player = MadeUpPlayer()
    val ears = MadeUpVoice()
    val whereabouts = MadeUpWhereabouts(clock)
    val finder = MadeUpFinder(clock)
    var placesEvery: Duration? = null
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** The link that the station prints. Tests reach the made-up station on this computer whatever the link says. */
    val link = "https://station.example.ts.net/#sign-in=${station.owner.secret}"
    /** Where the app really goes. Only a test about certificates changes it. */
    private var reaches = station.url
    fun use(url: String) { reaches = url }
    val model = open()

    fun open() = AppModel(store, SensesSwitch(senses, { sensing = true; placesEvery = it }, { sensing = false }), clock, scope,
        { _, secret, certificate -> StationClient(reaches, secret, timeoutMs = 700, certificate = certificate) }, keeper = keeper, outbox = outbox, media = Media(player, ears), whereabouts = whereabouts, finder = finder, version = "0.7.0")

    /** Android ends the app without a word. What is on the disk stays. */
    fun end() { scope.cancel(); scope = CoroutineScope(SupervisorJob() + Dispatchers.Main); keeper.stop() }

    /** Lets what is due happen, and waits until something is so. */
    fun until(what: String, sofar: () -> Unit = {}, so: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            sofar()
            if (so()) return
            check(System.nanoTime() < end) { "waited in vain for: $what" }
            Thread.sleep(10)
        }
    }

    /** Lets time pass, for the phone's clock and for whatever waits. */
    fun pass(by: Duration) {
        clock.pass(by)
        shadowOf(Looper.getMainLooper()).idleFor(by)
    }

    /** The code of “Add a device”, for a login with these rights. */
    fun invited(vararg scopes: String) = "https://station.example.ts.net/#device=${station.invite(*scopes)}"

    fun joined(takePart: Boolean, link: String = this.link) {
        model.inSight(true)
        model.scanned(link)
        until("the station answers") { (model.shown.value.stage as? Stage.Confirm)?.ready == true }
        model.join("My phone")
        until("it joined") { model.shown.value.stage == Stage.Allow }
        model.answered(takePart)
    }

    val desk get() = model.desk.value!!

    /** A phone that joined with a version of the app that could only look. */
    fun joinedBefore() {
        val old = SimulatedStation.Login("cli_old", "phone-app-old", "rfc_old", "standalone", Joiner.SCOPES)
        station.logins += old
        store.write(Saved(Login("https://station.example.ts.net", old.secret, old.name), "phone-made-up", "My phone", takesPart = false, asked = true))
    }

    val source get() = station.sources.values.single()

    override fun close() { model.inSight(false); scope.cancel(); station.close() }
}
