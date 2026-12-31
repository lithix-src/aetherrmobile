package aetherrf.app

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.PackageManager.GET_PERMISSIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ManifestTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test fun `the app asks for no more than it uses`() {
        val asked = app.packageManager.getPackageInfo(app.packageName, GET_PERMISSIONS).requestedPermissions!!.filter { it.startsWith("android.permission.") }.toSet()
        assertEquals(setOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "CAMERA", "ACCESS_WIFI_STATE", "CHANGE_WIFI_STATE", "BLUETOOTH_SCAN").map { "android.permission.$it" }.toSet(), asked)
    }

    /** Android then holds back what could tell a place. And without BLUETOOTH_CONNECT it tells no names of paired devices. */
    @Test fun `Bluetooth is never used to find a place`() {
        val info = app.packageManager.getPackageInfo(app.packageName, GET_PERMISSIONS)
        val at = info.requestedPermissions!!.indexOf("android.permission.BLUETOOTH_SCAN")
        assertTrue(info.requestedPermissionsFlags!![at] and PackageInfo.REQUESTED_PERMISSION_NEVER_FOR_LOCATION != 0)
    }

    @Test fun `nothing is backed up, and nothing goes unencrypted`() {
        val flags = app.applicationInfo.flags
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }
}
