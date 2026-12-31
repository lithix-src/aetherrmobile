package aetherrf.app.ui

import aetherrf.app.AetherApp
import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.Broadcast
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.Instant

/** Everything that can be chosen: one kind at a time, as a grid of numbers, with a field for what is in no list. */
@Composable
fun Broadcasts(shown: Shown, view: StationView, does: DeskShown, air: OnAir?, desk: Desk, now: Instant) {
    does.problem?.let { Problem(it) }
    ChooseCard(view, does, air, desk, now)
    if (does.known && does.rights.watch == null) Note("Watching needs a station with a HackRF, and a recipe for television that this login may use.")
    Note("Playing uses the station’s radio, so the station’s other scans wait. It ends when you leave the app. Only public broadcasts can be played.")
    NearCard(shown, view, desk, now)
    Note("Android does not let apps like this one use a phone’s own FM or television receiver.")
}

/** What plays, or is about to. It stays on top of the list, and keeps its height, so that nothing jumps while it starts. low: the screen is on its side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AirPlayer(air: OnAir, does: DeskShown, desk: Desk, low: Boolean = false) = Column(Modifier.fillMaxWidth().background(Ink.card), horizontalAlignment = Alignment.CenterHorizontally) {
    val said = air.status
    val watch = air.broadcast.medium == Medium.WATCH
    val typing = WindowInsets.isImeVisible // The keyboard needs the room of the picture. The sound goes on.
    if (watch && !typing) Picture(air, if (low) Modifier.height(LOW.dp).aspectRatio(16f / 9, matchHeightConstraintsFirst = true) else Modifier.widthIn(max = 640.dp).fillMaxWidth().aspectRatio(16f / 9))
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (watch) OneLine(air.broadcast.title, Type.head(18), Modifier.weight(1f))
            else Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                Words(exact(air.broadcast.frequencyHz), Type.head(28))
                Words(" MHz", Type.head(14, 500, Ink.soft), Modifier.padding(bottom = 4.dp))
            }
            Heard(air.phase, said, watch)
        }
        if (typing) return@Column
        if (!watch) air.problem?.let { Note(it, Ink.amberInk) } ?: Sent(air)
        if (air.phase == Phase.ENDED) return@Column Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Small("Try again", Kind.MAIN) { desk.listen(air.broadcast) }
            Small("Close") { desk.tuner.stop() }
        }
        if (watch) {
            air.problem?.let { Note(it, Ink.amberInk) }
            if (said?.television?.too_slow == true) Note("The station’s computer is too slow for this channel, so parts are missing.", Ink.amberInk)
            Programs(said, air.broadcast, desk)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Ink.lime).clickable(role = Role.Button) { desk.tuner.pause(!air.paused) }.semantics { contentDescription = if (air.paused) "Play" else "Pause" },
                Alignment.Center,
            ) { Icon(if (air.paused) Icons.play else Icons.pause, Ink.limeInk, 22) }
            Volume(does.volume, desk::volume, Modifier.weight(1f))
            val records = said?.recording == true
            Small("Record", on = records, enabled = air.phase == Phase.PLAYING, label = if (records) "End recording" else "Record") { desk.tuner.record(!records) }
            Small("Stop", Kind.DANGER) { desk.tuner.stop() }
        }
        if (said?.recording == true) Note("Recording, ${said.recorded_seconds.toInt()} s. It is kept at the station when you stop.", Ink.lime)
        else if (said != null && said.recorded_seconds > 0) Note((if (said.record_limit_reached) "The station’s limit is reached. " else "") + "${said.recorded_seconds.toInt()} s are recorded. They are kept at the station when you stop.", Ink.soft)
    }
}

private const val LOW = 150

/** What a radio station says about itself, on one line that is there from the start. */
@Composable
private fun Sent(air: OnAir) {
    val text = air.status?.station_text
    val plays = text?.texts?.lastOrNull()?.let { one -> one.title?.let { title -> listOfNotNull(title, one.artist).joinToString(", by ") } ?: one.text }
    val words = listOfNotNull(text?.name, plays).joinToString(": ")
    OneLine(words.ifEmpty { if (air.phase == Phase.WAITING) "It starts as soon as the radio is free" else "The station sends no text" }, Type.text(13, color = Ink.soft))
}

@Composable
fun OneLine(text: String, style: TextStyle, modifier: Modifier = Modifier) = BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = 1)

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

/** Why there is no picture yet, or none at all. It stands where the picture will be. */
private fun instead(air: OnAir): String? = when {
    air.phase == Phase.ENDED -> air.problem ?: "Ended"
    air.phase == Phase.WAITING -> "Waiting for the station’s radio"
    air.paused -> "Paused"
    air.status?.television == null -> "Tuning to ${air.broadcast.title}"
    else -> when (air.status?.television?.no_picture) {
        null -> null
        "no_station" -> "Nothing arrives here that the station can read. That is not “no television”."
        "not_readable" -> "A station is there, too weak or with too many echoes to be read."
        "all_encrypted" -> "Every program of this channel is encrypted, and stays closed."
        "not_shown" -> "This program is encrypted, or not there any more."
        else -> "It is read, and the picture is about to start."
    }
}

/** The programs of a channel, on one row that scrolls to the side. */
@Composable
private fun Programs(said: LiveLine?, now: Broadcast, desk: Desk) {
    val programs = said?.television?.programs.orEmpty()
    if (programs.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        for (one in programs) {
            val name = listOfNotNull(one.channel, one.name).joinToString(" ").ifEmpty { "Program ${one.number}" }
            if (one.encrypted) Pill("$name, encrypted") else Small(name, on = one.shown) { if (!one.shown) desk.listen(now.copy(program = one.number)) }
        }
    }
}

/** The picture. The screen stays on while it plays. */
@Composable
private fun Picture(air: OnAir, size: Modifier) = Box(size.background(Color.Black), Alignment.Center) {
    val player = (LocalContext.current.applicationContext as? AetherApp)?.player
    var problem: String? = null
    if (player != null) {
        problem = player.problem.collectAsState().value
        AndroidView({ SurfaceView(it).apply { keepScreenOn = true } }, Modifier.matchParentSize().semantics { contentDescription = "Television, ${air.broadcast.title}" }, update = { player.show(it) })
        DisposableEffect(player) { onDispose { player.show(null) } }
    }
    (problem ?: instead(air))?.let { Words(it, Type.text(14, color = Ink.soft).copy(textAlign = TextAlign.Center), Modifier.background(Color.Black).padding(20.dp)) }
}

@Composable
private fun Volume(part: Float, set: (Float) -> Unit, modifier: Modifier) = Box(
    modifier.height(44.dp)
        .pointerInput(Unit) { detectTapGestures { set(it.x / size.width) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> set(change.position.x / size.width) } }
        .semantics { contentDescription = "Volume"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { set(it); true } },
    Alignment.Center,
) { Bar(part, Ink.lime, Modifier.fillMaxWidth()) }
