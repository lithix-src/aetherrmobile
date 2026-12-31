package aetherrf.app

import android.app.Application
import android.content.pm.PackageManager.GET_PERMISSIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ManifestTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test fun `the app asks for no more than it uses`() {
        val asked = app.packageManager.getPackageInfo(app.packageName, GET_PERMISSIONS).requestedPermissions!!.filter { it.startsWith("android.permission.") }.toSet()
        assertEquals(setOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "CAMERA", "ACCESS_WIFI_STATE", "CHANGE_WIFI_STATE", "BLUETOOTH_SCAN",
            "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_LOCATION", "POST_NOTIFICATIONS", "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED", "RECORD_AUDIO").map { "android.permission.$it" }.toSet(), asked)
    }

    /** The microphone is for one press at a time. A service that could open it out of sight would need another permission. */
    @Test fun `the microphone cannot be open out of sight`() = assertTrue("FOREGROUND_SERVICE_MICROPHONE" !in File("src/main/AndroidManifest.xml").readText())

    /** The service starts only in sight, so the location is enough “while using the app”. */
    @Test fun `it never asks for the location all the time, or to be spared by the battery saver`() {
        val text = File("src/main/AndroidManifest.xml").readText()
        for (one in listOf("ACCESS_BACKGROUND_LOCATION", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "EXACT_ALARM")) assertTrue(one, one !in text)
    }

    /** Android then holds back what could tell a place. And without BLUETOOTH_CONNECT it tells no names of paired devices. */
    @Test fun `Bluetooth is never used to find a place`() {
        // Robolectric leaves these flags out, so this reads the manifest itself.
        val scan = Regex("""<uses-permission[^>]*BLUETOOTH_SCAN[^>]*>""").find(File("src/main/AndroidManifest.xml").readText())!!.value
        assertTrue(scan, "android:usesPermissionFlags=\"neverForLocation\"" in scan)
    }

    @Test fun `nothing is backed up, and nothing goes unencrypted`() {
        val flags = app.applicationInfo.flags
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }
}
