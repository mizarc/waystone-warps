package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import co.aikar.idb.Database
import co.aikar.idb.DatabaseOptions
import co.aikar.idb.PooledDatabaseOptions
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.sql.DriverManager
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.logging.Logger

/**
 * The SQLite database in the plugin folder (`storage.sqlite`, the file name has not changed).
 *
 * Before the connection pool opens, the file is checked for corruption and a dated backup is taken into `backups/`.
 * If the file is damaged, the newest backup that passes its own check replaces it, and the damaged file is kept next
 * to it as `storage.sqlite.corrupted-<time>`. If there is no usable backup the damaged file is left exactly as it is,
 * so nothing is ever replaced by an empty database.
 *
 * Everything before the pool opens uses plain JDBC, so it does not depend on the pool library.
 *
 * Writes from the repositories go through [writer], which saves them on a separate thread when [asyncWrites] is on.
 */
class SQLiteStorage(
    private val dataFolder: File,
    private val logger: Logger = Logger.getLogger("WaystoneWarps"),
    asyncWrites: Boolean = true
) : Storage {
    private val dbFile = File(dataFolder, "storage.sqlite")
    private val backupFolder = File(dataFolder, "backups")
    /** The pooled SQLite library connection. The schema migrations use it directly. */
    val idb: Database
    override val connection: SqlDatabase
    override val writer: DatabaseWriter

    init {
        dataFolder.mkdirs()
        prepareFile()
        val options = DatabaseOptions.builder().sqlite(dbFile.path).build()
        idb = PooledDatabaseOptions.builder().options(options).createHikariDatabase()
        connection = IdbSqlDatabase(idb)
        writer = DatabaseWriter(StatementRunner { sql, params -> idb.executeUpdate(sql, *params) }, asyncWrites, logger)
    }

    /** Check, recover if needed, switch to WAL, then back up. Never throws: a failure here must not stop the plugin. */
    private fun prepareFile() {
        try {
            if (!dbFile.isFile || dbFile.length() == 0L) return
            if (checkIntegrity(dbFile) is Integrity.Damaged) {
                logger.severe("storage.sqlite failed its integrity check.")
                recoverFromBackup()
            }
            enableWal()
            createBackup()
        } catch (e: Exception) {
            logger.warning("Database preparation was skipped (${e.message}). The database is used as it is.")
        }
    }

    // --- Integrity -------------------------------------------------------------------------------------------

    private sealed interface Integrity {
        object Fine : Integrity
        class Damaged(val report: String) : Integrity
        /** The check itself could not run, which says nothing about the file. */
        object Unknown : Integrity
    }

    private fun checkIntegrity(file: File): Integrity {
        return try {
            DriverManager.getConnection("jdbc:sqlite:${file.path}").use { conn ->
                conn.createStatement().use { stmt ->
                    stmt.executeQuery("PRAGMA integrity_check;").use { rs ->
                        val first = if (rs.next()) rs.getString(1) else null
                        if (first.equals("ok", ignoreCase = true)) Integrity.Fine
                        else Integrity.Damaged(first ?: "no result")
                    }
                }
            }
        } catch (e: Exception) {
            // A file that is not a database at all reports "not a database"; anything else (locked, driver) is unknown
            if (e.message?.contains("not a database", ignoreCase = true) == true ||
                e.message?.contains("malformed", ignoreCase = true) == true) {
                Integrity.Damaged(e.message ?: "unreadable")
            } else {
                logger.warning("Could not run the database integrity check: ${e.message}")
                Integrity.Unknown
            }
        }
    }

    private fun recoverFromBackup() {
        val backup = listBackups().firstOrNull { checkIntegrity(it) is Integrity.Fine }
        if (backup == null) {
            logger.severe("No valid backup was found, so storage.sqlite is left as it is. Restore a copy by hand if waystones are missing.")
            return
        }
        val quarantined = File(dataFolder, "${dbFile.name}.corrupted-${System.currentTimeMillis()}")
        try {
            Files.move(dbFile.toPath(), quarantined.toPath(), StandardCopyOption.REPLACE_EXISTING)
            // Journal files belong to the damaged file and would corrupt the restored one
            File(dataFolder, "${dbFile.name}-wal").delete()
            File(dataFolder, "${dbFile.name}-shm").delete()
            Files.copy(backup.toPath(), dbFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            logger.severe("Restored storage.sqlite from backup ${backup.name}. Changes made after that backup are lost. " +
                "The damaged file was kept as ${quarantined.name}.")
        } catch (e: IOException) {
            logger.severe("Could not restore from ${backup.name}: ${e.message}")
            // Put the original back if it was moved away and nothing replaced it
            if (!dbFile.exists() && quarantined.exists()) {
                runCatching { Files.move(quarantined.toPath(), dbFile.toPath()) }
            }
        }
    }

    // --- Journal mode ----------------------------------------------------------------------------------------

    /** WAL lets reads and writes overlap, which avoids "database is locked" errors. The setting is stored in the file. */
    private fun enableWal() {
        runCatching {
            DriverManager.getConnection("jdbc:sqlite:${dbFile.path}").use { conn ->
                conn.createStatement().use { it.execute("PRAGMA journal_mode=WAL;") }
            }
        }.onFailure { logger.warning("Could not switch the database to WAL mode: ${it.message}") }
    }

    // --- Backups ---------------------------------------------------------------------------------------------

    /** Newest first. */
    private fun listBackups(): List<File> =
        backupFolder.listFiles { f -> f.isFile && f.name.startsWith(BACKUP_PREFIX) && f.name.endsWith(".sqlite") }
            ?.sortedByDescending { it.name } // The name holds the timestamp, so this is also oldest-last
            ?: emptyList()

    /** A single consistent copy, taken by SQLite itself so pending WAL data is included. */
    private fun createBackup() {
        try {
            backupFolder.mkdirs()
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
            val target = File(backupFolder, "$BACKUP_PREFIX$stamp.sqlite")
            if (target.exists()) return
            DriverManager.getConnection("jdbc:sqlite:${dbFile.path}").use { conn ->
                // The path is ours, but a quote in the data folder path must still not break the statement
                conn.createStatement().use { it.execute("VACUUM INTO '${target.path.replace("'", "''")}';") }
            }
            listBackups().drop(BACKUPS_TO_KEEP).forEach { it.delete() }
        } catch (e: Exception) {
            logger.warning("Could not create a database backup: ${e.message}")
        }
    }

    // --- Cleanup and shutdown --------------------------------------------------------------------------------

    /** See [OrphanCleaner]. Run after the migrations, so the tables exist. */
    override fun sanitizeOrphans() = OrphanCleaner.run(connection, logger)

    /**
     * Saves the queued writes first, then folds the WAL back into the main file so a plain copy of storage.sqlite
     * after shutdown is complete.
     */
    override fun shutdown() {
        writer.shutdown()
        runCatching {
            DriverManager.getConnection("jdbc:sqlite:${dbFile.path}").use { conn ->
                conn.createStatement().use { it.execute("PRAGMA wal_checkpoint(TRUNCATE);") }
            }
        }.onFailure { logger.warning("Could not checkpoint the database on shutdown: ${it.message}") }
    }

    private companion object {
        const val BACKUP_PREFIX = "storage-"
        const val BACKUPS_TO_KEEP = 5
    }
}
