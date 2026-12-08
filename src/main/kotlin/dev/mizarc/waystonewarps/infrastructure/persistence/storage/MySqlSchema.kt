package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.util.logging.Logger

/**
 * The MySQL/MariaDB schema.
 *
 * SQLite got its schema one migration at a time (see the `migrations` package). A new MySQL database has no history,
 * so it is created in one step at [BASELINE_VERSION], which is the schema SQLite migrations 0..8 end up with (and a new
 * database is then brought up to date by the later [MySqlMigration]s before anything is imported). The
 * baseline is frozen: never edit it. Every later schema change is a [MySqlMigration] (added to [MySqlMigrations])
 * next to its SQLite `MigrationN`, and `MySqlSchemaTest` fails if the two lists disagree on the latest version.
 */
internal object MySqlSchema {
    const val BASELINE_VERSION = 8

    private const val OPTIONS = "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"

    fun schemaVersionStatement(t: Tables): String =
        "CREATE TABLE IF NOT EXISTS ${t.schemaVersion} (version INT NOT NULL) $OPTIONS"

    /** Idempotent, so a start that stopped half way can simply run it again. Nullability mirrors the SQLite tables. */
    fun baselineStatements(t: Tables): List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS ${t.warps} (" +
            "id CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, creationTime VARCHAR(64) NOT NULL, name TEXT NULL, " +
            "worldId CHAR(36) NOT NULL, positionX INT NOT NULL, positionY INT NOT NULL, positionZ INT NOT NULL, " +
            "icon TEXT NULL, block TEXT NULL, iconMeta MEDIUMTEXT NULL, accessLevel VARCHAR(32) NOT NULL DEFAULT 'PUBLIC', " +
            "groupId CHAR(36) NULL, paidCost TEXT NULL, skinPaidCost TEXT NULL, " +
            "PRIMARY KEY (id)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.discoveries} (" +
            "warpId CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, discoveredTime VARCHAR(64) NULL, " +
            "lastVisitedTime VARCHAR(64) NULL, isFavourite INT NULL, " +
            "PRIMARY KEY (warpId, playerId)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.whitelist} (" +
            "warpId CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, creationTime VARCHAR(64) NOT NULL, " +
            "PRIMARY KEY (warpId, playerId)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.warpGroups} (" +
            "id CHAR(36) NOT NULL, name TEXT NOT NULL, createdBy CHAR(36) NOT NULL, icon TEXT NULL, " +
            "iconMeta MEDIUMTEXT NULL, PRIMARY KEY (id)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.warpCoOwners} (" +
            "warpId CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, PRIMARY KEY (warpId, playerId)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.notificationWarps} (" +
            "warpId CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, PRIMARY KEY (warpId, playerId)) $OPTIONS",
        "CREATE TABLE IF NOT EXISTS ${t.notificationModes} (" +
            "playerId CHAR(36) NOT NULL, mode VARCHAR(64) NOT NULL, PRIMARY KEY (playerId)) $OPTIONS"
    )
}

/**
 * One MySQL schema change. MySQL commits DDL (CREATE/ALTER) on its own, so a migration cannot be rolled back: write
 * it so that running it a second time is harmless (check information_schema before ALTER, use IF NOT EXISTS).
 */
interface MySqlMigration {
    val fromVersion: Int
    val toVersion: Int
    fun migrate(db: SqlDatabase)
}

/** MySQL migrations after the baseline (schema version 8), in order. Each has a SQLite twin with the same number. */
object MySqlMigrations {
    fun all(): List<MySqlMigration> = listOf(
        MySqlMigration9_AddCoOwnerPermissions(),
        MySqlMigration10_CreateAuditLog(),
        MySqlMigration11_CreateDeletedWarps(),
        MySqlMigration12_CreateUsageStats(),
        MySqlMigration13_CreateWarpPlayerUsage(),
    )
}

/**
 * Brings a MySQL database to the latest schema.
 *
 * The whole run holds a server-wide lock, so two servers starting at the same moment cannot both create or change
 * tables. A database with no version row is new: the baseline tables are created and, if there is an [importer],
 * it copies data in. The import and the version row are committed together, so an import that fails leaves the
 * database "new" and the next start tries again from the beginning.
 */
internal class MySqlSchemaMigrator(
    private val db: TransactionalSqlDatabase,
    private val migrations: List<MySqlMigration>,
    private val logger: Logger
) {
    fun migrateToLatest(importer: ((SqlDatabase) -> Unit)? = null) {
        val t = db.tables
        db.withLock(lockName(t), LOCK_TIMEOUT_SECONDS) {
            db.executeUpdate(MySqlSchema.schemaVersionStatement(t))
            val current = db.getFirstRow("SELECT version FROM ${t.schemaVersion} LIMIT 1")?.getInt("version")
            if (current == null) install(importer) else upgrade(current)
        }
    }

    private fun install(importer: ((SqlDatabase) -> Unit)?) {
        val t = db.tables
        logger.info("The MySQL database is new. Creating the tables.")
        for (sql in MySqlSchema.baselineStatements(t)) db.executeUpdate(sql)
        // The tables are still empty, so bring them to the newest layout first and the import writes straight into
        // the final columns. The migrations are safe to run again, so an import that fails (and is retried on the
        // next start, since the version row below is only written together with it) does no harm
        for (migration in chain(MySqlSchema.BASELINE_VERSION)) migration.migrate(db)
        db.inTransaction { tx ->
            importer?.invoke(tx)
            tx.executeUpdate("INSERT INTO ${t.schemaVersion} (version) VALUES (?)", latestVersion(migrations))
        }
    }

    private fun upgrade(current: Int) {
        val t = db.tables
        val latest = latestVersion(migrations)
        if (current > latest) {
            throw IllegalStateException("Database schema version $current is newer than supported version $latest")
        }
        if (current < MySqlSchema.BASELINE_VERSION) {
            throw IllegalStateException(
                "Database schema version $current is older than the oldest MySQL schema this plugin supports " +
                    "(${MySqlSchema.BASELINE_VERSION}). Was ${t.schemaVersion} edited by hand?"
            )
        }
        for (migration in chain(current)) {
            migration.migrate(db)
            db.executeUpdate("UPDATE ${t.schemaVersion} SET version=?", migration.toVersion)
            logger.info("Migrated the MySQL database to schema version ${migration.toVersion}.")
        }
    }

    /** The migrations that lead from [from] to the newest version, in order. Refuses a list with gaps or duplicates before anything runs. */
    private fun chain(from: Int): List<MySqlMigration> {
        val latest = latestVersion(migrations)
        val duplicates = migrations.groupBy { it.toVersion }.filterValues { it.size > 1 }
        if (duplicates.isNotEmpty()) {
            throw IllegalStateException("Duplicate MySQL migration toVersion values: ${duplicates.keys.sorted()}")
        }
        val byFromVersion = migrations.associateBy { it.fromVersion }
        val steps = mutableListOf<MySqlMigration>()
        var version = from
        while (version < latest) {
            val migration = byFromVersion[version]
                ?: throw IllegalStateException("Missing MySQL migration fromVersion=$version")
            if (migration.toVersion != version + 1) {
                throw IllegalStateException("Invalid MySQL migration chain: ${migration.fromVersion} -> ${migration.toVersion}")
            }
            steps += migration
            version = migration.toVersion
        }
        return steps
    }

    companion object {
        private const val LOCK_TIMEOUT_SECONDS = 60

        /** The newest schema version these migrations lead to (the baseline when there are none). */
        fun latestVersion(migrations: List<MySqlMigration>): Int =
            maxOf(MySqlSchema.BASELINE_VERSION, migrations.maxOfOrNull { it.toVersion } ?: 0)

        private fun lockName(t: Tables) = "waystones_${t.prefix}schema"
    }
}
