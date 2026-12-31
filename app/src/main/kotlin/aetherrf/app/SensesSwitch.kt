package aetherrf.app

import aetherrf.core.Senses
import java.time.Duration

/** What the sensors have to do besides answering. start takes how often to ask for the place, and may be called again with another time. */
class SensesSwitch(val senses: Senses, val start: (Duration) -> Unit, val stop: () -> Unit)
