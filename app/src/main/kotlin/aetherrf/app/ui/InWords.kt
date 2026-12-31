package aetherrf.app.ui

import aetherrf.app.Reach
import aetherrf.app.Shown
import aetherrf.core.Broadcast
import aetherrf.core.CellLook
import aetherrf.core.Channel
import aetherrf.core.ChannelKind
import aetherrf.core.ConnectionLook
import aetherrf.core.Counted
import aetherrf.core.Dial
import aetherrf.core.Finding
import aetherrf.core.HowOften
import aetherrf.core.Less
import aetherrf.core.Medium
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.RadioState
import aetherrf.core.Rights
import aetherrf.core.Screen
import aetherrf.core.Seen
import aetherrf.core.Sense
import aetherrf.core.Signal
import aetherrf.core.Via
import aetherrf.core.Wish
import aetherrf.core.Witness
import androidx.compose.ui.graphics.Color
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** A number with a real minus sign. */
fun minus(v: Number) = v.toString().replace('-', '−')
fun dbm(v: Int) = "${minus(v)} dBm"
fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
fun mhz(hz: Long): String = String.format(Locale.ROOT, "%.1f", hz / 1e6).removeSuffix(".0")
fun db(v: Double) = String.format(Locale.ROOT, "%.1f", v).removeSuffix(".0") + " dB"

fun ago(d: Duration): String = when {
    d.seconds < 60 -> "${d.seconds.coerceAtLeast(0)} s ago"
    d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
    d.toHours() < 48 -> count(d.toHours().toInt(), "hour ago", "hours ago")
    else -> "${d.toDays()} days ago"
}

fun clock(at: Instant, zone: ZoneId = ZoneId.systemDefault()): String = DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(at)

fun via(v: Via) = when (v) {
    Via.CELLULAR -> "mobile data"
    Via.WIFI -> "Wi-Fi"
    Via.WIRED -> "a cable"
    Via.OTHER -> "another way"
}

fun name(sense: Sense) = when (sense) { Sense.CELLS -> "Cell towers"; Sense.WIFI -> "Wi-Fi"; Sense.BLUETOOTH -> "Bluetooth"; Sense.MAGNETIC -> "Magnetic field" }
fun things(kind: Nearby, n: Int) = when (kind) { Nearby.WIFI -> count(n, "network", "networks"); Nearby.BLUETOOTH -> count(n, "device", "devices") }

fun reach(shown: Shown): Pair<Color, String> = when {
    shown.phone.connection is ConnectionLook.None && shown.phone.on -> Ink.amber to "No network"
    shown.reach == Reach.ONLINE -> Ink.lime to "Station online"
    shown.reach == Reach.ASKING -> Ink.dim to "Asking"
    shown.reach == Reach.SILENT -> Ink.amber to "No answer"
    shown.reach == Reach.STRANGER -> Ink.redInk to "Not your station"
    shown.reach == Reach.LOGIN_ENDED -> Ink.redInk to "Login ended"
    else -> Ink.amber to "Refused"
}

fun radio(state: RadioState): String? = when (state) {
    RadioState.OK, RadioState.UNKNOWN -> null
    RadioState.FAULT -> "The station’s radio has a fault, so it receives nothing now. The station’s page says what to do."
    RadioState.UNAVAILABLE -> "The station cannot use its radio now. The station’s page says what to do."
    RadioState.HELD -> "The owner stopped the station’s radio. It receives nothing until they release it."
}

/** What the station lets a login do, in one sentence. */
fun may(scopes: Set<String>): String {
    val all = listOfNotNull(
        "report".takeIf { "report" in scopes }, "read".takeIf { "observe" in scopes }, "see places".takeIf { "locate" in scopes },
        "use the radio".takeIf { "submit" in scopes && "live" in scopes }, "ask".takeIf { "discuss" in scopes },
    )
    return if (all.size == 1) "${all[0]}. Nothing else" else all.joinToString(", ")
}

/** What a report said, line by line. */
fun lines(finding: Finding): Pair<String, String> {
    finding.frequencyHz?.let { return "${exact(it)} MHz" to if (finding.state == Finding.FOUND) "Comes in, you said" else "Does not come in, you said" }
    val nearby = Nearby.entries.firstOrNull { it.kind == finding.kind }
    val left = if (finding.kind == "connection") "Connection" else nearby?.let { name(it.sense) } ?: listOfNotNull("Cell towers", finding.technology?.uppercase(Locale.ROOT)).joinToString(", ")
    val right = when (finding.state) {
        Finding.NOTHING -> if (finding.kind == "connection") "No network" else "Looked, and found none"
        Finding.NOT_LOOKED -> "Could not look"
        else -> if (finding.kind == "connection") listOfNotNull(finding.via?.let(::via), finding.delayMs?.let { "$it ms" }, finding.speedKbps?.let(::speed)).joinToString(", ")
            else listOfNotNull(finding.count?.toString(), finding.levelDbm?.let(::dbm)).joinToString(", ")
    }
    return left to right
}

/** The title and the text of the notification. It has a clock time, because nobody updates “1 min ago” while the phone sleeps. */
fun notice(shown: Shown): Pair<String, String> {
    val phone = shown.phone
    val waits = count(phone.waiting, "report waits", "reports wait")
    if (phone.less.paused) return "Paused, because your station asked" to "Nothing is reported until it takes that back."
    return when (phone.connection) {
        is ConnectionLook.None -> "No network: $waits" to "They are sent when there is a network, for up to 24 hours."
        is ConnectionLook.Silent -> "The station does not answer: $waits" to "They are sent when it answers, for up to 24 hours."
        else -> "This phone takes part" to listOfNotNull(
            phone.cells?.let { look ->
                when (look) {
                    is CellLook.Found -> count(look.count, "cell tower", "cell towers") + (look.strongestDbm?.let { ", strongest ${dbm(it)}" } ?: "") + "."
                    CellLook.Nothing -> "Looked, and found no cell tower."
                    is CellLook.NotLooked -> "Could not look for cell towers."
                }
            },
            phone.nearby[Nearby.WIFI]?.let { look ->
                when (look) {
                    is NearbyLook.Found -> count(look.count, "Wi-Fi network.", "Wi-Fi networks.")
                    NearbyLook.Nothing -> "Looked, and found no Wi-Fi network."
                    is NearbyLook.NotLooked -> "Could not look for Wi-Fi."
                }
            },
            phone.sentAt?.let { "Last report at ${clock(it)}." },
        ).ifEmpty { listOf("Looking for the first time.") }.joinToString(" ")
    }
}

/** What the station asks for, as one question. It has no place and no address, because a notification shows it too. */
fun asks(wish: Wish) = when (wish.kind) {
    Wish.Kind.LOOK -> "Look again now?"
    Wish.Kind.SHOW -> "Open “${wish.screen?.let(::name)}”?"
    Wish.Kind.ASK -> "Does ${wish.frequencyHz?.let(::exact)} MHz come in where you are?"
}
fun name(screen: Screen) = when (screen) { Screen.NOW -> "Now"; Screen.SIGNALS -> "Signals"; Screen.MAP -> "Map"; Screen.ASK -> "Ask" }

/** What a press does, where the question alone does not say it. */
fun about(wish: Wish): String? = when (wish.kind) {
    Wish.Kind.LOOK -> "The phone looks for ${list(wish.senses.map(::sense))}, and reports it."
    Wish.Kind.SHOW -> wish.frequencyHz?.let { "It is about ${exact(it)} MHz." }
    Wish.Kind.ASK -> "Your answer goes to the station with the square of about 1 km, as what a person noticed."
}
private fun sense(name: String) = when (name) { "connection" -> "the connection"; "cellular" -> "cell towers"; "wifi" -> "Wi-Fi"; "bluetooth" -> "Bluetooth"; "place" -> "the place"; "signal" -> "your answers about broadcasts"; else -> name }
private fun list(all: List<String>) = if (all.size < 2) all.joinToString() else all.dropLast(1).joinToString(", ") + " and " + all.last()

/** What an owner asked this phone to do less, or null. */
fun less(less: Less): String? = when {
    !less.any -> null
    less.paused -> "An owner of your station asked this phone to pause. It reports nothing until they take that back."
    else -> "An owner of your station asked this phone to " + listOfNotNull(
        less.paceSeconds?.let { "report at most every ${if (it < 120) "$it seconds" else "${it / 60} minutes"}" },
        less.off.takeIf { it.isNotEmpty() }?.let { "leave out ${list(it.map(::sense))}" },
    ).joinToString(" and ") + ". Your own switches stay as they are."
}

fun name(often: HowOften) = when (often) { HowOften.SPARING -> "Sparing"; HowOften.USUAL -> "Usual"; HowOften.OFTEN -> "Often" }

fun about(often: HowOften) = "${name(often)}: about every ${often.every.toMinutes()} minutes, and sooner after you moved to another square or changed the network." + when (often) {
    HowOften.SPARING -> " The station calls a phone quiet after 10 minutes, so this one often looks quiet there."
    HowOften.USUAL -> ""
    HowOften.OFTEN -> " It needs the most battery."
}

fun speed(kbps: Long) = if (kbps < 1000) "$kbps kbit/s" else "about ${kbps / 1000} Mbit/s"

/** The name of a kind that arrives here, short enough for a small sign. */
fun short(kind: String) = when (kind) {
    "television" -> "TV"; "fm_radio" -> "FM"; "weather_radio" -> "Weather radio"; "aircraft" -> "Aircraft"; "ships" -> "Ships"; "sensors" -> "Sensors"; else -> "Other"
}

fun span(seconds: Int) = when { seconds < 90 -> "$seconds s"; seconds < 5400 -> "${(seconds + 30) / 60} min"; else -> "${(seconds + 1800) / 3600} h" }

/** The broadcast that a signal probably is, or null if it cannot be played. A measured line is never exactly at its channel. */
fun broadcast(one: Signal, channels: List<ChannelKind>, rights: Rights): Broadcast? {
    if (one.type !in setOf("fm_broadcast", "weather_radio", "tv_broadcast")) return null
    val watch = one.type == "tv_broadcast"
    if ((if (watch) rights.watch else rights.listen) == null) return null
    // The station's own list has the exact ones. A television channel is 6 MHz wide, and an FM station 0.2.
    val near = channels.firstOrNull { it.type == one.type }?.channels?.minByOrNull { abs(it.frequency_hz - one.frequencyHz) }?.takeIf { abs(it.frequency_hz - one.frequencyHz) <= if (watch) 3_000_000 else 60_000 }
    if (near != null) return broadcast(near, one.type)
    val step = if (one.type == "weather_radio") 25_000L else 100_000L
    return if (watch) null else ((one.frequencyHz + step / 2) / step * step).let { Broadcast(Medium.LISTEN, it, "${exact(it)} MHz") }
}

fun broadcast(one: Channel, type: String) =
    if (type == "tv_broadcast") Broadcast(Medium.WATCH, one.frequency_hz, one.name ?: one.title) else Broadcast(Medium.LISTEN, one.frequency_hz, one.name ?: "${exact(one.frequency_hz)} MHz")

/** 98.5, and 162.475 for weather radio. */
fun exact(hz: Long): String = Dial.mhz(hz)

/** What the station itself says about a broadcast in the list. */
fun station(state: String) = when (state) {
    "here" -> "The station: in its newest look"
    "missed" -> "The station: not in its newest look, but shortly before"
    "old" -> "The station: found it, and has not looked for a day"
    "gone" -> "The station: does not find it now"
    "not_checked", "not_looked" -> "The station: has not looked"
    "unreadable" -> "The station: on the air, but could not be received"
    "weak" -> "The station: something is there, but too little for its own list"
    "nothing" -> "The station: looked, and did not find it"
    else -> "The station: ${state.replace('_', ' ')}"
}

/** What another device says about a broadcast. person: somebody there noticed it. */
fun witness(one: Witness, now: Instant) = "${one.name}: " + when (one.state) {
    Seen.FOUND -> if (one.person) "comes in there, somebody says" else "found it"
    Seen.NOTHING -> if (one.person) "does not come in there, somebody says" else "looked, and did not find it"
    Seen.NOT_LOOKED -> "could not look"
} + ", ${ago(Duration.between(one.at, now))}"

/** Everything that one device counted, in one line. */
fun counts(all: List<Counted>) = all.groupBy { it.kind }.entries.joinToString(". ") { (kind, these) ->
    val found = these.filter { it.state == Finding.FOUND }
    val what = when (kind) { "cellular" -> "Cell towers"; "wifi" -> "Wi-Fi"; else -> "Bluetooth" }
    val best = found.mapNotNull { it.levelDbm }.maxOrNull()
    "$what: " + when {
        found.isNotEmpty() -> found.sumOf { it.count ?: 0 }.toString() + (best?.let { ", strongest ${dbm(it)}" } ?: "")
        these.any { it.state == Finding.NOTHING } -> "looked, and found none"
        else -> "could not look"
    }
}
