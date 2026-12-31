package aetherrf.app

import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.Login
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoginStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val saved = Saved(Login("https://station.example.ts.net", "rfc_made_up", "phone-app-1"), "phone-1", "My phone", takesPart = true, asked = true)

    @Test fun `what is on the disk is locked, and opens again`() {
        val store = LoginStore(folder.root, MadeUpLocker())
        assertNull(store.read())
        store.write(saved)
        assertEquals("rfc_made_up", store.read()!!.login.secret)
        for (file in folder.root.listFiles()!!) for (word in listOf("rfc_made_up", "station.example")) assertFalse(word in file.readText())
    }

    @Test fun `a file that does not open is as good as none`() {
        val store = LoginStore(folder.root, MadeUpLocker())
        store.write(saved)
        folder.root.listFiles()!!.single().writeBytes(byteArrayOf(1, 2, 3))
        assertNull(store.read())
        store.write(saved)
        store.forget()
        assertNull(store.read())
    }
}
