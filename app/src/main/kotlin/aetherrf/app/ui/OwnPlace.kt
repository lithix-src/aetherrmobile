package aetherrf.app.ui

import aetherrf.core.Own
import aetherrf.core.StationPlace
import aetherrf.core.Way
import aetherrf.core.Whereabouts
import aetherrf.core.WhyNot
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.ceil

private val OLD: Duration = Duration.ofMinutes(2)
fun Own.At.old(now: Instant) = Duration.between(fix.at, now) >= OLD

/** Asks where the phone is while the map is on the screen, and not a moment longer. null if nobody wants to know. */
@Composable
fun ownPlace(wanted: Boolean, whereabouts: Whereabouts): Own? {
    var own by remember { mutableStateOf<Own?>(null) }
    LifecycleStartEffect(wanted) {
        if (wanted) whereabouts.start()
        onStopOrDispose { whereabouts.stop() }
    }
    LaunchedEffect(wanted) {
        own = null
        while (wanted) { own = whereabouts.now(); delay(1_000) }
    }
    return own
}

/** Before Android 13 only this keeps the exact place out of the list of recent apps. It also prevents screenshots of the map. */
@Composable
fun Unpictured(on: Boolean) {
    val window = LocalActivity.current?.window
    if (on && window != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Where this phone is, and where the station is from there. station is null while it is asked. */
@Composable
fun WhereYouAre(own: Own?, wanted: Boolean, station: StationPlace?, now: Instant, findable: Boolean = false, want: () -> Unit) = Card("WHERE YOU ARE", Ink.lime) {
    when (own) {
        is Own.At -> Line("You", if (own.old(now)) "It was here ${ago(Duration.between(own.fix.at, now))}. Android has said nothing newer" else "Known to about ${far(own.fix.accuracyM)}")
        is Own.Not -> CouldNot(own.why, words = if (own.why == WhyNot.LOCATION_OFF) "Location is turned off on this phone, so the map cannot show where you are." else "The app may not know where this phone is, so the map cannot show it.")
        else -> if (wanted) Note("Android has not said yet where the phone is. Near a window or outside it is quicker.", Ink.soft)
            else { Note("This phone does not take part, so nothing asks where it is.", Ink.soft); Button("Show where I am", icon = Icons.place, press = want) }
    }
    if (station != null) Line("The station", toStation(own as? Own.At, station))
    Note("${if (findable) "The map sends your exact place nowhere. It leaves this phone only to find it, as you allowed." else "Your exact place is only on this screen. It never leaves this phone."} Reports have only a square of about 1 km.")
}

private fun toStation(own: Own.At?, station: StationPlace): String = when (station) {
    StationPlace.NotSaid -> "It does not say where it is itself"
    StationPlace.Unknown -> "Nobody has told the station where it is, or it was moved since"
    is StationPlace.At -> if (own == null) "On the map. How far it is needs the place of this phone" else Way.between(own.fix, station).let { way ->
        way.direction?.let { "About ${far(way.metres)} to the $it of you, in a straight line" } ?: "Less than ${within(way.atMost)} away. That is too near for a direction"
    }
}

/** 12 m, 340 m, 2.3 km, 21 km. */
fun far(metres: Double): String = when {
    metres < 99.5 -> "${Math.round(metres)} m"
    metres < 995 -> "${Math.round(metres / 10) * 10} m"
    metres < 9_950 -> String.format(Locale.ROOT, "%.1f", metres / 1_000).removeSuffix(".0") + " km"
    else -> String.format(Locale.ROOT, "%,d km", Math.round(metres / 1_000))
}

/** The same, never less than it is: 1046 m are within 1.1 km. */
fun within(metres: Double): String { val step = when { metres < 995 -> 10; metres < 9_950 -> 100; else -> 1_000 }; return far(ceil(metres / step) * step) }

/** A point in a circle that says how far off it may be. An old one is pale. */
fun DrawScope.me(at: Offset, unsure: Float, old: Boolean) {
    val u = 1.dp.toPx()
    val strength = if (old) .5f else 1f
    if (unsure > 9 * u) {
        drawCircle(Ink.lime.copy(alpha = .14f * strength), unsure, at)
        drawCircle(Ink.lime.copy(alpha = .6f * strength), unsure, at, style = Stroke(u))
    }
    drawCircle(Ink.ground, 9 * u, at)
    drawCircle(Ink.ink.copy(alpha = strength), 8 * u, at)
    drawCircle(Ink.lime.copy(alpha = strength).let { if (old) Ink.dim else it }, 5.5f * u, at)
}

/** The sign of AetherRF, as on top of every screen. */
fun DrawScope.station(at: Offset, unsure: Float) {
    val u = 1.dp.toPx()
    if (unsure > 13 * u) {
        drawCircle(Ink.amber.copy(alpha = .1f), unsure, at)
        drawCircle(Ink.amber.copy(alpha = .6f), unsure, at, style = Stroke(u))
    }
    drawCircle(Ink.ground, 13 * u, at)
    drawCircle(Ink.amber, 12 * u, at, style = Stroke(2 * u))
    val sign = Path().apply { moveTo(at.x - 6 * u, at.y + 5 * u); lineTo(at.x, at.y - 6 * u); lineTo(at.x + 6 * u, at.y + 5 * u); moveTo(at.x - 2.5f * u, at.y + 5 * u); lineTo(at.x, at.y); lineTo(at.x + 2.5f * u, at.y + 5 * u) }
    drawPath(sign, Ink.amberInk, style = Stroke(1.8f * u))
}
