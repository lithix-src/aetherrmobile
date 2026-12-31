package aetherrf.core

/** Where reports wait until the station has them. What it holds has the square of a report, and never the exact place. */
interface Outbox {
    /** All that wait, oldest first. */
    suspend fun read(): List<Report>
    suspend fun add(report: Report)
    suspend fun remove(report: Report)
    suspend fun clear()

    /** One that is empty again when the app ends. */
    class InMemory : Outbox {
        private val all = java.util.concurrent.CopyOnWriteArrayList<Report>()
        override suspend fun read(): List<Report> = all.toList()
        override suspend fun add(report: Report) { all += report }
        override suspend fun remove(report: Report) { all -= report }
        override suspend fun clear() = all.clear()
    }
}
