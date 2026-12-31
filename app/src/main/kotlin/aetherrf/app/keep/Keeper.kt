package aetherrf.app.keep

import aetherrf.core.Wish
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

    /** Tells the person that the station asks for something, for at most this time, or takes that back with null. */
    fun asks(wish: Wish?, lasts: Duration)

    /** Whether the person would see that. */
    fun mayTell(): Boolean
}
