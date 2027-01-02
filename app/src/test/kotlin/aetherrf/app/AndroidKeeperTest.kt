package aetherrf.app

import aetherrf.app.keep.AndroidKeeper
import aetherrf.app.keep.KeepService
import aetherrf.app.keep.Notices
import aetherrf.app.keep.StartedAgain
import aetherrf.core.Wish
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import android.os.SystemClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager
import java.time.Duration
import java.time.Instant

/** What the app asks of Android to go on out of sight. Android is Robolectric's here, and no phone was tried. */
@RunWith(RobolectricTestRunner::class)
class AndroidKeeperTest {
    @get:Rule val folder = TemporaryFolder()
    private val app = RuntimeEnvironment.getApplication() as AetherApp
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private lateinit var it: Setup
    private var woken = 0
    private val keeper by lazy { AndroidKeeper(app, app.notices) { woken++ } }

    @Before fun start() { it = Setup(folder.root); it.keeper.allows = true; app.made = it.model }
    @After fun close() { it.model.takePart(false); it.close(); keeper.stop() }

    private fun takesPart() { it.joined(takePart = true); it.until("a report") { it.model.shown.value.phone.sentAt != null } }
    private fun service() = Robolectric.buildService(KeepService::class.java).create()
    private fun Notification?.title() = this?.extras?.getString(Notification.EXTRA_TITLE)
    private fun Notification?.text() = this?.extras?.getString(Notification.EXTRA_TEXT)

    @Test fun `it asks only if the location is allowed`() {
        assertFalse(keeper.start())
        assertNull(shadowOf(app).peekNextStartedService())
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)
        assertTrue(keeper.start())
        assertEquals(KeepService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
    }

    @Test fun `the alarm wakes a phone that sleeps, and holds it awake until the look is over`() {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        keeper.start()
        keeper.wakeAfter(Duration.ofMinutes(5))
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, alarm.type)
        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(SystemClock.elapsedRealtime() + 300_000, alarm.triggerAtMs)
        alarm.operation!!.send()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, woken)
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        keeper.letGo()
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test fun `there is one alarm at a time, and none after it stopped`() {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        keeper.start()
        keeper.wakeAfter(Duration.ofMinutes(5))
        keeper.wakeAfter(Duration.ofMinutes(2))
        assertEquals(1, alarms.scheduledAlarms.size)
        keeper.hold()
        keeper.stop()
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    @Test fun `the service shows what the phone senses, and never the station or the place`() {
        takesPart()
        val service = service().startCommand(0, 1).get()
        val shadow = shadowOf(service)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, service.foregroundServiceType)
        val one = shadow.lastForegroundNotification
        assertEquals("This phone takes part", one.title())
        assertTrue(one.text()!!, one.text()!!.startsWith("4 cell towers, strongest −91 dBm. 14 Wi-Fi networks. Last report at "))
        for (word in listOf("station.example", "51.48")) assertFalse(word in "${one.title()} ${one.text()}")
        assertEquals(listOf("Open", "Stop"), one.actions.map { a -> a.title.toString() })
        it.senses.network = aetherrf.core.Network.None
        it.pass(Duration.ofSeconds(10))
        it.until("the notification says so") { notifications.getNotification(Notices.ID).title() == "No network: 1 report waits" }
    }

    @Test fun `Stop in the notification turns everything off`() {
        takesPart()
        val service = Robolectric.buildService(KeepService::class.java, Intent(KeepService.STOP)).create().startCommand(0, 1).get()
        assertFalse(it.sensing)
        assertFalse(it.model.shown.value.phone.on)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test fun `if Android starts only the service again, it does not look, and asks for a tap`() {
        takesPart()
        it.end()
        app.made = it.open()
        val looks = it.senses.looks
        val service = service().get()
        service.onStartCommand(null, 0, 1)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals("Not taking part any more", notifications.getNotification(Notices.STOPPED_ID).title())
        assertEquals(looks, it.senses.looks)
    }

    @Test fun `after a restart it says that it stopped, and one tap opens the app`() {
        takesPart()
        it.end()
        app.made = it.open()
        StartedAgain().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val one = notifications.getNotification(Notices.STOPPED_ID)
        assertEquals("Not taking part since the restart", one.title())
        assertEquals("Take part again", one.actions.single().title.toString())
        assertEquals(MainActivity::class.java.name, shadowOf(one.contentIntent).savedIntent.component!!.className)
        StartedAgain().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals("Not taking part since the update", notifications.getNotification(Notices.STOPPED_ID).title())
    }

    @Test fun `after a restart it says nothing if it was off, or only in sight`() {
        takesPart()
        it.model.inBackground(false)
        StartedAgain().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        it.model.inBackground(true)
        it.model.takePart(false)
        StartedAgain().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(notifications.getNotification(Notices.STOPPED_ID))
    }

    @Test fun `it says why it ended`() {
        keeper.ended("Made up")
        assertNotNull(notifications.getNotification(Notices.STOPPED_ID))
        assertEquals("Made up", notifications.getNotification(Notices.STOPPED_ID).text())
    }

    private fun wish(id: String, hz: Long) = Wish(id, Wish.Kind.ASK, agent = true, until = Instant.now().plusSeconds(3600), frequencyHz = hz)

    @Test fun `it says what the station asks, in its own words, until it is too late`() {
        keeper.asks(wish("req_1", 98_500_000), Duration.ofMinutes(40))
        val one = notifications.getNotification(Notices.ASKS_ID)
        assertEquals("Does 98.5 MHz come in where you are?", one.title())
        assertEquals("Your station asks. Open the app to answer.", one.text())
        assertEquals(2_400_000, one.timeoutAfter)
        assertEquals(MainActivity::class.java.name, shadowOf(one.contentIntent).savedIntent.component!!.className)
        keeper.asks(null, Duration.ZERO)
        assertNull(notifications.getNotification(Notices.ASKS_ID))
    }

    @Test fun `a search stands there until it ends, with both buttons, and never says where the phone is`() {
        app.notices.search(aetherrf.core.Searching("req_1", ringing = true))
        val one = notifications.getNotification(Notices.SEARCH_ID)
        assertEquals("This phone is being looked for", one.title())
        assertTrue(one.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(listOf("Stop ringing", "End the search"), one.actions.map { a -> a.title.toString() })
        assertEquals(listOf(KeepService.HUSH, KeepService.END_SEARCH), one.actions.map { a -> shadowOf(a.actionIntent).savedIntent.action })
        app.notices.search(null)
        assertNull(notifications.getNotification(Notices.SEARCH_ID))
    }

    @Test fun `without the permission, or with that kind switched off, nobody would see it`() {
        assertTrue(keeper.mayTell())
        notifications.setNotificationsEnabled(false)
        assertFalse(keeper.mayTell())
    }

    @Test fun `what turns something off asks for the screen lock, and silence does not`() {
        takesPart()
        fun locked(one: Notification) = one.actions.filter { a -> a.isAuthenticationRequired }.map { a -> a.title.toString() }
        assertEquals(listOf("Stop"), locked(app.notices.goesOn(it.model.shown.value)))
        app.notices.search(aetherrf.core.Searching("req_1", ringing = true))
        assertEquals(listOf("End the search"), locked(notifications.getNotification(Notices.SEARCH_ID)))
        app.notices.search(null)
    }
}
