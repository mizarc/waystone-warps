package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import IconMeta
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.Migration
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SchemaMigrator
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.ConnectionDatabase
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.DatabaseWriter
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Jdbc
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlSchema
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.OrphanCleaner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SQLiteStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDialect
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.StatementRunner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Tables
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

internal val quietLogger: Logger = Logger.getLogger("waystones-test").apply {
    level = Level.OFF
    useParentHandlers = false
}

/** A real `storage.sqlite` in a temp folder, opened and migrated exactly the way the plugin does it. */
internal class SqliteTestDb : AutoCloseable {
    val folder: File = Files.createTempDirectory("ww-sqlite").toFile()
    val file: File = File(folder, "storage.sqlite")
    private val opened = mutableListOf<SQLiteStorage>()

    /** Opens the database and migrates it with [migrations] (all of them unless told otherwise). */
    fun open(migrations: List<Migration> = SQLiteMigrations.all(), asyncWrites: Boolean = false): SQLiteStorage {
        val storage = SQLiteStorage(folder, quietLogger, asyncWrites)
        opened += storage
        migrate(storage, migrations)
        return storage
    }

    fun migrate(storage: SQLiteStorage, migrations: List<Migration> = SQLiteMigrations.all()) {
        SchemaMigrator(storage.idb, migrations).migrateToLatest()
    }

    override fun close() {
        opened.forEach { runCatching { it.shutdown() } }
        folder.deleteRecursively()
    }
}

/**
 * The repositories on plain JDBC with prefixed table names, which is the code path MySQL uses. The engine underneath is
 * an in-memory SQLite database (no MySQL server is available in tests), and the tables come from the real MySQL
 * baseline DDL plus the MySQL migrations, with the MySQL-only words swapped for SQLite ones. So this checks the repositories' SQL against the
 * MySQL column names and prefix, and the JDBC parameter and row handling; it cannot check MySQL-only syntax.
 */
internal class JdbcTestStorage(prefix: String = "ww_") : Storage, AutoCloseable {
    private val jdbc: Connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    override val connection: SqlDatabase = ConnectionDatabase(jdbc, Tables(prefix), SqlDialect.SQLITE)
    override val writer = DatabaseWriter(StatementRunner { sql, params -> Jdbc.update(jdbc, sql, params) }, false, quietLogger)

    init {
        for (sql in MySqlSchema.baselineStatements(connection.tables)) {
            jdbc.createStatement().use { it.execute(toSqlite(sql)) }
        }
        // The later MySQL migrations are plain `ALTER TABLE ... ADD COLUMN`, which SQLite runs as they are
        for (migration in MySqlMigrations.all()) migration.migrate(connection)
    }

    override fun sanitizeOrphans() = OrphanCleaner.run(connection, quietLogger)

    override fun close() = jdbc.close()

    companion object {
        fun toSqlite(mysql: String): String = mysql
            .replace(" ENGINE=InnoDB DEFAULT CHARSET=utf8mb4", "")
            .replace(Regex("VARCHAR\\(\\d+\\)"), "TEXT")
            .replace(Regex("CHAR\\(\\d+\\)"), "TEXT")
            .replace("MEDIUMTEXT", "TEXT")
            .replace(Regex("\\bINT\\b"), "INTEGER")
    }
}

/** A waystone with every field filled in with something awkward (quotes, unicode, negatives, nanoseconds). */
internal fun richWarp(): Warp {
    val meta = IconMeta(
        strings = listOf("Fancy \"name\"", "line two, with comma"),
        floats = listOf(1.5f, -0.25f),
        flags = listOf(true, false),
        colorsArgb = listOf(-65536, 0x7F00FF00),
        potionTypeKey = "minecraft:swiftness",
        leatherColorRgb = 0x112233,
        trimPatternKey = "minecraft:coast",
        trimMaterialKey = "minecraft:gold",
        bannerBaseColor = "RED",
        bannerPatterns = listOf("stripe_top:BLUE", "creeper:BLACK"),
        skullTextureValue = "eyJ0ZXh0dXJlcyI6e319",
        skullTextureSignature = "c2lnbmF0dXJl",
        fireworkStarColorRgb = 0xABCDEF
    )
    return Warp(
        UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-03-04T05:06:07.123456789Z"),
        "Home's \"base\" - \u00fcn\u00efc\u00f6de \u2713", UUID.randomUUID(), Position3D(-1234, -64, 98765),
        "DIAMOND", meta, "OAK_LOG", WarpAccess.GLOBAL, UUID.randomUUID(),
        "ITEM|DIAMOND||5.0|", "XP|||3.0|60"
    )
}

internal fun simpleWarp(name: String = "w", groupId: UUID? = null, x: Int = 0): Warp =
    Warp(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), name, UUID.randomUUID(), Position3D(x, 64, 0),
        "LODESTONE", IconMeta(), "STONE", WarpAccess.PUBLIC, groupId)

/** Every stored field of a waystone, for comparing a saved one with the one read back. */
internal fun Warp.snapshot(): List<Any?> = listOf(
    id, playerId, creationTime, name, worldId, position, icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost
)
