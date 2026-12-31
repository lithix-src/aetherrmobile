package aetherrf.core

import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What holds for the whole repository. */
class RepositoryTest {
    private val root = File(System.getProperty("project"))
    private val skipped = setOf("build", ".gradle", ".kotlin", ".git", ".idea", "station")
    private val texts = root.walkTopDown().onEnter { it == root || it.name !in skipped }
        .filter { it.isFile && (it.extension in setOf("kt", "kts", "md", "xml", "yml", "properties")) }.toList()
    private val documents = texts.filter { it.extension == "md" }
    private fun File.path() = relativeTo(root).invariantSeparatorsPath

    @Test fun `no file has more than 400 lines`() = assertEquals(emptyList(), texts.filter { it.readLines().size > 400 }.map { it.path() })

    @Test fun `every document is linked from the README, and every link leads somewhere`() {
        val link = Regex("""\]\(([^)#\s]+)(#[^)]*)?\)""")
        val linked = link.findAll(File(root, "README.md").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(emptyList(), documents.map { it.path() }.filter { it !in linked + "README.md" + "CLAUDE.md" })
        for (one in documents) for (m in link.findAll(one.readText())) {
            val to = m.groupValues[1]
            if ("://" !in to) assertTrue(File(one.parentFile, to).exists(), "${one.path()} links to $to")
        }
    }

    @Test fun `the reports in the documents are taken by the station`() = runBlocking<Unit> {
        val samples = documents.flatMap { d -> Regex("<!-- report -->\n```json\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(d.readText()).map { it.groupValues[1] } }
        assertEquals(2, samples.size)
        SimulatedStation().use { station ->
            val phone = StationClient(station.url, station.owner.secret)
            phone.takePart("phone-1", "My phone")
            for (one in samples) phone.report("phone-1", json.decodeFromString(one.replace("NOW", Instant.now().toString())))
            assertEquals(samples.size, station.reports("phone-1").size)
        }
    }

    @Test fun `the app writes no log`() {
        val writes = Regex("""\bLog\.|println\(|printStackTrace|Timber|HttpLoggingInterceptor""")
        assertEquals(emptyList(), texts.filter { it.extension == "kt" && "/main/" in it.path() && writes.containsMatchIn(it.readText()) }.map { it.path() })
    }

    @Test fun `no login, station or place of anyone is in the repository`() {
        val login = Regex("""rfc_[a-z2-7]{26}\b""")
        val address = Regex("""[\w-]+\.[\w-]+\.ts\.net""")
        for (one in texts) {
            val text = one.readText()
            assertTrue(!login.containsMatchIn(text), "a login in ${one.path()}")
            assertEquals(emptySet(), address.findAll(text).map { it.value }.toSet() - "station.example.ts.net", one.path())
        }
        assertEquals(emptyList(), root.walkTopDown().onEnter { it.name !in skipped }.filter { it.extension in setOf("jks", "keystore", "p12", "apk") }.map { it.path() }.toList())
    }

    @Test fun `the newest version in the changelog is the one that the app has`() {
        val built = Regex("""versionName = "([^"]+)"""").find(File(root, "app/build.gradle.kts").readText())!!.groupValues[1]
        val heads = File(root, "CHANGELOG.md").readLines().filter { it.startsWith("## ") }
        val head = Regex("""## (\d+\.\d+\.\d+(?:-(?:beta|rc)\.[1-9]\d*)?), (?:\d{4}-\d\d-\d\d|not released yet|never released)""")
        assertEquals(emptyList(), heads.filter { !head.matches(it) })
        val versions = heads.map { head.matchEntire(it)!!.groupValues[1] }
        assertEquals(built, versions.first())
        assertEquals(versions.distinct(), versions)
        assertEquals(emptyList(), heads.drop(1).filter { it.endsWith("not released yet") }, "only the newest version can still be waiting")
    }

    @Test fun `every picture in the README has the size of the same phone`() {
        val shown = Regex("""src="(docs/screens/[^"]+)"""").findAll(File(root, "README.md").readText()).map { it.groupValues[1] }.toList()
        assertEquals(File(root, "docs/screens").listFiles()!!.map { "docs/screens/${it.name}" }.sorted(), shown.sorted())
        assertEquals(emptyMap(), shown.associateWith { javax.imageio.ImageIO.read(File(root, it)).run { "$width x $height" } }.filterValues { it != "780 x 1688" })
    }
}
