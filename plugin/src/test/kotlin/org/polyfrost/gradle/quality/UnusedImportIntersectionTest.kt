package org.polyfrost.gradle.quality

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.quality.ImportUsage
import org.polyfrost.gradle.features.quality.NodeImportReport
import org.polyfrost.gradle.features.quality.UnusedImportFinding
import org.polyfrost.gradle.features.quality.UnusedImportIntersection

class UnusedImportIntersectionTest {
    @TempDir
    lateinit var dir: File

    private fun use(line: Int, name: String, unused: Boolean, text: String = "import a.$name;") =
        ImportUsage(line, text, name, unused)

    private val path = "src/main/java/a/A.java"

    @Test
    fun `an import unused on every node is a finding`() {
        val reports = listOf(
            NodeImportReport("1.8.9-ornithe", mapOf(path to listOf(use(3, "B", true), use(4, "C", false)))),
            NodeImportReport("26.3-fabric", mapOf(path to listOf(use(3, "B", true), use(4, "C", true)))),
        )
        assertEquals(
            listOf(UnusedImportFinding(path, 3, "import a.B;", listOf("1.8.9-ornithe", "26.3-fabric"))),
            UnusedImportIntersection.intersect(reports),
        )
    }

    @Test
    fun `an import used on one node is not a finding`() {
        val reports = listOf(
            NodeImportReport("1.8.9-ornithe", mapOf(path to listOf(use(3, "B", false)))),
            NodeImportReport("1.21.11-fabric", mapOf(path to listOf(use(3, "B", true)))),
            NodeImportReport("26.3-fabric", mapOf(path to listOf(use(3, "B", true)))),
        )
        assertEquals(emptyList<UnusedImportFinding>(), UnusedImportIntersection.intersect(reports))
    }

    @Test
    fun `nodes where the import is commented out do not count either way`() {
        val reports = listOf(
            NodeImportReport("1.8.9-ornithe", mapOf(path to emptyList())),
            NodeImportReport("1.21.11-fabric", mapOf(path to listOf(use(5, "B", true)))),
            NodeImportReport("26.3-fabric", mapOf(path to listOf(use(5, "B", true)))),
        )
        assertEquals(
            listOf(UnusedImportFinding(path, 5, "import a.B;", listOf("1.21.11-fabric", "26.3-fabric"))),
            UnusedImportIntersection.intersect(reports),
        )
    }

    @Test
    fun `replaced import text still matches by file and line`() {
        val reports = listOf(
            NodeImportReport("1.8.9-ornithe", mapOf(path to listOf(use(3, "Entity", true, "import net.minecraft.entity.Entity;")))),
            NodeImportReport("26.3-fabric", mapOf(path to listOf(use(3, "Entity", false, "import net.minecraft.world.entity.Entity;")))),
        )
        assertEquals(emptyList<UnusedImportFinding>(), UnusedImportIntersection.intersect(reports))
    }

    @Test
    fun `findings are sorted by path and line`() {
        val other = "src/main/kotlin/a/B.kt"
        val reports = listOf(
            NodeImportReport("26.3-fabric", mapOf(path to listOf(use(9, "Z", true), use(3, "Y", true)), other to listOf(use(4, "X", true)))),
        )
        assertEquals(
            listOf(path to 3, path to 9, other to 4),
            UnusedImportIntersection.intersect(reports).map { it.path to it.line },
        )
    }

    @Test
    fun `reports round trip through json files`() {
        val report = NodeImportReport("26.3-fabric", mapOf(path to listOf(use(3, "B", true), use(4, "C", false))))
        val file = dir.resolve("unused-imports.json")
        UnusedImportIntersection.write(report, file)
        assertEquals(report, UnusedImportIntersection.read(file))
    }

    @Test
    fun `finding message names the import, the nodes and the fix`() {
        val finding = UnusedImportFinding(path, 3, "import a.B;", listOf("1.8.9-ornithe", "26.3-fabric"))
        assertEquals(
            "src/main/java/a/A.java:3: [polyfrost:quality.unused-import] import a.B; is unused on every " +
                "Minecraft version that compiles it (1.8.9-ornithe, 26.3-fabric). -> Delete this import line.",
            finding.message(),
        )
    }
}
