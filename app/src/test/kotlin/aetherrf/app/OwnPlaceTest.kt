package aetherrf.app

import aetherrf.app.sense.PhoneWhereabouts
import aetherrf.app.ui.App
import aetherrf.app.ui.MapScreen
import aetherrf.core.Fix
import aetherrf.core.Own
import aetherrf.core.SimulatedRadio
import aetherrf.core.SimulatedShows
import aetherrf.core.StationPlace
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Where this phone is on the map, and where the station is from there. The phone is at the observatory of Greenwich. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1500dp-xhdpi")
class OwnPlaceTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var it: Setup

    @Before fun start() { it = Setup(folder.root); it.station.radio = SimulatedRadio(mode = "hackrf", shows = SimulatedShows(sourceId = "phone-made-up")) }
    @After fun close() = it.close()

    private fun ready(takePart: Boolean) { it.joined(takePart); it.until("the rights") { it.desk.state.value.rights.refresh } }
    private fun show() = rule.setContent { val shown by it.model.shown.collectAsState(); App(shown, it.model) { it.clock.instant() } }
    private fun sees(text: String) = it.until("“$text” on the screen", rule::waitForIdle) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { val one = rule.onAllNodes(hasClickAction() and (hasText(text) or hasContentDescription(text))).onFirst(); runCatching { one.performScrollTo() }; one.performClick() }
    private fun drawn(what: String) = it.until("the map has: $what", rule::waitForIdle) { rule.onAllNodes(hasContentDescription(what, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun picture(name: String) {
        it.until("the map itself") { "world" in it.desk.tiles.value && "45_0" in it.desk.tiles.value }
        rule.waitForIdle()
        val file = File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out -> rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    /** The map as it is once the station says something about its own place. */
    private fun showWith(station: StationPlace) {
        ready(takePart = true)
        it.desk.readMap()
        it.until("the map was read") { it.desk.state.value.map != null }
        rule.setContent {
            val shown by it.model.shown.collectAsState(); val does by it.desk.state.collectAsState()
            MapScreen(shown, does.copy(map = does.map?.copy(station = station)), it.desk, it.clock.instant(), it.model.whereabouts)
        }
    }

    @Test fun `the map shows where the phone is while it takes part, and only while the map is open`() {
        ready(takePart = true); show()
        assertFalse(it.whereabouts.asked)
        press("Map")
        sees("Known to about 12 m")
        drawn("you")
        sees("It never leaves this phone")
        sees("does not say where it is itself")
        rule.onNodeWithContentDescription("Center on me").assertExists()
        picture("30-own-place")
        press("Center on me")
        rule.waitForIdle()
        press("Now")
        it.until("nobody asks any more", rule::waitForIdle) { !it.whereabouts.asked }
    }

    @Test fun `a phone that is switched off asks for its place only after a press`() {
        ready(takePart = false); show()
        press("Map")
        sees("Show where I am")
        assertFalse(it.whereabouts.asked)
        press("Show where I am")
        sees("Known to about 12 m")
        assertFalse(it.sensing)
        assertTrue(it.station.sources.isEmpty())
        press("Now"); press("Map")
        sees("Show where I am") // Leaving the map ended it.
        assertFalse(it.whereabouts.asked)
    }

    @Test fun `not known yet, not allowed, turned off and old are told apart`() {
        it.whereabouts.says = Own.Looking
        ready(takePart = true); show()
        press("Map")
        sees("Android has not said yet where the phone is")
        rule.onNodeWithContentDescription("Center on me").assertDoesNotExist()
        it.whereabouts.says = Own.Not(WhyNot.LOCATION_OFF)
        sees("Location is turned off on this phone")
        sees("Turn location on")
        it.whereabouts.says = Own.Not(WhyNot.NOT_ALLOWED)
        sees("may not know where this phone is")
        it.whereabouts.says = Own.At(Fix(51.4779, -0.0015, 12.0, it.clock.instant() - Duration.ofMinutes(7)))
        sees("It was here 7 min ago")
    }

    @Test fun `with the station's place it says how far and in which direction`() {
        showWith(StationPlace.At(51.61, 0.21, 100.0))
        sees("About 21 km to the northeast of you")
        drawn("the station")
        picture("31-station-place")
    }

    @Test fun `too near for a direction it gives none`() {
        showWith(StationPlace.At(51.48, -0.0015, 800.0))
        sees("Less than 1.1 km away. That is too near for a direction")
    }

    @Test fun `a station that knows no place of its own says so`() {
        showWith(StationPlace.Unknown)
        sees("Nobody has told the station where it is")
    }

    @Test fun `the station's place is there without the one of the phone`() {
        it.whereabouts.says = Own.Not(WhyNot.LOCATION_OFF)
        showWith(StationPlace.At(51.61, 0.21, 100.0))
        sees("On the map. How far it is needs the place of this phone")
    }

    @Test fun `the exact place is in nothing that the phone sends`() {
        ready(takePart = true); show()
        press("Map")
        sees("Known to about 12 m")
        it.until("a report") { it.model.shown.value.phone.sentAt != null }
        assertFalse(it.station.requests.any { r -> "51.47" in r || "/v1/place" in r })
        assertEquals(51.48, it.model.shown.value.phone.lastSent!!.place!!.latitude, 0.0)
    }

    @Test fun `Android is asked only between start and stop, and each reason has its name`() {
        val app: Application = RuntimeEnvironment.getApplication()
        val android = shadowOf(app.getSystemService(LocationManager::class.java))
        val place = PhoneWhereabouts(app)
        android.setLocationEnabled(true)
        android.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        place.start()
        assertEquals(Own.Not(WhyNot.NOT_ALLOWED), place.now())
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        assertEquals(Own.Looking, place.now()) // It was allowed meanwhile, and asks by itself.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        android.simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 51.4779; longitude = -0.0015; accuracy = 9f
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(); time = System.currentTimeMillis()
        })
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(9.0, (place.now() as Own.At).fix.accuracyM, 0.0)
        android.setLocationEnabled(false)
        assertEquals(Own.Not(WhyNot.LOCATION_OFF), place.now())
        android.setLocationEnabled(true)
        place.stop()
        assertEquals(Own.Looking, place.now()) // Nothing is kept.
        assertTrue(android.getLocationUpdateListeners(LocationManager.GPS_PROVIDER).isEmpty())
    }
}
