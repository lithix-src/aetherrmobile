package aetherrf.core

import java.time.Instant

/** What can be switched off by itself. What is off is neither asked for nor reported. */
enum class Sense { CELLS, WIFI, BLUETOOTH, MAGNETIC }

/** The strength of the magnetic field in all directions together. The station cannot take it yet, so it stays on the phone. */
sealed interface FieldLook {
    /** reliable is false if the phone itself does not trust its sensor. */
    data class Measured(val microtesla: Double, val reliable: Boolean) : FieldLook
    data class NotLooked(val why: WhyNot) : FieldLook
}

/** One value of the last hour, or none. */
data class FieldAt(val at: Instant, val microtesla: Double?)
