package aetherrf.app.sense

import aetherrf.core.FieldLook
import aetherrf.core.WhyNot
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.sqrt

/** Reads the magnetic sensor for a moment, and not in between. It needs no permission. */
class FieldSense(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)

    suspend fun look(): FieldLook {
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) ?: return FieldLook.NotLooked(WhyNot.NO_MAGNETOMETER)
        val values = mutableListOf<Double>()
        var accuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
        val enough = CompletableDeferred<Unit>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values.map { it.toDouble() }
                values += sqrt(x * x + y * y + z * z)
                accuracy = event.accuracy
                if (values.size >= ENOUGH) enough.complete(Unit)
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit // Each value brings its own.
        }
        try {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI, Handler(Looper.getMainLooper()))
            withTimeoutOrNull(READS_MS) { enough.await() }
        } finally {
            manager.unregisterListener(listener)
        }
        if (values.isEmpty()) return FieldLook.NotLooked(WhyNot.NO_ANSWER)
        // The middle one, so that a single jump does not count.
        return FieldLook.Measured(values.sorted()[values.size / 2], accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_LOW)
    }

    private companion object {
        const val ENOUGH = 9
        const val READS_MS = 2_000L
    }
}
