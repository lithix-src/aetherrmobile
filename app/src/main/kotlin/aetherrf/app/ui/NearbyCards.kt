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

/** The small name of a card, with its icon. */
@Composable
fun Named(icon: ImageVector, name: String) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, Ink.soft, 18)
    Words(name, Type.text(13, color = Ink.soft))
}

@Composable
fun SwitchedOff() = Note("Switched off, under Phone", Ink.soft)

/** Says why the phone could not look, and offers what helps. */
@Composable
fun CouldNot(why: WhyNot, offer: Boolean = true, words: String = why.words) {
    val context = LocalContext.current
    val wants = when (why) {
        WhyNot.NOT_ALLOWED -> "Allow the exact location" to arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        WhyNot.NEARBY_NOT_ALLOWED -> "Allow nearby devices" to arrayOf(BLUETOOTH_SCAN)
        else -> null
    }
    var refused by rememberSaveable(why) { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refused = wants != null && it[wants.second[0]] != true }
    Note(words, Ink.soft)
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
