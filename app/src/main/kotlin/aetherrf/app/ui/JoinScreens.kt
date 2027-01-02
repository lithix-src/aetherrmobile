package aetherrf.app.ui

import aetherrf.app.AppModel
import aetherrf.app.Shown
import aetherrf.app.Stage
import aetherrf.core.JoinLink
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_SCAN
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.CAMERA
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.Settings
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

fun allowed(context: Context, permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

/** The buttons are below what scrolls, so that they are always in sight. */
@Composable
private fun Step(number: Int, title: String, dot: Color, state: String, buttons: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(dot, state)
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Words("JOIN / STEP $number OF 3", Type.mono(11, color = Ink.dim))
            Title(title, Type.head(26))
            content()
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), content = buttons)
    }

/** The camera is a parameter, because tests have none. */
@Composable
fun ScanScreen(problem: String?, scanned: (String) -> Unit, camera: @Composable (Modifier, (String) -> Unit) -> Unit = { m, found -> Scanner(m, found) }) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(allowed(context, CAMERA)) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { allowed = it; refused = !it }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = allowed(context, CAMERA) }
    Step(1, "Scan the code of your station", Ink.dim, "Not connected", buttons = {
        Button("Paste the link instead") { scanned(takeLink(context)) }
    }) {
        Words("On the station’s page, open Map, Sources, Add a device, and point the phone at the code. No such button there? Then run task phone:link on the station’s computer.", Type.text(15, color = Ink.soft))
        problem?.let { Problem(it) }
        Box(Modifier.fillMaxWidth().heightIn(min = 360.dp).clip(RoundedCornerShape(16.dp)).background(Ink.raised), Alignment.Center) {
            if (allowed) camera(Modifier.fillMaxWidth().heightIn(min = 360.dp, max = 460.dp), scanned)
            else Column(Modifier.padding(24.dp), Arrangement.spacedBy(14.dp)) {
                Words(
                    if (refused) "The camera is not allowed. You can allow it in Android’s settings, or paste the link." else "The camera is used only on this screen, to read the code. No picture is kept.",
                    Type.text(14, color = Ink.soft),
                )
                if (refused) Button("Open the settings") { openSettings(context) } else Button("Use the camera", Kind.MAIN) { ask.launch(CAMERA) }
            }
        }
    }
}

/** Reads a link from the clipboard, and removes it from there, because it is a login. Any other text stays. */
private fun takeLink(context: Context): String {
    val board = context.getSystemService(ClipboardManager::class.java)
    val text = board.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    if (JoinLink.hasLogin(text)) board.clearPrimaryClip()
    return text
}

fun openSettings(context: Context) = context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

@Composable
fun Problem(text: String) {
    val shape = RoundedCornerShape(12.dp)
    Words(text, Type.text(14, color = Ink.amberInk), Modifier.fillMaxWidth().clip(shape).background(Ink.amberGround).border(1.dp, Ink.amberLine, shape).padding(14.dp))
}

@Composable
fun ConfirmScreen(stage: Stage.Confirm, again: () -> Unit, join: (String) -> Unit, cancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(AppModel.USUAL_NAME) }
    val (dot, state) = when { stage.ready -> Ink.near to "Found"; stage.over -> Ink.amber to "Code over"; stage.problem != null -> Ink.amber to "No way in"; else -> Ink.dim to "Asking" }
    Step(2, "Join this station?", dot, state, buttons = {
        if (stage.ready) Button(if (stage.busy) "Joining" else "Join", Kind.MAIN, !stage.busy) { join(name) }
        else if (stage.over) Button("Scan a new code", Kind.MAIN, press = cancel)
        else if (stage.problem != null) Button("Try again", Kind.MAIN, press = again)
        if (!stage.over) Button("Cancel", enabled = !stage.busy, press = cancel)
    }) {
        stage.problem?.let { Problem(it) }
        Card(if (stage.ready) "FOUND" else "THE CODE SAYS", Ink.near) {
            Words(stage.host, Type.head(19))
            if (stage.ready) Pill(if (stage.ownCertificate) "Encrypted, certificate as in the code" else "Encrypted, certificate checked", Ink.limeGround, Ink.lime)
            if (stage.over) return@Card
            Words("Call this phone", Type.text(13.5, color = Ink.soft))
            BasicTextField(
                name, { name = it.take(AppModel.LONGEST_NAME) }, Modifier.fillMaxWidth().semantics { contentDescription = "Call this phone" },
                enabled = !stage.busy, textStyle = Type.text(15), singleLine = true, cursorBrush = SolidColor(Ink.lime),
                decorationBox = { field ->
                    val shape = RoundedCornerShape(6.dp)
                    Box(Modifier.background(Ink.ground, shape).border(1.dp, Ink.line2, shape).heightIn(min = 46.dp).padding(horizontal = 12.dp), Alignment.CenterStart) { field() }
                },
            )
        }
        if (stage.over) return@Step
        if (stage.once) Card("WHAT THIS PHONE MAY DO", Ink.lime) {
            May(true, "What was chosen at the station", "Report only, or also view, or also control. You see it in the next step")
            May(false, "Never what only an owner may", "No setting, no schedule, no other login")
            Note("The code works once, for 15 minutes. After that the phone uses a secret of its own.")
        } else Card("WHAT THIS PHONE MAY DO", Ink.lime) {
            May(true, "Read what the station receives", "And see the places that sources reported")
            May(true, "Report what this phone measures", "Counts and strengths")
            May(true, "Use the station’s radio", "Refresh, listen and watch, when you press a button")
            May(true, "Ask the station’s agent", "If the station has a model")
            May(false, "Not change a setting, schedule or login", "The code could. The app gives that right back")
        }
        if (!stage.once) Note("The code is an owner’s login. The app uses it once to make a smaller login for this phone, and then ends it. If the station has no recipe for listening or television yet, it adds one, as the station’s own page does.")
    }
}

@Composable
private fun May(yes: Boolean, title: String, below: String) = Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp)) {
    Box(Modifier.size(28.dp).background(if (yes) Ink.limeGround else Ink.raised, RoundedCornerShape(6.dp)), Alignment.Center) {
        Icon(if (yes) Icons.yes else Icons.no, if (yes) Ink.lime else Ink.dim, 16)
    }
    Column { Words(title, Type.text(14, 600)); Note(below, Ink.soft) }
}

@Composable
fun AllowScreen(shown: Shown, endOwner: () -> Unit, answered: (Boolean) -> Unit) {
    val (dot, state) = reach(shown)
    if (!shown.reports) return Step(3, "This phone has joined", dot, state, buttons = { Button("Go on", Kind.MAIN) { answered(false) } }) {
        Words("It may ${may(shown.scopes)}. This login does not report, so the phone reads no sensor.", Type.text(15, color = Ink.soft))
    }
    Step(3, "Android will ask you", dot, state, buttons = {
        Button("Take part", Kind.MAIN) { answered(true) }
        Button(if (shown.reads) "Only look, do not take part" else "Not now") { answered(false) }
    }) {
        shown.ownerStays?.let { OwnerStays(it, shown.ownerHere, shown.said, endOwner) }
        Note("The station gave this phone a login. It may ${may(shown.scopes)}.", Ink.soft)
        Words("You can say no. The app then says “could not look”, and never “nothing found”.", Type.text(15, color = Ink.soft))
        Card("YOUR CHOICE", Ink.lime) {
            Choice(Icons.place, "Exact location", "Android shows cell towers and Wi-Fi only with it. Reports have only a square of about 1 km.", "Allow the location", ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
            Rule()
            Choice(Icons.bluetooth, "Nearby devices", "To count Bluetooth devices. No names, no addresses.", "Allow nearby devices", BLUETOOTH_SCAN)
            if (ASKS_FOR_NOTICES) Rule()
            AllowNotice()
        }
        Note("Nothing is measured before you press “Take part”. After that it goes on with the screen off and shows a notification, until you turn it off here or there.")
    }
}

private val ASKS_FOR_NOTICES = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Older versions of Android show notifications without asking. */
@Composable
fun ColumnScope.AllowNotice() {
    if (ASKS_FOR_NOTICES) Choice(Icons.now, "Notification", "Says that this phone takes part, when it stopped, and what your station asks. It goes on without one, but you would not see it.", "Allow the notification", POST_NOTIFICATIONS)
}

@Composable
private fun ColumnScope.Choice(icon: ImageVector, title: String, below: String, allow: String, vararg permissions: String) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(allowed(context, permissions[0])) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { allowed = it[permissions[0]] == true; refused = !allowed }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = allowed(context, permissions[0]) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, if (allowed) Ink.lime else Ink.soft, 22)
        Column(Modifier.weight(1f)) { Words(title, Type.text(14, 600)); Note(below, Ink.soft) }
        if (allowed) Pill("Allowed", Ink.limeGround, Ink.lime)
    }
    if (!allowed && !refused) Button(allow) { ask.launch(arrayOf(*permissions)) }
    if (!allowed && refused) Button("Open the settings") { openSettings(context) }
}

/** The owner's login of the code could not be ended, and whoever has the code still controls the station. */
@Composable
fun OwnerStays(name: String, here: Boolean, said: String?, endOwner: () -> Unit) = Card("STILL VALID", Ink.amber) {
    Title("The code is still an owner’s login")
    Note("This phone has its own login now, but the station did not end the one of the code. ${if (here) "Try again, or end" else "The app does not have it any more, so end"} “$name” on the station’s page, under Settings, Access & agents.", Ink.soft)
    said?.let { Note(it, Ink.amberInk) }
    Button(if (here) "End it now" else "I ended it there", Kind.MAIN, press = endOwner)
}

/** The station ends the login of this phone. If it does not, the person decides. */
@Composable
fun LeavingScreen(shown: Shown, problem: String?, again: () -> Unit, forget: () -> Unit, stay: () -> Unit) =
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val (dot, state) = if (problem == null) Ink.dim to "Leaving" else Ink.amber to "Still joined"
        Top(dot, state)
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Title(if (problem == null) "Ending the login at the station" else "The station did not end the login", Type.head(26))
            problem?.let {
                Problem(it)
                Note("If you forget the station anyway, end “${shown.loginName}” on its page, under Settings, Access & agents. That also deletes what this phone reported.", Ink.soft)
            }
        }
        if (problem != null) Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
            Button("Try again", Kind.MAIN, press = again)
            Button("Forget the station anyway", Kind.DANGER, press = forget)
            Button("Stay connected", press = stay)
        }
    }
