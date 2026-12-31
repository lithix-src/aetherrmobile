package aetherrf.core

/** One network or device as Android described it. key tells two apart while they are counted, and is then dropped. */
class Heard(val dbm: Int?, val ageMs: Long, val key: Any)

/** Found, nothing and could not look are three different answers. None of them can hold a name or an address. */
sealed interface NearbyLook {
    data class Found(val count: Int, val strongestDbm: Int?) : NearbyLook
    data object Nothing : NearbyLook
    data class NotLooked(val why: WhyNot) : NearbyLook
}

/** What is counted around the phone, under the station's name for it. */
enum class Nearby(val kind: String, val sense: Sense) {
    WIFI("wifi", Sense.WIFI), BLUETOOTH("bluetooth", Sense.BLUETOOTH);

    companion object {
        private const val OLD_MS = 60_000
        private val levels = -127..20 // Bluetooth says 127 when it does not know.

        fun summarize(all: List<Heard>): NearbyLook {
            if (all.isEmpty()) return NearbyLook.Nothing
            val fresh = all.filter { it.ageMs <= OLD_MS }
            if (fresh.isEmpty()) return NearbyLook.NotLooked(WhyNot.TOO_OLD)
            return NearbyLook.Found(fresh.distinctBy { it.key }.size, fresh.mapNotNull { one -> one.dbm?.takeIf { it in levels } }.maxOrNull())
        }
    }
}
