package aetherrf.app

import aetherrf.app.store.ReportStore
import aetherrf.core.Finding
import aetherrf.core.Place
import aetherrf.core.Report
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ReportStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val waiting get() = folder.root.resolve("waiting")
    private fun open() = ReportStore(waiting, MadeUpLocker())
    private fun report(second: Long) = Report(Instant.parse("2026-12-31T12:00:00Z").plusSeconds(second), listOf(Finding.noNetwork()), Place.of(51.4779, 0.0, 12.0))

    @Test fun `reports wait on the disk, oldest first, and are locked`() = runBlocking {
        val all = listOf(report(0), report(300), report(600))
        for (one in listOf(all[1], all[0], all[2])) open().add(one)
        assertEquals(all, open().read())
        for (file in waiting.listFiles()!!) for (word in listOf("51.48", "connection")) assertFalse(word in file.readText())
    }

    @Test fun `one that was sent is gone, and clearing leaves nothing`() = runBlocking {
        val store = open()
        store.add(report(0)); store.add(report(300))
        store.remove(report(0))
        assertEquals(listOf(report(300)), open().read())
        store.clear()
        assertEquals(emptyList<Report>(), open().read())
        assertTrue(waiting.listFiles().isNullOrEmpty())
    }

    @Test fun `a file that does not open is deleted, and keeps no other from being read`() = runBlocking {
        open().add(report(0)); open().add(report(300))
        waiting.listFiles()!!.minBy { it.name }.writeBytes(byteArrayOf(1, 2))
        assertEquals(listOf(report(300)), open().read())
        assertEquals(1, waiting.listFiles()!!.size)
    }
}
