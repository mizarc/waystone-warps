package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SchemaMigrator
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.simpleWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What SQLiteStorage does to the file before the plugin uses it: back it up, keep it in WAL mode, bring a damaged one
 * back from a backup, and leave it complete on shutdown. These protect player data, so they run on real files.
 */
class SQLiteStorageTest {
    private val folders = mutableListOf<File>()
    private val opened = mutableListOf<SQLiteStorage>()

    @AfterTest
    fun cleanUp() {
        opened.forEach { runCatching { it.shutdown() } }
        folders.forEach { it.deleteRecursively() }
    }

    private fun newFolder(): File = Files.createTempDirectory("ww-sqlite-storage").toFile().also { folders += it }

    private fun open(folder: File): SQLiteStorage = SQLiteStorage(folder, quietLogger, false).also { opened += it }

    /** A migrated database in [folder] holding one waystone called [name]. Returns that waystone's id. */
    private fun databaseWith(folder: File, name: String): UUID {
        val storage = open(folder)
        SchemaMigrator(storage.idb, SQLiteMigrations.all()).migrateToLatest()
        val warp = simpleWarp(name)
        WarpRepositorySQLite(storage).add(warp)
        storage.shutdown()
        return warp.id
    }

    private fun scalar(file: File, sql: String): String =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { results -> results.next(); results.getString(1) }
            }
        }

    private fun backupsIn(folder: File): List<File> =
        File(folder, "backups").listFiles { f -> f.name.startsWith("storage-") && f.name.endsWith(".sqlite") }?.toList() ?: emptyList()

    @Test
    fun openingAnExistingDatabaseTakesABackupAndSwitchesToWal() {
        val folder = newFolder()
        databaseWith(folder, "first")

        open(folder)

        val backup = backupsIn(folder).single()
        assertEquals("1", scalar(backup, "SELECT COUNT(*) FROM warps"), "the backup holds the waystone")
        assertEquals("wal", scalar(File(folder, "storage.sqlite"), "PRAGMA journal_mode").lowercase())
    }

    @Test
    fun aDamagedFileIsReplacedByTheNewestGoodBackupAndKeptAside() {
        val source = newFolder()
        val id = databaseWith(source, "precious")
        val folder = newFolder()
        File(folder, "backups").mkdirs()
        Files.copy(File(source, "storage.sqlite").toPath(), File(folder, "backups/storage-2026-01-01_00-00-00.sqlite").toPath())
        val damaged = "this is not a database ".repeat(200)
        File(folder, "storage.sqlite").writeText(damaged)

        val storage = open(folder)

        assertEquals("precious", WarpRepositorySQLite(storage).getById(id)?.name)
        val aside = folder.listFiles { f -> f.name.startsWith("storage.sqlite.corrupted-") }!!.single()
        assertEquals(damaged, aside.readText(), "the damaged file is kept untouched for inspection")
    }

    @Test
    fun aDamagedFileWithNoBackupIsNeverReplaced() {
        val folder = newFolder()
        val damaged = "this is not a database ".repeat(200).toByteArray()
        val file = File(folder, "storage.sqlite")
        file.writeBytes(damaged)

        // Whether opening then fails or carries on is not the point; the file must not be swapped for an empty database
        runCatching { open(folder) }

        assertContentEquals(damaged, file.readBytes())
        assertTrue(folder.listFiles { f -> f.name.startsWith("storage.sqlite.corrupted-") }!!.isEmpty())
    }

    @Test
    fun onlyTheNewestFiveBackupsAreKept() {
        val folder = newFolder()
        databaseWith(folder, "x")
        val backupFolder = File(folder, "backups").also { it.mkdirs() }
        for (day in 1..7) File(backupFolder, "storage-2020-01-0${day}_00-00-00.sqlite").writeText("old backup $day")

        open(folder) // adds today's backup, which is newer than all of the above

        val names = backupsIn(folder).map { it.name }.toSet()
        assertEquals(5, names.size, names.toString())
        assertTrue("storage-2020-01-07_00-00-00.sqlite" in names)
        for (day in 1..3) assertFalse("storage-2020-01-0${day}_00-00-00.sqlite" in names, "the oldest backups are deleted")
    }

    @Test
    fun aCopyOfTheFileTakenAfterShutdownIsComplete() {
        val folder = newFolder()
        databaseWith(folder, "before")
        val storage = open(folder) // now in WAL mode, so new writes wait in the -wal file until a checkpoint
        WarpRepositorySQLite(storage).add(simpleWarp("after"))
        storage.shutdown()

        val wal = File(folder, "storage.sqlite-wal")
        assertTrue(!wal.exists() || wal.length() == 0L, "shutdown should fold the WAL back into the main file")

        val copy = newFolder()
        Files.copy(File(folder, "storage.sqlite").toPath(), File(copy, "storage.sqlite").toPath())
        val names = WarpRepositorySQLite(open(copy)).getAll().map { it.name }.toSet()
        assertEquals(setOf("before", "after"), names)
    }
}
