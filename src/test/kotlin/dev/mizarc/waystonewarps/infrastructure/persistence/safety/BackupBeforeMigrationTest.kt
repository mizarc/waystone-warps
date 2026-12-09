package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SchemaMigrator
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SQLiteStorage
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the start-up backup and recovery do to a database that still has to be migrated (real files, real SQLite). */
class BackupBeforeMigrationTest {
    private val folders = mutableListOf<File>()
    private val opened = mutableListOf<SQLiteStorage>()
    private val latest = SQLiteMigrations.all().maxOf { it.toVersion }

    @AfterTest
    fun cleanUp() {
        opened.forEach { runCatching { it.shutdown() } }
        folders.forEach { it.deleteRecursively() }
    }

    private fun folder(): File = Files.createTempDirectory("ww-backup").toFile().also { folders += it }

    private fun open(folder: File, backupMinHours: Int = 0): SQLiteStorage =
        SQLiteStorage(folder, quietLogger, false, backupMinHours, latest).also { opened += it }

    /** A database file left at schema [version] with the seeded rows, closed cleanly. */
    private fun oldDatabase(folder: File, version: Int) {
        val storage = SQLiteStorage(folder, quietLogger, false)
        SchemaMigrator(storage.idb, SQLiteMigrations.all().take(version + 1)).migrateToLatest()
        SchemaSeed.seed(storage.connection)
        storage.shutdown()
    }

    private fun scalar(file: File, sql: String): String =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
            c.createStatement().use { s -> s.executeQuery(sql).use { r -> r.next(); r.getString(1) } }
        }

    private fun backups(folder: File): List<File> =
        File(folder, "backups").listFiles { f -> f.name.startsWith("storage-") && f.name.endsWith(".sqlite") }?.toList() ?: emptyList()

    @Test
    fun theBackupTakenBeforeAMigrationHoldsTheOldSchemaAndItsRows() {
        val folder = folder()
        oldDatabase(folder, 3)

        val storage = open(folder)
        val backup = backups(folder).single()
        assertEquals("3", scalar(backup, "SELECT version FROM schema_version"))
        assertEquals("3", scalar(backup, "SELECT COUNT(*) FROM warps"))

        SchemaMigrator(storage.idb, SQLiteMigrations.all()).migrateToLatest()
        assertEquals(latest.toString(), scalar(File(folder, "storage.sqlite"), "SELECT version FROM schema_version"))
        assertEquals("3", scalar(backup, "SELECT version FROM schema_version"), "the migration reached into the backup")
    }

    @Test
    fun aBackupDatedInTheFutureNeverCountsAsFresh() {
        val folder = folder()
        oldDatabase(folder, latest)
        val backupFolder = File(folder, "backups").also { it.mkdirs() }
        val future = File(backupFolder, "storage-2020-01-01_00-00-00.sqlite")
        future.writeText("clock was wrong")
        future.setLastModified(4_102_444_800_000L) // the year 2100

        open(folder, backupMinHours = 6)

        assertEquals(2, backups(folder).size, "a backup from the future stopped the real one")
    }

    @Test
    fun aDamagedFileIsReplacedByTheBackupAndThenMigratedWithItsRowsKept() {
        val source = folder()
        oldDatabase(source, 5)
        val folder = folder()
        File(folder, "backups").mkdirs()
        Files.copy(File(source, "storage.sqlite").toPath(), File(folder, "backups/storage-2026-01-01_00-00-00.sqlite").toPath())
        val damaged = "not a database ".repeat(300).toByteArray()
        File(folder, "storage.sqlite").writeBytes(damaged)

        val storage = open(folder)
        SchemaMigrator(storage.idb, SQLiteMigrations.all()).migrateToLatest()

        assertEquals(latest.toString(), scalar(File(folder, "storage.sqlite"), "SELECT version FROM schema_version"))
        assertEquals("3", scalar(File(folder, "storage.sqlite"), "SELECT COUNT(*) FROM warps"))
        val kept = folder.listFiles { f -> f.name.startsWith("storage.sqlite.corrupted-") }!!.single()
        assertContentEquals(damaged, kept.readBytes())
    }

    @Test
    fun aDamagedFileWithNoBackupIsNotMigratedOrChanged() {
        val folder = folder()
        val damaged = "not a database ".repeat(300).toByteArray()
        val file = File(folder, "storage.sqlite")
        file.writeBytes(damaged)

        runCatching { SchemaMigrator(open(folder).idb, SQLiteMigrations.all()).migrateToLatest() }

        assertContentEquals(damaged, file.readBytes(), "the damaged file was changed")
        assertTrue(folder.listFiles { f -> f.name.startsWith("storage.sqlite.corrupted-") }!!.isEmpty())
    }
}
