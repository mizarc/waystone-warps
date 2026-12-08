package dev.mizarc.waystonewarps.infrastructure.persistence

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tests run the MySQL code path on SQLite, so they cannot notice syntax that only one of the two accepts. This reads
 * the sources (comments removed) and fails on SQLite-only words in code that also runs on MySQL, and on MySQL-only words
 * in code that also runs on SQLite. Dialect differences belong in `SqlDialect` / the helpers in `SqlDatabase.kt`.
 */
class SqlPortabilityTest {
    private val root = File("src/main/kotlin/dev/mizarc/waystonewarps/infrastructure/persistence")

    private fun code(file: File): String = file.readText()
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")

    private fun files(minimum: Int = 5, match: (File) -> Boolean): List<File> {
        assertTrue(root.isDirectory, "$root not found; the tests must run from the project folder")
        val found = root.walkTopDown().filter { it.isFile && it.extension == "kt" && match(it) }.toList()
        assertTrue(found.size >= minimum, "found only ${found.map { it.name }}, the scan is probably broken")
        return found
    }

    private fun isRepository(file: File) = file.name.contains("Repository") && !file.name.contains("Memory")
    private val sharedByBoth = setOf("OrphanCleaner.kt", "DatabaseWriter.kt", "SqliteImporter.kt")
    private val mySqlOnly = setOf("JdbcSqlDatabase.kt", "MySqlStorage.kt", "MySqlSchema.kt")

    private val sqliteWords = listOf(
        "INSERT OR IGNORE", "INSERT OR REPLACE", "AUTOINCREMENT", "PRAGMA", "strftime(", "sqlite_master",
        "CREATE INDEX IF NOT EXISTS", "ON CONFLICT"
    )
    private val mySqlWords = listOf("INSERT IGNORE", "ENGINE=", "ON DUPLICATE", "information_schema", "`")

    @Test
    fun codeThatRunsOnMySqlHasNoSqliteOnlySyntax() {
        val scanned = files { isRepository(it) || it.name in sharedByBoth || it.name in mySqlOnly || it.name.startsWith("MySqlMigration") }
        val problems = scanned.flatMap { file ->
            val text = code(file)
            // The importer reads the SQLite file it imports from, so it may look at SQLite's own tables
            val allowed = if (file.name == "SqliteImporter.kt") setOf("sqlite_master", "PRAGMA") else emptySet()
            (sqliteWords - allowed).filter { it in text }.map { "${file.name}: $it" }
        }
        assertTrue(problems.isEmpty(), "SQLite-only syntax where MySQL also runs: $problems. Use SqlDialect or a helper in SqlDatabase.kt.")
    }

    @Test
    fun codeThatRunsOnSqliteHasNoMySqlOnlySyntax() {
        val scanned = files { isRepository(it) || it.name in sharedByBoth }
        val problems = scanned.flatMap { file -> mySqlWords.filter { it in code(file) }.map { "${file.name}: $it" } }
        assertTrue(problems.isEmpty(), "MySQL-only syntax where SQLite also runs: $problems. Use SqlDialect or a helper in SqlDatabase.kt.")
    }

    @Test
    fun everyMySqlCreateTableCarriesTheTableOptions() {
        val scanned = files(minimum = 4) { it.name == "MySqlSchema.kt" || it.name.startsWith("MySqlMigration") }
        for (file in scanned) {
            val text = code(file)
            val creates = Regex("CREATE TABLE").findAll(text).count()
            val options = Regex("\\\$OPTIONS|tableOptions").findAll(text).count()
            assertEquals(creates, options, "${file.name}: every CREATE TABLE must end with the storage engine and utf8mb4 options")
        }
    }
}
