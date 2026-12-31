package aetherrf.app

import aetherrf.app.store.LoginStore
import aetherrf.app.store.Saved
import aetherrf.core.HowOften
import aetherrf.core.Login
import aetherrf.core.Sense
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

    @Test fun `what an older version saved has every sense on`() {
        val store = LoginStore(folder.root, MadeUpLocker())
        val old = """{"login":{"station":"https://station.example.ts.net","secret":"rfc_made_up","name":"phone-app-1"},"sourceId":"phone-1","phoneName":"My phone","takesPart":true,"asked":true}"""
        folder.root.resolve("login").writeBytes(MadeUpLocker().lock(old.encodeToByteArray()))
        assertEquals(emptySet<Sense>(), store.read()!!.off)
        assertEquals(HowOften.USUAL, store.read()!!.often)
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
