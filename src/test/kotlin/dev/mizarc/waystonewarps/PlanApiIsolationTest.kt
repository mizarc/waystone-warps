package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Plan is optional: its classes (`com.djrapitops.plan...`) may only be imported inside the plan integration package, and never by [PlanData]. */
class PlanApiIsolationTest {
    private fun kotlinFiles(): List<File> {
        val root = File("src/main/kotlin")
        assertTrue(root.isDirectory, "src/main/kotlin not found; the tests must run from the project folder")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun File.importsPlan() = readLines().any { it.trimStart().startsWith("import com.djrapitops.") }

    @Test
    fun onlyThePlanPackageImportsPlanClasses() {
        val offenders = kotlinFiles().filter { it.importsPlan() }.map { it.invariantSeparatorsPath }
            .filter { !it.contains("/infrastructure/integrations/plan/") }
        assertTrue(offenders.isEmpty(), "Plan imported outside its integration package: $offenders")
    }

    @Test
    fun planDataStaysPure() {
        val file = kotlinFiles().first { it.name == "PlanData.kt" }
        assertTrue(!file.importsPlan() && file.readLines().none { it.trimStart().startsWith("import org.bukkit.") },
            "PlanData must not import Plan or Bukkit classes")
    }

    @Test
    fun planTablesNeverUseMoreThanTwoColumns() {
        val files = kotlinFiles().filter { it.name == "WaystonesDataExtension.kt" || it.name == "LegacyWaystoneWarpsExtension.kt" }
        assertTrue(files.size == 2, "Both Plan extension files must exist")
        files.forEach { file ->
            assertTrue(file.readLines().none { it.contains(".columnThree(") || it.contains(".columnFour(") || it.contains(".columnFive(") },
                "A Plan table with 3+ columns breaks the dashboard tab (Invalid card width: 18): ${file.name}")
        }
    }
}
