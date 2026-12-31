package aetherrf.app.ui

import aetherrf.core.CellLook
import aetherrf.core.FieldLook
import aetherrf.core.Nearby
import aetherrf.core.NearbyLook
import aetherrf.core.PhoneState
import aetherrf.core.Sense
import aetherrf.core.WhyNot
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_SCAN
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Wi-Fi and Bluetooth, side by side. */
@Composable
fun NearbyCards(phone: PhoneState, off: Set<Sense>) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
    for (kind in Nearby.entries) NearbyCard(kind, phone.nearby[kind], kind.sense in off, (phone.cells as? CellLook.NotLooked)?.why, Modifier.weight(1f).fillMaxHeight())
}

@Composable
private fun NearbyCard(kind: Nearby, look: NearbyLook?, off: Boolean, cellsWhy: WhyNot?, modifier: Modifier) = Card("", Ink.teal, modifier) {
    Named(if (kind == Nearby.WIFI) Icons.wifi else Icons.bluetooth, name(kind.sense))
    if (off) SwitchedOff() else when (look) {
        null -> Note("Looking", Ink.soft)
        is NearbyLook.Found -> {
            // The number and its word are one text, so that a screen reader says them together.
            Words(things(kind, look.count), Type.head(22))
            Note(look.strongestDbm?.let { "Strongest ${dbm(it)}" } ?: "No level", Ink.soft)
            look.strongestDbm?.let { Bar((it + 110) / 80f, Ink.teal, Modifier.fillMaxWidth()) }
        }
        NearbyLook.Nothing -> Note("Looked, and found none", Ink.soft)
        is NearbyLook.NotLooked -> {
            Title("Could not look", Type.head(17))
            // The card of the cell towers above says the same then, and has the button.
            CouldNot(look.why, offer = look.why != cellsWhy)
        }
    }
}

/** The small name of a card, with its icon. */
@Composable
fun Named(icon: ImageVector, name: String) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, Ink.soft, 18)
    Words(name, Type.text(13, color = Ink.soft))
}

@Composable
fun SwitchedOff() = Note("Switched off, under Phone", Ink.soft)

/** The magnetic field, beside the connection. It is only shown, because the station has no place for it. */
@Composable
fun FieldCard(phone: PhoneState, off: Boolean, modifier: Modifier) = Card("", Ink.teal, modifier) {
    Named(Icons.magnet, name(Sense.MAGNETIC))
    if (off) return@Card SwitchedOff()
    when (val look = phone.field) {
        null -> Note("Looking", Ink.soft)
        is FieldLook.NotLooked -> { Title("Could not look", Type.head(17)); CouldNot(look.why) }
        is FieldLook.Measured -> {
            Words("${look.microtesla.roundToInt()} µT", Type.head(22))
            val lately = phone.fields.mapNotNull { it.microtesla }.map { it.roundToInt() }
            if (lately.isNotEmpty()) Note(if (lately.min() == lately.max()) "Lately the same" else "Lately ${lately.min()} to ${lately.max()} µT", Ink.soft)
            if (!look.reliable) Note("The phone is not sure of this value. Move it in the shape of an 8.", Ink.amberInk)
            FieldChart(phone.fields)
        }
    }
}

/** Says why the phone could not look, and offers what helps. */
@Composable
fun CouldNot(why: WhyNot, offer: Boolean = true) {
    val context = LocalContext.current
    val wants = when (why) {
        WhyNot.NOT_ALLOWED -> "Allow the exact location" to arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        WhyNot.NEARBY_NOT_ALLOWED -> "Allow nearby devices" to arrayOf(BLUETOOTH_SCAN)
        else -> null
    }
    var refused by rememberSaveable(why) { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refused = wants != null && it[wants.second[0]] != true }
    Note(why.words, Ink.soft)
    if (!offer) return
    val settings = when (why) {
        WhyNot.LOCATION_OFF -> "Turn location on" to Settings.ACTION_LOCATION_SOURCE_SETTINGS
        WhyNot.WIFI_OFF -> "Turn Wi-Fi on" to Settings.ACTION_WIFI_SETTINGS
        WhyNot.BLUETOOTH_OFF -> "Turn Bluetooth on" to Settings.ACTION_BLUETOOTH_SETTINGS
        else -> null
    }
    when {
        settings != null -> Button(settings.first) { context.startActivity(Intent(settings.second)) }
        wants != null && refused -> Button("Open the settings") { openSettings(context) }
        wants != null -> Button(wants.first) { ask.launch(wants.second) }
    }
}
