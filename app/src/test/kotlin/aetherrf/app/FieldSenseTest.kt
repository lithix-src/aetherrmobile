package aetherrf.app

import aetherrf.app.sense.PhoneSenses
import aetherrf.core.FieldLook
import aetherrf.core.WhyNot
import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import java.time.Duration

/** What the app makes of the magnetic sensor. The values are made up, and no phone was asked. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FieldSenseTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
    private val main = shadowOf(Looper.getMainLooper())
    private val magnet = ShadowSensor.newInstance(Sensor.TYPE_MAGNETIC_FIELD)

    private fun begin() = CoroutineScope(Dispatchers.Main).async { PhoneSenses(app).field() }.also { main.idle() }
    private fun says(x: Float, y: Float, z: Float, accuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH) =
        sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder(magnet, floatArrayOf(x, y, z)).setAccuracy(accuracy).build())
    private fun Deferred<FieldLook>.answer(): FieldLook {
        repeat(10) { if (isCompleted) return getCompleted(); main.idleFor(Duration.ofSeconds(1)) }
        error("no answer")
    }

    @Test fun `it takes the strength in all directions, leaves out a jump, and then stops reading`() {
        sensors.addSensor(magnet)
        val look = begin()
        says(20f, 0f, 21f); says(12f, 16f, 21f); says(300f, 0f, 0f)
        assertEquals(FieldLook.Measured(29.0, reliable = true), look.answer())
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test fun `a value that the phone does not trust is marked`() {
        sensors.addSensor(magnet)
        val look = begin()
        says(20f, 0f, 21f, SensorManager.SENSOR_STATUS_UNRELIABLE)
        assertEquals(FieldLook.Measured(29.0, reliable = false), look.answer())
    }

    @Test fun `no sensor and no answer are told apart`() {
        assertEquals(FieldLook.NotLooked(WhyNot.NO_MAGNETOMETER), begin().answer())
        sensors.addSensor(magnet)
        assertEquals(FieldLook.NotLooked(WhyNot.NO_ANSWER), begin().answer())
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test fun `the switch ends the reading at once`() {
        sensors.addSensor(magnet)
        val look = begin()
        assertEquals(1, sensors.listeners.size)
        look.cancel()
        main.idle()
        assertTrue(sensors.listeners.isEmpty())
    }
}
