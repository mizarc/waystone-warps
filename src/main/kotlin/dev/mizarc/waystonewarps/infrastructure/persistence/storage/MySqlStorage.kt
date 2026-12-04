package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.io.File
import java.util.logging.Logger

/**
 * A MySQL or MariaDB database.
 *
 * Reads happen once at startup (the repositories keep everything in memory), and writes go through [writer]. With
 * async writes on, which is the default, a slow or briefly unreachable database never stalls a region thread:
 * writes are queued, retried, and saved in order.
 *
 * Do not point two running servers at the same database and table prefix. Each server keeps its own in-memory copy
 * and does not see the other's changes. Use a different `table_prefix` per server if they share a database.
 */
class MySqlStorage private constructor(
    private val dataSource: HikariDataSource,
    private val database: JdbcSqlDatabase,
    asyncWrites: Boolean,
    private val logger: Logger
) : Storage {
    override val connection: SqlDatabase get() = database
    override val writer: DatabaseWriter =
        DatabaseWriter(StatementRunner { sql, params -> database.executeUpdate(sql, *params) }, asyncWrites, logger)

    override fun sanitizeOrphans() = OrphanCleaner.run(database, logger)

    /** Saves the queued writes first, then closes the connections. */
    override fun shutdown() {
        writer.shutdown()
        runCatching { dataSource.close() }
            .onFailure { logger.warning("Could not close the MySQL connection pool: ${it.message}") }
    }

    companion object {
        /**
         * Connects, creates or upgrades the tables, and on a brand new database imports `storage.sqlite` when
         * [MySqlSettings.importFromSqlite] is on and the file exists. Throws with a message for the admin on failure.
         */
        fun open(settings: MySqlSettings, dataFolder: File, logger: Logger, asyncWrites: Boolean): MySqlStorage {
            val driver = JdbcDrivers.resolve(settings.driver) { isClassAvailable(it) }
            val dataSource = connect(settings, driver)
            try {
                val database = JdbcSqlDatabase(dataSource, Tables(settings.tablePrefix), SqlDialect.MYSQL)
                val sqliteFile = File(dataFolder, "storage.sqlite")
                var importer: ((SqlDatabase) -> Unit)? = null
                if (settings.importFromSqlite && sqliteFile.isFile && sqliteFile.length() > 0L) {
                    importer = { target -> SqliteImporter(sqliteFile, logger).importAll(target) }
                }
                MySqlSchemaMigrator(database, MySqlMigrations.all(), logger).migrateToLatest(importer)
                logger.info("Using the ${driver.urlScheme} database ${settings.describe()}.")
                return MySqlStorage(dataSource, database, asyncWrites, logger)
            } catch (e: Throwable) {
                runCatching { dataSource.close() }
                throw e
            }
        }

        private fun connect(settings: MySqlSettings, driver: JdbcDriver): HikariDataSource {
            val config = HikariConfig()
            config.jdbcUrl = settings.jdbcUrl(driver)
            config.driverClassName = driver.className
            config.username = settings.username
            config.password = settings.password
            config.poolName = "WaystoneWarps-MySQL"
            config.maximumPoolSize = settings.poolSize
            config.minimumIdle = 1
            config.connectionTimeout = 10_000L
            // Keeps idle connections from being dropped silently by a firewall or by the server's wait_timeout
            config.keepaliveTime = 300_000L
            return try {
                HikariDataSource(config)
            } catch (e: Exception) {
                throw IllegalStateException("Could not connect to the database ${settings.describe()}: ${rootMessage(e)}", e)
            }
        }

        private fun isClassAvailable(name: String): Boolean = try {
            Class.forName(name, false, MySqlStorage::class.java.classLoader)
            true
        } catch (e: ClassNotFoundException) {
            false
        } catch (e: LinkageError) {
            false
        }

        private fun rootMessage(error: Throwable): String {
            var current: Throwable = error
            var depth = 0
            while (current.cause != null && current.cause !== current && depth < 10) {
                current = current.cause!!
                depth++
            }
            return current.message ?: current.javaClass.simpleName
        }
    }
}
