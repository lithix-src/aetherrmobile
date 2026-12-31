package aetherrf.app.ui

import aetherrf.app.AetherApp
import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.core.Broadcast
import aetherrf.core.ChannelKind
import aetherrf.core.LiveLine
import aetherrf.core.Medium
import aetherrf.core.OnAir
import aetherrf.core.Phase
import aetherrf.core.StationView
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** What is on the air on this phone, and the stations and channels that arrive. */
@Composable
fun Broadcasts(view: StationView, does: DeskShown, air: OnAir?, desk: Desk) {
    does.problem?.let { Problem(it) }
    if (air != null) AirCard(air, does, desk)
    if (does.rights.listen != null) for (type in listOf("fm_broadcast", "weather_radio"))
        view.channels.firstOrNull { it.type == type }?.let { Arrives(it, if (type == "fm_broadcast") "FM stations that arrive" else "Weather radio that arrives", "LISTEN", air, desk) }
    if (does.rights.watch != null) view.channels.firstOrNull { it.type == "tv_broadcast" }?.let { Arrives(it, "Television that arrives", "WATCH", air, desk) }
    if (does.known && does.rights.watch == null) Note("Watching needs a station with a HackRF, and a recipe for television that this login may use.")
    if (view.channels.isEmpty()) Note("This station does not list what arrives. Update it to choose here.", Ink.soft)
    Note("Only public broadcasts can be played. They use the station’s radio, not the one in this phone.")
}

@Composable
private fun Arrives(kind: ChannelKind, title: String, label: String, air: OnAir?, desk: Desk) = Card(label, Ink.lime) {
    Title(title)
    if (kind.channels.isEmpty()) return@Card Note(kind.summary, Ink.soft)
    Flow {
        for (one in kind.channels) {
            val what = broadcast(one, kind.type)
            val on = air != null && air.phase != Phase.ENDED && air.broadcast.frequencyHz == one.frequency_hz && air.broadcast.medium == what.medium
            Small(one.name ?: one.channel?.toString() ?: exact(one.frequency_hz), on = on, label = if (what.medium == Medium.WATCH) one.title else null) { desk.listen(what) }
        }
    }
}

@Composable
private fun AirCard(air: OnAir, does: DeskShown, desk: Desk) = Card("ON THE AIR", Ink.near) {
    val said = air.status
    val watch = air.broadcast.medium == Medium.WATCH
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (watch) Words(air.broadcast.title, Type.head(24), Modifier.weight(1f))
        else Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            Words(exact(air.broadcast.frequencyHz), Type.head(40))
            Words(" MHz", Type.head(17, 500, Ink.soft), Modifier.padding(bottom = 6.dp))
        }
        Heard(air.phase, said, watch)
    }
    air.problem?.let { Note(it, Ink.amberInk) }
    if (air.phase == Phase.ENDED) return@Card Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("Try again", Kind.MAIN) { desk.listen(air.broadcast) }
        Small("Close") { desk.tuner.stop() }
    }
    if (watch) Picture(air)
    said?.station_text?.let { text ->
        val name = text.name
        if (name != null || text.texts.isNotEmpty()) Column {
            Note("The station says", Ink.soft)
            name?.let { Words(it, Type.head(17)) }
            text.texts.lastOrNull()?.let { one -> Note(one.title?.let { title -> listOfNotNull(title, one.artist).joinToString(", by ") } ?: one.text, Ink.soft) }
        }
    }
    if (watch) Programs(said, air.broadcast, desk)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Ink.lime).clickable(role = Role.Button) { desk.tuner.pause(!air.paused) }.semantics { contentDescription = if (air.paused) "Play" else "Pause" },
            Alignment.Center,
        ) { Icon(if (air.paused) Icons.play else Icons.pause, Ink.limeInk, 24) }
        Icon(Icons.sound, Ink.soft)
        Volume(does.volume, desk::volume, Modifier.weight(1f))
        val records = said?.recording == true
        Small(if (records) "End recording" else "Record", on = records, enabled = air.phase == Phase.PLAYING) { desk.tuner.record(!records) }
    }
    if (said?.recording == true) Note("Recording, ${said.recorded_seconds.toInt()} s. It is kept at the station when you stop.", Ink.lime)
    else if (said != null && said.recorded_seconds > 0) Note((if (said.record_limit_reached) "The station’s limit is reached. " else "") + "${said.recorded_seconds.toInt()} s are recorded. They are kept at the station when you stop.", Ink.soft)
    Small("Stop", Kind.DANGER) { desk.tuner.stop() }
    Note("While you ${if (watch) "watch" else "listen"}, the station’s other scans wait. It ends when you leave the app.")
}

@Composable
private fun Heard(phase: Phase, said: LiveLine?, watch: Boolean) {
    val received = if (watch) said?.television?.received else said?.station_heard
    when {
        phase == Phase.ENDED -> Pill("Ended")
        phase == Phase.WAITING -> Pill("Waiting for the radio", Ink.amberGround, Ink.amberInk)
        received == null -> Pill("Tuning")
        watch -> if (received) Pill("Received", Ink.limeGround, Ink.lime) else Pill("No picture", Ink.amberGround, Ink.amberInk)
        received -> Pill(if (said?.stereo_pilot == true) "Heard, in stereo" else "Heard", Ink.limeGround, Ink.lime)
        else -> Pill("Probably only static", Ink.amberGround, Ink.amberInk)
    }
}

@Composable
private fun Programs(said: LiveLine?, now: Broadcast, desk: Desk) {
    val television = said?.television ?: return
    television.no_picture?.let {
        Note(when (it) {
            "no_station" -> "Nothing arrives here that the station can read. That is not “no television”."
            "not_readable" -> "A station is there, too weak or with too many echoes to be read."
            "all_encrypted" -> "Every program of this channel is encrypted, and stays closed."
            "not_shown" -> "This program is encrypted, or not there any more."
            else -> "It is read, and the picture is about to start."
        }, Ink.soft)
    }
    if (television.too_slow) Note("The station’s computer is too slow for this channel, so parts are missing.", Ink.amberInk)
    if (television.programs.isNotEmpty()) Flow {
        for (one in television.programs) {
            val name = listOfNotNull(one.channel, one.name).joinToString(" ").ifEmpty { "Program ${one.number}" }
            if (one.encrypted) Pill("$name, encrypted") else Small(name, on = one.shown) { if (!one.shown) desk.listen(now.copy(program = one.number)) }
        }
    }
}

/** The picture. The screen stays on while it plays. */
@Composable
private fun Picture(air: OnAir) {
    val player = (LocalContext.current.applicationContext as? AetherApp)?.player ?: return
    val problem by player.problem.collectAsState()
    AndroidView({ SurfaceView(it).apply { keepScreenOn = true } }, Modifier.fillMaxWidth().aspectRatio(16f / 9).background(Color.Black).semantics { contentDescription = "Television, ${air.broadcast.title}" }, update = { player.show(it) })
    DisposableEffect(player) { onDispose { player.show(null) } }
    problem?.let { Note(it, Ink.amberInk) }
}

@Composable
private fun Volume(part: Float, set: (Float) -> Unit, modifier: Modifier) = Box(
    modifier.height(44.dp)
        .pointerInput(Unit) { detectTapGestures { set(it.x / size.width) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> set(change.position.x / size.width) } }
        .semantics { contentDescription = "Volume"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { set(it); true } },
    Alignment.Center,
) { Bar(part, Ink.lime, Modifier.fillMaxWidth()) }
