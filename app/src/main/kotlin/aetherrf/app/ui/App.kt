package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Shown
import aetherrf.app.Stage
import androidx.activity.compose.BackHandler
import aetherrf.core.Broadcast
import aetherrf.core.Medium
import aetherrf.core.OnAir
import aetherrf.core.Phase
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant

/** The whole app. It only shows what the model says, and passes on what is pressed. */
@Composable
fun App(shown: Shown, model: AppModel, clock: () -> Instant = Instant::now) {
    Box(Modifier.fillMaxSize().background(Ink.ground)) {
        when (val stage = shown.stage) {
            is Stage.Scan -> ScanScreen(stage.problem, model::scanned)
            is Stage.Confirm -> {
                BackHandler(!stage.busy, model::cancelJoining)
                ConfirmScreen(stage, model::check, model::join, model::cancelJoining)
            }
            Stage.Allow -> AllowScreen(shown, model::endOwner, model::answered)
            is Stage.Leaving -> LeavingScreen(shown, stage.problem, model::disconnect, { model.forget() }, model::stay)
            Stage.Home -> Home(shown, model, clock)
        }
    }
}

/** A screen that scrolls under the top bar. What is in pinned stays where it is, above everything that scrolls. */
@Composable
fun Screen(shown: Shown, scroll: ScrollState = rememberScrollState(), pinned: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val (dot, words) = reach(shown)
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(dot, words)
        pinned?.invoke()
        Column(
            Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(scroll).padding(14.dp),
            Arrangement.spacedBy(12.dp), content = content,
        )
    }
}

enum class Tab(val title: String, val icon: ImageVector) { NOW("Now", Icons.now), SIGNALS("Signals", Icons.list), MAP("Map", Icons.place), ASK("Ask", Icons.chat), PHONE("Phone", Icons.phone) }

/** Where someone goes with a press on another screen. map is null if this login may see no places. */
class Ways(val signals: () -> Unit, val map: (() -> Unit)?, val play: (Broadcast) -> Unit)

@Composable
private fun Home(shown: Shown, model: AppModel, clock: () -> Instant) {
    var tab by rememberSaveable { mutableStateOf(Tab.NOW) }
    var plays by rememberSaveable { mutableStateOf(false) } // Which half of Signals is open.
    // The times on the screen grow old by themselves.
    val now by produceState(clock()) { while (true) { delay(1_000); value = clock() } }
    val desk = model.desk.collectAsState().value ?: return
    val does by desk.state.collectAsState()
    val air by desk.tuner.state.collectAsState()
    val ways = Ways({ tab = Tab.SIGNALS; plays = false }, { tab = Tab.MAP }.takeIf { shown.seesPlaces }, { desk.listen(it); tab = Tab.SIGNALS; plays = true })
    BackHandler(tab != Tab.NOW) { tab = Tab.NOW }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.NOW -> NowScreen(shown, does, now, model, ways)
                Tab.SIGNALS -> SignalsScreen(shown, does, air, desk, now, plays, { plays = it }, ways)
                Tab.MAP -> MapScreen(shown, does, desk, now, model.whereabouts)
                Tab.ASK -> AskScreen(shown, does, desk)
                Tab.PHONE -> PhoneScreen(shown, does, now, model)
            }
        }
        air?.takeIf { tab != Tab.SIGNALS || !plays }?.let { Playing(it, { tab = Tab.SIGNALS; plays = true }, desk.tuner::stop) }
        shown.search?.let { LookedFor(it, model::hush, model::endSearch) }
        Asked(shown.asks, { tab = Tab.valueOf(it.name) }, model::answer)
        val tabs = Tab.entries.filter {
            when (it) {
                Tab.NOW, Tab.PHONE -> true
                Tab.SIGNALS -> shown.reads
                Tab.MAP -> shown.seesPlaces
                Tab.ASK -> does.rights.mayAsk || does.rights.ask
            }
        }
        Row(Modifier.fillMaxWidth().background(Ink.frame2).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
            for (it in tabs) {
                val here = tab == it
                val ink = if (here) Ink.limeInk else Ink.soft
                Column(
                    Modifier.weight(1f).height(52.dp).clip(CircleShape).background(if (here) Ink.lime else Ink.frame2).selectable(here, role = Role.Tab) { tab = it },
                    Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(it.icon, ink)
                    Words(it.title, Type.text(12, if (here) 600 else 500, ink))
                }
            }
        }
    }
}

/** What plays stays in reach on every screen. */
@Composable
private fun Playing(air: OnAir, open: () -> Unit, stop: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(Ink.limeGround).clickable(role = Role.Button, onClick = open).padding(horizontal = 14.dp, vertical = 6.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(if (air.broadcast.medium == Medium.WATCH) Icons.television else Icons.sound, Ink.lime)
    Column(Modifier.weight(1f)) {
        Words(air.broadcast.title, Type.text(14, 600))
        Note(when (air.phase) { Phase.WAITING -> "Waiting for the station’s radio"; Phase.PLAYING -> if (air.paused) "Paused" else "On the air"; Phase.ENDED -> "Ended" }, Ink.soft)
    }
    Small(if (air.phase == Phase.ENDED) "Close" else "Stop", Kind.DANGER, press = stop)
}
