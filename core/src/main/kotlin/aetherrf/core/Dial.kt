package aetherrf.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/** What someone typed to listen to or to watch. */
sealed interface Dialed {
    data class Plays(val broadcast: Broadcast) : Dialed
    /** Why nothing can be played there, and what can. */
    data class Cannot(val words: String) : Dialed
}

/**
 * The public broadcasts that a station can play, as in its table internal/bands: FM radio, NOAA weather radio, and television.
 * It only helps while typing. The station checks every request again, and refuses everything else.
 */
object Dial {
    const val FM = "fm_broadcast"
    const val WEATHER = "weather_radio"
    const val TELEVISION = "tv_broadcast"

    private const val MHZ = 1_000_000L
    private const val FM_STEP = 100_000L
    private const val WEATHER_STEP = 25_000L
    private const val WIDTH = 6 * MHZ
    private val fm = 87_500_000L until 108_000_000L
    private val weather = 162_400_000L..162_550_000L
    private val weatherBand = 162_375_000L until 162_575_000L

    private class Piece(val hz: LongRange, val first: Int)
    private val television = listOf(Piece(54 * MHZ until 72 * MHZ, 2), Piece(76 * MHZ until 88 * MHZ, 5), Piece(174 * MHZ until 216 * MHZ, 7), Piece(470 * MHZ until 608 * MHZ, 14))
    private val numbers = 2..36

    private const val HOW = "Type a frequency in MHz, such as 98.5, or a television channel, such as 25."
    private const val WHICH = "Television channels are 2 to 36 on the air. A television often shows another number."
    private const val NONE = "There is no public broadcast that a station can play. It plays FM from 87.5 to 107.9 MHz, weather radio from 162.4 to 162.55 MHz, and television channels 2 to 36."

    /** null if nothing was typed. channels is what the station listed: it knows names, and the numbers that a television shows. */
    fun read(text: String, channels: List<ChannelKind>): Dialed? {
        val typed = text.trim().lowercase(Locale.ROOT).replace(',', '.')
        if (typed.isEmpty()) return null
        val number = typed.removePrefix("fm").removePrefix("tv").removePrefix("channel").removePrefix("ch").removeSuffix("mhz").trim()
        val isChannel = typed.startsWith("tv") || typed.startsWith("ch")
        val shown = Regex("""(\d{1,2})[.-](\d{1,3})""").matchEntire(number)?.takeUnless { typed.endsWith("mhz") || typed.startsWith("fm") }?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }
        if (!Regex("""\d{1,4}(\.\d{1,6})?""").matches(number)) return if (shown == null) Dialed.Cannot(HOW) else program(shown, channels)
        if (isChannel || !typed.startsWith("fm") && !typed.endsWith("mhz") && number.toIntOrNull() in numbers) {
            if ('.' in number) return program(number, channels)
            return middle(number.toInt())?.let { Dialed.Plays(broadcast(TELEVISION, it, channels)) } ?: Dialed.Cannot(WHICH)
        }
        val hz = BigDecimal(number).multiply(BigDecimal(MHZ)).setScale(0, RoundingMode.UNNECESSARY).toLong()
        val type = typeAt(hz)
        return when {
            type == null && shown != null && hz < television[0].hz.first -> program(shown, channels)
            type == null -> Dialed.Cannot(if (hz in 37 * MHZ..53 * MHZ) WHICH else NONE)
            type == FM && hz % FM_STEP != 0L -> Dialed.Cannot("FM stations are 0.1 MHz apart. Try ${listOf(hz / FM_STEP, hz / FM_STEP + 1).map { it * FM_STEP }.filter { it in fm }.joinToString(" or ", transform = ::mhz)}.")
            type == WEATHER && (hz !in weather || hz % WEATHER_STEP != 0L) -> Dialed.Cannot("Weather radio has seven channels, 0.025 MHz apart, from 162.4 to 162.55 MHz.")
            else -> Dialed.Plays(broadcast(type, if (type == TELEVISION) channelAt(hz)!!.second else hz, channels))
        }
    }

    /** The kind of broadcast and its exact frequency that a found signal most likely belongs to, or null if it is none. */
    fun near(hz: Long): Pair<String, Long>? {
        fun nearest(step: Long, band: LongRange) = ((hz + step / 2) / step * step).takeIf { it in band }
        return when (typeAt(hz)) {
            FM -> nearest(FM_STEP, fm)?.let { FM to it }
            WEATHER -> nearest(WEATHER_STEP, weather)?.let { WEATHER to it }
            TELEVISION -> TELEVISION to channelAt(hz)!!.second
            else -> null
        }
    }

    /** What to show for a broadcast that no list of the station has. */
    fun channel(type: String, hz: Long): Channel = if (type == TELEVISION) channelAt(hz)!!.let { Channel(it.second, "Channel ${it.first}", it.first) } else Channel(hz, "${mhz(hz)} MHz")

    /** 98.5, and 162.475 for weather radio. */
    fun mhz(hz: Long): String = String.format(Locale.ROOT, "%.3f", hz / 1e6).trimEnd('0').let { if (it.endsWith('.')) it + "0" else it }

    private fun typeAt(hz: Long) = when {
        hz in fm -> FM // It begins inside of television channel 6, as in the station's table.
        hz in weatherBand -> WEATHER
        television.any { hz in it.hz } -> TELEVISION
        else -> null
    }

    private fun channelAt(hz: Long): Pair<Int, Long>? = television.firstOrNull { hz in it.hz }?.let { piece ->
        val n = (hz - piece.hz.first) / WIDTH
        piece.first + n.toInt() to piece.hz.first + n * WIDTH + WIDTH / 2
    }

    private fun middle(number: Int): Long? = television.lastOrNull { number >= it.first }?.let { it.hz.first + (number - it.first) * WIDTH + WIDTH / 2 }?.takeIf { channelAt(it)?.first == number }

    private fun known(type: String, hz: Long, channels: List<ChannelKind>) = channels.firstOrNull { it.type == type }?.all?.firstOrNull { abs(it.frequency_hz - hz) < if (type == TELEVISION) WIDTH / 2 else 1 }

    private fun broadcast(type: String, hz: Long, channels: List<ChannelKind>): Broadcast {
        val one = known(type, hz, channels)
        return Broadcast(if (type == TELEVISION) Medium.WATCH else Medium.LISTEN, hz, one?.name ?: channel(type, hz).title)
    }

    /** A number such as 9.1 is what a television shows. Only a channel that was received before says which one it is. */
    private fun program(shown: String, channels: List<ChannelKind>): Dialed {
        for (one in channels.firstOrNull { it.type == TELEVISION }?.all.orEmpty())
            one.programs.firstOrNull { it.channel == shown }?.let { return Dialed.Plays(Broadcast(Medium.WATCH, one.frequency_hz, one.name ?: one.title, it.number)) }
        return Dialed.Cannot("The station has not received a program $shown lately, so it does not know where that is. Type the channel on the air, 2 to 36.")
    }
}
