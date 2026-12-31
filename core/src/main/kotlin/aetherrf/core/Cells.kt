package aetherrf.core

/** One cell as Android described it. key tells two cells apart while they are counted, and is then dropped. */
class CellReading(val technology: String, val dbm: Int?, val ageMs: Long, val key: Any)

data class CellGroup(val technology: String, val count: Int, val strongestDbm: Int?)

/** Why the phone could not look. */
enum class WhyNot(val words: String) {
    NOT_ALLOWED("The exact location is not allowed. Android shows cell towers only with it."),
    LOCATION_OFF("Location is turned off on this phone. Android shows cell towers only with it."),
    AIRPLANE_MODE("Airplane mode is on."),
    NO_RADIO("This phone has no mobile radio, or it is turned off."),
    TOO_OLD("Android gave only old values."),
    NO_ANSWER("Android gave no answer."),
}

/** Found, nothing and could not look are three different answers. */
sealed interface CellLook {
    data class Found(val groups: List<CellGroup>) : CellLook {
        val count get() = groups.sumOf { it.count }
        val strongestDbm get() = groups.mapNotNull { it.strongestDbm }.maxOrNull()
    }
    data object Nothing : CellLook
    data class NotLooked(val why: WhyNot) : CellLook
}

object Cells {
    private const val OLD_MS = 60_000
    private val levels = -160..-20 // Anything else is Android's way to say that it does not know.

    fun summarize(readings: List<CellReading>): CellLook {
        if (readings.isEmpty()) return CellLook.Nothing
        val fresh = readings.filter { it.ageMs <= OLD_MS }
        if (fresh.isEmpty()) return CellLook.NotLooked(WhyNot.TOO_OLD)
        val groups = fresh.groupBy { it.technology }.map { (technology, all) ->
            CellGroup(technology, all.distinctBy { it.key }.size, all.mapNotNull { r -> r.dbm?.takeIf { it in levels } }.maxOrNull())
        }
        return CellLook.Found(groups.sortedByDescending { it.technology })
    }
}
