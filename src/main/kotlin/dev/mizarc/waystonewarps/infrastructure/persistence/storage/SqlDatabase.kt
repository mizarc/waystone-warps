package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/** The SQL flavours the plugin speaks. Only what the repositories cannot write the same way in both is listed. */
enum class SqlDialect(
    /** Inserts a row, or does nothing if the primary key already exists. Used as `$insertIgnore INTO table ...`. */
    val insertIgnore: String,
    /** Appended after the closing bracket of a `CREATE TABLE`. SQLite has no storage engine or charset clause. */
    val tableOptions: String
) {
    SQLITE("INSERT OR IGNORE", ""),
    MYSQL("INSERT IGNORE", " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")
}

/**
 * The table names. [prefix] is empty for SQLite and the configured `table_prefix` for MySQL, so the plugin can share
 * a MySQL database with other plugins without clashing on names such as `warps` or `whitelist`.
 */
class Tables(val prefix: String = "") {
    init {
        require(PREFIX.matches(prefix)) { "Table prefix may only contain letters, digits and underscores (max 32), not '$prefix'" }
    }

    val schemaVersion = "${prefix}schema_version"
    val warps = "${prefix}warps"
    val discoveries = "${prefix}discoveries"
    val whitelist = "${prefix}whitelist"
    val warpGroups = "${prefix}warp_groups"
    val warpCoOwners = "${prefix}warp_coowners"
    val notificationWarps = "${prefix}discovery_notification_warps"
    val notificationModes = "${prefix}discovery_notification_modes"
    val auditLog = "${prefix}warp_audit_log"
    val deletedWarps = "${prefix}deleted_warps"
    val warpUsage = "${prefix}warp_usage"
    val playerUsage = "${prefix}player_usage"
    val warpPlayerUsage = "${prefix}warp_player_usage"

    companion object {
        private val PREFIX = Regex("[A-Za-z0-9_]{0,32}")
        val DEFAULT = Tables("")
    }
}

/**
 * What the repositories need from a database: queries, single statements and batches. Parameters may be UUIDs,
 * Instants, enums, booleans, numbers, strings or null; each implementation converts them for its driver.
 */
interface SqlDatabase {
    val tables: Tables
    val dialect: SqlDialect

    fun getResults(sql: String, vararg params: Any?): List<SqlRow>

    fun getFirstRow(sql: String, vararg params: Any?): SqlRow? = getResults(sql, *params).firstOrNull()

    /** Runs an INSERT, UPDATE, DELETE or DDL statement. Returns the number of rows changed. */
    fun executeUpdate(sql: String, vararg params: Any?): Int

    /** Runs the same statement once per row of [rows]. Returns how many rows were sent. */
    fun executeBatch(sql: String, rows: List<List<Any?>>): Int {
        for (row in rows) executeUpdate(sql, *row.toTypedArray())
        return rows.size
    }
}

/** A [SqlDatabase] that can group statements into one transaction and hold a server-wide lock. */
interface TransactionalSqlDatabase : SqlDatabase {
    /** Runs [block] on one connection. Everything it does is committed together, or undone if it throws. */
    fun <T> inTransaction(block: (SqlDatabase) -> T): T

    /** Runs [block] while holding the named lock, so two servers cannot change the schema at once. */
    fun <T> withLock(name: String, timeoutSeconds: Int, block: () -> T): T
}

/**
 * True when [table] already has [column]. Lets a migration add a column only once, so it can safely run again after a
 * start that stopped half way. MySQL asks `information_schema` for the database in use; SQLite (used by the tests that
 * run the MySQL code path) reads `PRAGMA table_info`.
 */
fun SqlDatabase.columnExists(table: String, column: String): Boolean = when (dialect) {
    SqlDialect.SQLITE -> getResults("PRAGMA table_info($table)").any { it.getString("name").equals(column, ignoreCase = true) }
    SqlDialect.MYSQL -> (getFirstRow(
        "SELECT COUNT(*) AS n FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
        table, column
    )?.getInt("n") ?: 0) > 0
}

/** Creates the index unless [table] already has one called [name]. MySQL has no `CREATE INDEX IF NOT EXISTS`. */
fun SqlDatabase.createIndexIfMissing(table: String, name: String, column: String) {
    when (dialect) {
        SqlDialect.SQLITE -> executeUpdate("CREATE INDEX IF NOT EXISTS $name ON $table ($column)")
        SqlDialect.MYSQL -> {
            val exists = (getFirstRow(
                "SELECT COUNT(*) AS n FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?",
                table, name
            )?.getInt("n") ?: 0) > 0
            if (!exists) executeUpdate("CREATE INDEX $name ON $table ($column)")
        }
    }
}
