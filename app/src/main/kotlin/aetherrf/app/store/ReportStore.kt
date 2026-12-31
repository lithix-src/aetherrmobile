package aetherrf.app.store

import aetherrf.core.Outbox
import aetherrf.core.Report
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/** Keeps each report that waits in an encrypted file of its own, in a folder that Android leaves out of backups. */
class ReportStore(private val folder: File, private val locker: Locker, private val io: CoroutineDispatcher = Dispatchers.IO) : Outbox {
    private fun file(report: Report) = AtomicFile(File(folder, "%015d".format(java.util.Locale.ROOT, report.foundAt.toEpochMilli())))

    override suspend fun read(): List<Report> = withContext(io) {
        folder.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { one ->
            try {
                Json.decodeFromString<Report>(locker.open(AtomicFile(one).readFully()).decodeToString())
            } catch (_: IOException) {
                null
            } catch (_: GeneralSecurityException) { // The key is gone, so nobody can ever read it.
                one.delete(); null
            } catch (_: IllegalArgumentException) {
                one.delete(); null
            }
        }
    }

    /** If the phone is full, the report waits only in memory. */
    override suspend fun add(report: Report) = withContext(io) {
        folder.mkdirs()
        val file = file(report)
        try {
            val locked = locker.lock(Json.encodeToString(report).encodeToByteArray())
            val out = file.startWrite()
            try { out.write(locked); file.finishWrite(out) } catch (_: IOException) { file.failWrite(out) }
        } catch (_: IOException) {
        } catch (_: GeneralSecurityException) { }
    }

    override suspend fun remove(report: Report) = withContext(io) { file(report).delete() }
    override suspend fun clear() = withContext(io) { folder.deleteRecursively(); Unit }
}
