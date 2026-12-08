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
import kotlin.test.assertNull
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

    private fun open(folder: File, backupMinHours: Int = 0, latestSchemaVersion: Int = 0): SQLiteStorage =
        SQLiteStorage(folder, quietLogger, false, backupMinHours, latestSchemaVersion).also { opened += it }

    private val latestVersion = SQLiteMigrations.all().maxOf { it.toVersion }

    /** A fake backup (one minute newer than any real one made before it) whose file time is [hoursOld] hours ago. */
    private fun fakeBackup(folder: File, hoursOld: Long): File {
        val stamp = java.time.LocalDateTime.now().minusMinutes(1).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
        val file = File(File(folder, "backups").also { it.mkdirs() }, "storage-$stamp.sqlite")
        file.writeText("fake backup")
        file.setLastModified(System.currentTimeMillis() - hoursOld * 3_600_000L)
        return file
    }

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
    fun aYoungBackupMeansNoNewOneIsTaken() {
        val folder = newFolder()
        databaseWith(folder, "x")
        fakeBackup(folder, hoursOld = 1)

        open(folder, backupMinHours = 6, latestSchemaVersion = latestVersion)

        assertEquals(1, backupsIn(folder).size, "the newest backup is only an hour old")
    }

    @Test
    fun anOldBackupOrAZeroSettingMeansANewOneIsTaken() {
        val folder = newFolder()
        databaseWith(folder, "x")
        fakeBackup(folder, hoursOld = 7)
        open(folder, backupMinHours = 6, latestSchemaVersion = latestVersion)
        assertEquals(2, backupsIn(folder).size, "7 hours old is past the limit")

        val other = newFolder()
        databaseWith(other, "y")
        fakeBackup(other, hoursOld = 0)
        open(other, backupMinHours = 0, latestSchemaVersion = latestVersion)
        assertEquals(2, backupsIn(other).size, "0 backs up at every start")
    }

    @Test
    fun aStartThatHasToMigrateAlwaysTakesABackup() {
        val folder = newFolder()
        databaseWith(folder, "x")
        // The file looks like it was last used by an older plugin version
        DriverManager.getConnection("jdbc:sqlite:${File(folder, "storage.sqlite").path}").use { it.createStatement().use { s -> s.executeUpdate("UPDATE schema_version SET version = 3") } }
        fakeBackup(folder, hoursOld = 1)

        open(folder, backupMinHours = 6, latestSchemaVersion = latestVersion)

        assertEquals(2, backupsIn(folder).size, "a young backup does not count before a migration")
    }

    @Test
    fun theNewestBackupIsReportedByNameAndTime() {
        val folder = newFolder()
        databaseWith(folder, "x")
        val storage = open(folder)
        assertEquals(backupsIn(folder).single().name, storage.lastBackup()?.name)
        val before = System.currentTimeMillis() - 60_000
        assertTrue(storage.lastBackup()!!.time.toEpochMilli() > before)
        assertNull(open(newFolder()).lastBackup(), "a new database has no backup yet")
    }

    @Test
    fun aBrandNewFileIsSwitchedToWalRightAfterItsFirstMigration() {
        val folder = newFolder()
        val storage = open(folder) // the file does not exist yet, so nothing could be switched at start-up
        SchemaMigrator(storage.idb, SQLiteMigrations.all()).migrateToLatest()
        storage.afterMigration()
        assertEquals("wal", scalar(File(folder, "storage.sqlite"), "PRAGMA journal_mode").lowercase())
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
