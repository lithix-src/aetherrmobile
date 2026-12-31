package aetherrf.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Whoever reads one document finds the next one, and docs/INDEX.md leads to every section of all of them. */
class DocumentsTest {
    private val root = File(System.getProperty("project")).canonicalFile
    private val index = File(root, "docs/INDEX.md")
    private val guides = File(root, "docs").listFiles()!!.filter { it.extension == "md" && it != index }
    private val documents = guides + index + listOf("README.md", "CLAUDE.md", "CHANGELOG.md").map { File(root, it) }
    private val link = Regex("""\]\(([^)#\s]*)(#[^)\s]*)?\)""")
    private fun File.path() = relativeTo(root).invariantSeparatorsPath

    /** The lines outside of samples, where # begins a comment and no heading. */
    private fun File.prose(): List<String> {
        var sample = false
        return readLines().filter { line -> if (line.trimStart().startsWith("```")) { sample = !sample; false } else !sample }
    }

    /** The headings below the title, each with the address that GitHub gives it. */
    private fun File.sections(): Map<String, String> {
        val seen = mutableMapOf<String, Int>()
        return prose().filter { Regex("#{1,6} .*").matches(it) }.associate { line ->
            val title = line.trimStart('#').trim().replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            val plain = title.lowercase().replace(Regex("""[^\p{L}\p{N} _-]"""), "").replace(' ', '-')
            val before = seen.merge(plain, 1, Int::plus)!! - 1
            (if (before == 0) plain else "$plain-$before") to line
        }.filterValues { !it.startsWith("# ") }
    }

    /** Where the links of these lines lead in this repository: a file, and a section or nothing. */
    private fun links(from: File, lines: List<String> = from.prose()) = lines.flatMap { link.findAll(it) }.map { it.groupValues }
        .filter { "://" !in it[0] }.map { (_, to, part) -> (if (to.isEmpty()) from else File(from.parentFile, to).canonicalFile) to part.removePrefix("#") }

    @Test fun `every link leads to a file, and to a section that it has`() {
        val broken = documents.flatMap { one ->
            links(one).filter { (to, part) -> !to.exists() || part.isNotEmpty() && part !in to.sections() }.map { (to, part) -> "${one.path()}: ${to.path()}#$part" }
        }
        assertEquals(emptyList(), broken)
    }

    @Test fun `the index has every section of every document`() {
        val listed = links(index).toSet()
        val missing = guides.flatMap { one -> one.sections().filterValues { it !in setOf("## Contents", "## See also") }.keys.map { one to it } }.filter { it !in listed }
        assertEquals(emptyList(), missing.map { (one, part) -> "${one.path()}#$part" })
        assertEquals(emptyList(), documents.filter { one -> one != index && listed.none { it.first == one } }.map { it.path() })
    }

    @Test fun `every document opens with its contents, complete and in order`() {
        for (one in guides + index + File(root, "README.md")) {
            val sections = one.sections()
            assertEquals("## Contents", sections.values.firstOrNull(), "${one.path()} does not open with its contents")
            val list = one.prose().dropWhile { it != "## Contents" }.drop(1).takeWhile { !it.startsWith("#") }
            assertEquals(sections.keys.drop(1), links(one, list).filter { it.first == one }.map { it.second }, "the contents of ${one.path()}")
        }
        val readme = File(root, "README.md")
        assertEquals(emptyList(), (guides + index).filter { one -> links(readme, readme.prose().take(30)).none { it.first == one } }.map { it.path() }, "not near the top of the README")
    }

    @Test fun `every document leads back to the index, and on to related ones`() {
        for (one in documents - index) assertEquals(true, links(one).any { it.first == index }, "${one.path()} does not link to the index")
        for (one in guides) {
            val related = links(one, one.prose().dropWhile { it !in setOf("## Contents", "## See also") }).map { it.first }.filter { it != one }.toSet()
            assertEquals(true, related.size >= 2, "${one.path()} needs a section “See also” with two other documents or more")
        }
    }

    @Test fun `a document that the code names exists`() {
        val skipped = setOf("build", ".gradle", ".kotlin", ".git", ".idea", "station")
        val code = root.walkTopDown().onEnter { it == root || it.name !in skipped }.filter { it.isFile && it.extension in setOf("kt", "kts", "yml", "xml") }
        val named = code.flatMap { one -> Regex("""docs/[A-Z_]+\.md""").findAll(one.readText()).map { one.path() to it.value } }.toList()
        assertEquals(emptyList(), named.filter { !File(root, it.second).exists() })
    }
}
