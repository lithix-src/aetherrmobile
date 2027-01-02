package aetherrf.app

import aetherrf.app.play.PhoneEars
import aetherrf.app.play.Pipe
import aetherrf.core.wav
import android.view.WindowManager
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What of the map Android may make a picture of by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1500dp-xhdpi")
class PicturesTest {
    private val app = RuntimeEnvironment.getApplication() as AetherApp
    private lateinit var it: Setup
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val before = object : org.junit.rules.ExternalResource() {
        override fun before() { it = Setup(folder.root); app.made = it.model; it.joined(takePart = true) }
        override fun after() = it.close()
    }
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private fun press(text: String) { rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick(); rule.waitForIdle() }
    private val secure get() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test @Config(sdk = [31]) fun `before Android 13 no picture is made of the map, and of the others one may be`() {
        press("Map")
        assertTrue(secure)
        press("Now")
        assertFalse(secure)
    }

    @Test fun `later Android leaves the app out of the recent ones by itself, so screenshots of the map work`() {
        press("Map")
        assertFalse(secure)
    }
}

/** Sound and video that are not as they should be. */
@RunWith(RobolectricTestRunner::class)
class OddMediaTest {
    private fun sound(rate: Int, size: Int? = null) = wav(ByteArray(100), 16_000).also { w -> ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN).run { putInt(24, rate); if (size != null) putInt(40, size) } }

    @Test fun `only sound that a phone can play is read`() {
        assertEquals(100, PhoneEars.Sound.read(sound(16_000))!!.pcm.size)
        assertEquals(100, PhoneEars.Sound.read(sound(16_000, Int.MAX_VALUE - 10))!!.pcm.size)
        for (rate in listOf(0, 1, Int.MAX_VALUE)) assertNull(PhoneEars.Sound.read(sound(rate)))
        val other = sound(16_000).also { w -> "LIST".toByteArray().copyInto(w, 36); ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN).putInt(40, Int.MAX_VALUE - 10) }
        assertNull(PhoneEars.Sound.read(other))
    }

    @Test fun `a pipe that nobody reads says that it is full`() {
        val pipe = Pipe()
        assertFalse(pipe.full)
        val piece = ByteArray(1024 * 1024)
        repeat(49) { pipe.add(piece) }
        assertTrue(pipe.full)
    }
}
