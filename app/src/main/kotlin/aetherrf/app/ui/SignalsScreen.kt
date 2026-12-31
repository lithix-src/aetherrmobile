package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.OnAir
import aetherrf.core.StationView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant

/** Everything that the station detected, and beside it what can be listened to and watched. */
@Composable
fun SignalsScreen(shown: Shown, does: DeskShown, air: OnAir?, desk: Desk, now: Instant, plays: Boolean, open: (Boolean) -> Unit, ways: Ways) {
    val may = does.rights.listen != null || does.rights.watch != null
    val scroll = rememberScrollState()
    // Turned on its side, a phone has no room for a player that stays. It is then the first thing that scrolls.
    val stays = LocalWindowInfo.current.containerSize.height >= with(LocalDensity.current) { LEAST_HEIGHT.dp.toPx() }
    val player: (@Composable () -> Unit)? = air?.takeIf { plays && may }?.let { { AirPlayer(it, does, desk, low = !stays) } }
    LaunchedEffect(air?.broadcast) { if (air != null && plays && !stays) scroll.animateScrollTo(0) }
    Screen(shown, scroll, player.takeIf { stays }) {
        if (!stays) player?.invoke()
        if (may) Segments(listOf("Detected", "Listen and watch"), if (plays) 1 else 0) { open(it == 1) }
        TheStation(shown)
        val view = shown.station ?: return@Screen
        if (plays && may) Broadcasts(shown, view, does, air, desk, now) else {
            Title("Detected signals", Type.head(22))
            Detected(view, does, ways, Duration.between(shown.readAt ?: now, now).toMinutes().coerceAtLeast(0))
        }
    }
}

private const val LEAST_HEIGHT = 480

@Composable
private fun Detected(view: StationView, does: DeskShown, ways: Ways, sinceRead: Long) {
    var kind by rememberSaveable { mutableStateOf("") }
    val kinds = view.signals.groupBy { it.type }
    if (kind !in kinds) kind = ""
    if (kinds.isNotEmpty()) Flow {
        Small("Every kind ${view.signals.size}", on = kind.isEmpty()) { kind = "" }
        for ((type, all) in kinds) Small("${sort(type, all.first().title)} ${all.size}", on = kind == type) { kind = type }
    }
    val look = view.look
    if (look == null) return Card("DETECTED", Ink.teal) { Note("The station has not looked in the last 24 hours. That is not the same as nothing there.", Ink.soft) }
    Card("MEASURED", Ink.teal) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Title(look.band, modifier = Modifier.weight(1f))
            Pill("${mhz(look.fromHz)} – ${mhz(look.toHz)} MHz")
        }
        val top = look.strongest.firstOrNull()
        SpectrumChart(look.curve, look.fromHz, look.toHz, "${look.band} as the station measured it." + (top?.let { " The strongest is at ${mhz(it.frequencyHz)} MHz." } ?: ""))
        if (look.curve.isEmpty()) Note("The spectrum of this look is not kept any more.")
        val minutes = look.minutesAgo + sinceRead
        Note("Looked ${if (minutes == 0L) "just now" else ago(Duration.ofMinutes(minutes))}. The band in which most stood out.")
    }
    Card("", Ink.teal) {
        Label("DETECTED", Ink.teal, "Strongest first")
        val these = view.signals.filter { kind.isEmpty() || it.type == kind }
        if (these.isEmpty()) Note("The station looked, and nothing stood out.", Ink.soft)
        for (one in these) SignalLine(one, view, does, ways, withTime = true)
        val more = view.signalsTotal - view.signals.size
        if (more > 0) Note("$more weaker ones are only on the station’s page.")
        Note("Decibels above the noise. What a signal probably is comes from its frequency.")
    }
    if (view.heard.isNotEmpty()) Card("READ FROM MESSAGES", Ink.near) {
        for (one in view.heard) Line(one.title, "") {
            val many = one.count
            if (many == null) Pill("Nobody listened") else Pill("$many heard", if (many > 0) Ink.limeGround else Ink.raised, if (many > 0) Ink.lime else Ink.soft)
        }
        Note("Heard when the station last listened. None heard does not mean that none was there.")
    }
}

private fun sort(type: String, title: String) = when (type) { "fm_broadcast" -> "FM"; "tv_broadcast" -> "Television"; "wireless_sensor" -> "Sensors"; else -> title }
