package aetherrf.app.ui

import aetherrf.app.Desk
import aetherrf.app.DeskShown
import aetherrf.app.Shown
import aetherrf.core.Asked
import aetherrf.core.Talk
import aetherrf.core.Turn
import aetherrf.core.Voice
import android.Manifest.permission.RECORD_AUDIO
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant

/** A discussion with the model of the station's owner. What it says is always marked as no evidence. */
@Composable
fun AskScreen(shown: Shown, does: DeskShown, desk: Desk) = Screen(shown) {
    val now by desk.asker.state.collectAsState()
    var scan by rememberSaveable { mutableStateOf(false) }
    val agent = does.rights.agent.ifEmpty { "the agent" }
    does.problem?.let { Problem(it) }
    Card("YOUR AGENT", Ink.lime) {
        Title("Ask $agent")
        if (!does.rights.ask) return@Card Note("The station has no model to ask. Its owner adds one there, under Models.", Ink.soft)
        now.talk?.let { talk -> talk.turns.forEachIndexed { i, one -> OneTurn(one, talk, last = i == talk.turns.lastIndex, desk) } }
        now.asking?.let { Question(it) }
        if (now.busy && now.talk?.state != "answering" && now.voice != Voice.WRITING) Note("Asking the station", Ink.soft)
        now.problem?.let { Note(it, Ink.amberInk) }
        if (!now.busy && now.voice == Voice.IDLE) {
            val play = shown.station?.channels?.firstOrNull { it.type == "fm_broadcast" }?.channels?.firstOrNull()?.takeIf { does.rights.listen != null }
            Flow { for (one in listOfNotNull("What is on the air right now?", "What is new since this morning?", play?.let { "Play ${exact(it.frequency_hz)} MHz" })) Small(one) { desk.asker.ask(one, scan) } }
        }
        Write(now, scan, desk)
        if (does.voice) Talk(now, scan, desk)
        if (now.talk != null) Small("Begin a new discussion") { desk.asker.anew() }
        if (does.rights.scan) SwitchRow(Icons.search, "Let it start scans itself", "Up to a few for each question. Otherwise what needs the radio waits for your press", scan) { scan = it }
    }
    Note("The model runs where the station’s owner put it, and gets only what this phone’s login may read. A model can be wrong. What the station recorded is the evidence.")
}

@Composable
private fun Question(text: String) = Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
    Words(text, Type.text(14), Modifier.widthIn(max = 270.dp).background(Ink.frame, RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)).padding(horizontal = 13.dp, vertical = 10.dp))
}

@Composable
private fun OneTurn(turn: Turn, talk: Talk, last: Boolean, desk: Desk) {
    Question(turn.question)
    Column(Modifier.fillMaxWidth().drawBehind { drawRect(Ink.purple, size = Size(2.dp.toPx(), size.height)) }.padding(start = 12.dp), Arrangement.spacedBy(8.dp)) {
        Label("WRITTEN BY A MODEL, NO EVIDENCE", Ink.purpleInk)
        if (turn.parts.isNotEmpty()) BasicText(buildAnnotatedString {
            for (part in turn.parts) when (part.kind) {
                "source" -> withStyle(SpanStyle(Ink.near)) { append(part.text) }
                "unknown_source" -> Unit
                "not_found" -> withStyle(SpanStyle(Ink.amberInk)) { append(part.text) }
                else -> append(part.text)
            }
        }, style = Type.text(14))
        if (turn.parts.any { it.kind == "not_found" }) Note("What is colored like this is in none of its sources.", Ink.amberInk)
        when (turn.state) {
            "answering" -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Words(turn.doing ?: "Thinking", Type.text(13, color = Ink.soft), Modifier.weight(1f))
                if (last) Small("Stop", label = "Stop the answer") { desk.asker.stop() }
            }
            "stopped" -> Note("Stopped.")
            "failed" -> Note(listOfNotNull(turn.detail, turn.advice).joinToString(" ").ifEmpty { "The model gave no answer." }, Ink.amberInk)
        }
        if (turn.cut) Note("The answer reached its limit, and ends too early.")
        val used = turn.parts.mapNotNull { it.source }.distinct()
        val sources = talk.sources.filter { it.number in used }
        if (sources.isNotEmpty()) Flow { for (one in sources) Pill("${one.number} ${one.title}, ${clock(Instant.parse(one.at))}") }
        for (one in turn.scans) Note("Scan: ${one.title}, ${one.state}", Ink.soft)
        for (one in turn.proposals) Note("It suggests a scan: ${one.title}. ${one.why} Start it on the station’s page.", Ink.soft)
        // With starts, the app has done it already.
        turn.action?.takeIf { !it.starts && turn.state == "answered" }?.let { one -> Small(one.title, Kind.MAIN, if (one.player == "video") Icons.television else if (one.player == "audio") Icons.sound else null) { desk.carryOut(one) } }
    }
}

@Composable
private fun Write(now: Asked, scan: Boolean, desk: Desk) {
    var text by rememberSaveable { mutableStateOf("") }
    val may = !now.busy && now.voice == Voice.IDLE
    fun send() { if (may && text.isNotBlank()) { desk.asker.ask(text, scan); text = "" } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(
            text, { text = it.take(2_000) }, Modifier.weight(1f).semantics { contentDescription = "Your question" }, textStyle = Type.text(15), maxLines = 5, cursorBrush = SolidColor(Ink.lime),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
            decorationBox = { field ->
                val shape = RoundedCornerShape(8.dp)
                Box(Modifier.background(Ink.ground, shape).border(1.dp, Ink.line2, shape).heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 10.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) Words("Ask what is on the air", Type.text(15, color = Ink.dim))
                    field()
                }
            },
        )
        Small("Ask", Kind.MAIN, enabled = may && text.isNotBlank(), label = "Ask the question") { send() }
    }
}

@Composable
private fun Talk(now: Asked, scan: Boolean, desk: Desk) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { refused = !it; if (it) desk.asker.talk() }
    when (now.voice) {
        Voice.IDLE -> {
            if (refused) { Note("The microphone is not allowed, so you can only type.", Ink.soft); Button("Open the settings") { openSettings(context) } }
            else Button("Talk", icon = Icons.microphone, enabled = !now.busy) { ask.launch(RECORD_AUDIO) }
        }
        Voice.LISTENING -> {
            LaunchedEffect(Unit) { delay(LONGEST_MS); desk.asker.said(scan) }
            Words("The microphone is open. Say your question.", Type.text(14, 600, Ink.lime))
            Button("Done", Kind.MAIN) { desk.asker.said(scan) }
            Button("Cancel") { desk.asker.quiet() }
        }
        Voice.WRITING -> { Note("The station turns it into words", Ink.soft); Button("Cancel") { desk.asker.quiet() } }
        Voice.SPEAKING -> Button("Stop speaking") { desk.asker.quiet() }
    }
    if (now.voice == Voice.IDLE) Note("The sound goes only to your own station, after you press “Done”, and is not kept. The words stay in the discussion.")
}

private const val LONGEST_MS = 29_000L
