package aetherrf.app.ui

import aetherrf.app.DeskShown
import aetherrf.core.Broadcast
import aetherrf.core.Here
import aetherrf.core.Item
import aetherrf.core.Medium
import aetherrf.core.News
import aetherrf.core.Signal
import aetherrf.core.StationView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant

/** What arrives at the station now, and what is new. Only Refresh and the buttons of the news use its radio. */
@Composable
fun HereCard(here: Here, does: DeskShown, readAt: Instant, now: Instant, refresh: (Boolean) -> Unit, ways: Ways) = Card("HERE NOW", Ink.near) {
    Flow {
        for (kind in here.kinds) {
            val many = kind.count
            Row(
                Modifier.clip(RoundedCornerShape(6.dp)).background(Ink.raised).alpha(if (many == null) .55f else 1f).padding(horizontal = 9.dp, vertical = 6.dp)
                    .clearAndSetSemantics { contentDescription = "${kind.title}: ${many ?: "nobody looked"}".replace("NOAA weather radio", "Weather radio") },
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Words(short(kind.kind), Type.text(12.5, color = Ink.soft))
                Words(many?.toString() ?: "–", Type.mono(14, 600))
            }
        }
    }
    for (one in here.news) Fresh(one, does, ways)
    does.problem?.let { Note(it, Ink.amberInk) }
    val round = here.round
    // The station's times are compared with its own clock, and only the time since then with the phone's.
    val since = here.lookedAt?.let { Duration.between(it, here.now) + Duration.between(readAt, now).coerceAtLeast(Duration.ZERO) }
    val by = if (here.every_seconds > 0) "looks by itself every ${span(here.every_seconds)}" else "does not look by itself"
    Rule()
    if (round?.goesOn == true) {
        Words(if (round.state == "waiting") "The radio is in use, and the rest follows when it is free." else round.doing?.let { "Looking: $it" } ?: "Looking", Type.text(14, 600))
        Bar(if (round.total == 0) 0f else round.done.toFloat() / round.total, Ink.lime, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Words("${round.done} of ${round.total} looks done" + if (round.seconds_left > 0) ", about ${span(round.seconds_left)} left" else "", Type.text(13, color = Ink.soft), Modifier.weight(1f))
            if (does.rights.refresh) Small("Stop looking", enabled = !does.asking) { refresh(false) }
        }
    } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (does.rights.refresh) Small("Refresh", Kind.MAIN, Icons.search, enabled = !does.asking) { refresh(true) }
        Words(if (since == null) "The station has not looked yet, and $by" else "Looked ${ago(since)}, $by", Type.text(13, color = Ink.dim), Modifier.weight(1f))
    }
}

@Composable
private fun Fresh(one: News, does: DeskShown, ways: Ways) = Line(one.title, one.why, left = {
    when (one.state) {
        "new" -> Pill("New", Ink.lime, Ink.limeInk)
        "busier" -> Pill("Busier", Ink.amberGround, Ink.amberInk)
        else -> Pill("Changed", Ink.amberGround, Ink.amberInk)
    }
}) {
    val hz = one.frequency_hz
    when {
        "watch" in one.actions && hz != null && does.rights.watch != null -> Small("Watch", icon = Icons.television) { ways.play(Broadcast(Medium.WATCH, hz, one.title)) }
        "listen" in one.actions && hz != null && does.rights.listen != null -> Small("Listen", icon = Icons.sound) { ways.play(Broadcast(Medium.LISTEN, hz, one.title)) }
        "show_map" in one.actions -> ways.map?.let { Small("Map", icon = Icons.place, label = "Show the map", press = it) }
    }
}

@Composable
fun DetectedCard(view: StationView, does: DeskShown, ways: Ways) = Card("", Ink.teal) {
    val newest = view.signals.maxOfOrNull { it.at }
    Label("DETECTED NOW", Ink.teal, newest?.let { "newest ${clock(it)}" } ?: "")
    Title("Strongest signals")
    if (view.look == null) return@Card Note("The station has not looked in the last 24 hours. That is not the same as nothing there.", Ink.soft)
    if (view.signals.isEmpty()) return@Card Note("The station looked, and nothing stood out.", Ink.soft)
    for (one in view.signals.take(3)) SignalLine(one, view, does, ways, withTime = false)
    Small("All ${view.signalsTotal} detected signals", press = ways.signals)
}

@Composable
fun SignalLine(one: Signal, view: StationView, does: DeskShown, ways: Ways, withTime: Boolean) = Line("${mhz(one.frequencyHz)} MHz", one.title) {
    Column(horizontalAlignment = Alignment.End) {
        Words(db(one.aboveNoiseDb), Type.mono(12.5))
        if (withTime) Words(clock(one.at), Type.text(12.5, color = Ink.dim))
    }
    broadcast(one, view.channels, does.rights)?.let { plays ->
        val watch = plays.medium == Medium.WATCH
        Small(if (watch) "Watch" else "Listen", icon = if (watch) Icons.television else Icons.sound, label = "${if (watch) "Watch" else "Listen to"} ${plays.title}") { ways.play(plays) }
    }
}

@Composable
fun HowCard(items: List<Item>) = Card("HOW THINGS ARE", Ink.amber) {
    for (one in items) Line(one.title, one.detail.takeIf { one.state != "good" }.orEmpty()) {
        when (one.state) {
            "good" -> Pill("Good", Ink.limeGround, Ink.lime)
            "attention" -> Pill("Look here", Ink.amberGround, Ink.amberInk)
            else -> Pill("Not known")
        }
    }
}
