package aetherrf.app.keep

import java.time.Duration

/** Keeps the phone taking part while the app is out of sight. Android does it, and tests make it up. */
interface Keeper {
    /** Asks Android to let the app go on. It has to be asked while the app is in sight. False if Android does not allow it. */
    fun start(): Boolean
    fun stop()

    /** Keeps the phone awake, at most for some minutes, until [letGo]. */
    fun hold()
    fun letGo()

    /** Wakes the phone after this time, and then says so to the model. */
    fun wakeAfter(time: Duration)

    /** Tells the person that it ended while the app was out of sight. */
    fun ended(why: String)
}
