package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Shown
import aetherrf.app.Stage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
            Stage.Home -> Home(shown, model, clock)
        }
    }
}

/** A screen that scrolls under the top bar. */
@Composable
fun Screen(shown: Shown, content: @Composable ColumnScope.() -> Unit) {
    val (dot, words) = reach(shown)
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(dot, words)
        Column(
            Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
            Arrangement.spacedBy(12.dp), content = content,
        )
    }
}

@Composable
private fun Home(shown: Shown, model: AppModel, clock: () -> Instant) {
    var phone by rememberSaveable { mutableStateOf(false) }
    // The times on the screen grow old by themselves.
    val now by produceState(clock()) { while (true) { delay(1_000); value = clock() } }
    BackHandler(phone) { phone = false }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { if (phone) PhoneScreen(shown, model) else NowScreen(shown, now, model) }
        Row(Modifier.fillMaxWidth().background(Ink.frame2).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
            for ((it, icon, name) in listOf(Triple(false, Icons.now, "Now"), Triple(true, Icons.phone, "Phone"))) {
                val here = phone == it
                val ink = if (here) Ink.limeInk else Ink.soft
                Column(
                    Modifier.weight(1f).height(52.dp).clip(CircleShape).background(if (here) Ink.lime else Ink.frame2).selectable(here, role = Role.Tab) { phone = it },
                    Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(icon, ink)
                    Words(name, Type.text(12, if (here) 600 else 500, ink))
                }
            }
        }
    }
}
