package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/** Which JDBC driver to use. AUTO tries MySQL's first and falls back to MariaDB's. */
enum class DriverChoice { AUTO, MYSQL, MARIADB }

/** A driver found on the server, with the scheme its URLs use. */
internal class JdbcDriver(val className: String, val urlScheme: String) {
    val isMariaDb: Boolean get() = urlScheme == "mariadb"
}

internal object JdbcDrivers {
    val MYSQL = JdbcDriver("com.mysql.cj.jdbc.Driver", "mysql")
    val MARIADB = JdbcDriver("org.mariadb.jdbc.Driver", "mariadb")

    /** Picks the first wanted driver that [isAvailable] says exists. Throws a message the admin can act on. */
    fun resolve(choice: DriverChoice, isAvailable: (String) -> Boolean): JdbcDriver {
        val wanted = when (choice) {
            DriverChoice.AUTO -> listOf(MYSQL, MARIADB)
            DriverChoice.MYSQL -> listOf(MYSQL)
            DriverChoice.MARIADB -> listOf(MARIADB)
        }
        return wanted.firstOrNull { isAvailable(it.className) }
            ?: throw IllegalStateException(
                "No JDBC driver for ${choice.name} was found on this server " +
                    "(looked for ${wanted.joinToString { it.className }}). Waystones loads both from Maven Central at start-up, so check that the server can reach it. " +
                    "Try changing database.mysql.driver."
            )
    }
}

/** The validated `database.mysql` section of config.yml. Build one with [create]. */
class MySqlSettings private constructor(
    val host: String,
    val port: Int,
    val database: String,
    val username: String,
    val password: String,
    val tablePrefix: String,
    val useSsl: Boolean,
    val poolSize: Int,
    val driver: DriverChoice,
    val extraOptions: String,
    val importFromSqlite: Boolean
) {
    companion object {
        private val HOST = Regex("[A-Za-z0-9_.:\\[\\]-]+")
        private val DATABASE = Regex("[A-Za-z0-9_.-]{1,64}")
        private val OPTIONS = Regex("[A-Za-z0-9_.=&:/\\-%,+@]*")
        const val MIN_POOL_SIZE = 2
        const val MAX_POOL_SIZE = 32

        /** Throws [IllegalArgumentException] naming the config key that is wrong. */
        fun create(
            host: String?,
            port: Int,
            database: String?,
            username: String?,
            password: String?,
            tablePrefix: String?,
            useSsl: Boolean,
            poolSize: Int,
            driver: String?,
            extraOptions: String?,
            importFromSqlite: Boolean
        ): MySqlSettings {
            val cleanHost = host?.trim().orEmpty()
            require(cleanHost.isNotEmpty() && HOST.matches(cleanHost)) {
                "database.mysql.host must be a host name or IP address, not '${host ?: ""}'"
            }
            require(port in 1..65535) { "database.mysql.port must be between 1 and 65535, not $port" }
            val cleanDatabase = database?.trim().orEmpty()
            require(DATABASE.matches(cleanDatabase)) {
                "database.mysql.database must be 1-64 letters, digits, '_', '-' or '.', not '${database ?: ""}'"
            }
            val cleanUser = username?.trim().orEmpty()
            require(cleanUser.isNotEmpty()) { "database.mysql.username must be set" }
            val cleanPrefix = tablePrefix?.trim().orEmpty()
            require(Regex("[A-Za-z0-9_]{0,32}").matches(cleanPrefix)) {
                "database.mysql.table_prefix may only contain letters, digits and underscores (max 32), not '${tablePrefix ?: ""}'"
            }
            require(poolSize in MIN_POOL_SIZE..MAX_POOL_SIZE) {
                "database.mysql.pool_size must be between $MIN_POOL_SIZE and $MAX_POOL_SIZE, not $poolSize"
            }
            val choice = runCatching { DriverChoice.valueOf((driver ?: "AUTO").trim().uppercase()) }.getOrElse {
                throw IllegalArgumentException("database.mysql.driver must be AUTO, MYSQL or MARIADB, not '${driver ?: ""}'")
            }
            val cleanOptions = (extraOptions ?: "").trim().trimStart('?', '&')
            require(OPTIONS.matches(cleanOptions)) {
                "database.mysql.extra_url_options may only contain letters, digits and the characters _ . = & : / - % , + @"
            }
            return MySqlSettings(
                cleanHost, port, cleanDatabase, cleanUser, password ?: "", cleanPrefix,
                useSsl, poolSize, choice, cleanOptions, importFromSqlite
            )
        }
    }

    /**
     * The JDBC URL for [jdbcDriver]. The password never goes in here. Encryption without certificate checks is what
     * `use_ssl: true` gives; anything else the driver supports can be added through `extra_url_options`.
     */
    internal fun jdbcUrl(jdbcDriver: JdbcDriver): String {
        val options = LinkedHashMap<String, String>()
        options["sslMode"] = when {
            useSsl && jdbcDriver.isMariaDb -> "trust"
            useSsl -> "REQUIRED"
            jdbcDriver.isMariaDb -> "disable"
            else -> "DISABLED"
        }
        // A plain connection to a server that uses the default sha256 login cannot fetch the key otherwise
        if (!useSsl) options["allowPublicKeyRetrieval"] = "true"
        options["connectTimeout"] = "10000"
        // Without this a dropped network would leave the writer waiting forever instead of retrying
        options["socketTimeout"] = "30000"
        val query = options.entries.joinToString("&") { "${it.key}=${it.value}" } +
            if (extraOptions.isEmpty()) "" else "&$extraOptions"
        return "jdbc:${jdbcDriver.urlScheme}://$host:$port/$database?$query"
    }

    /** Safe to log: no password. */
    fun describe(): String = "$host:$port/$database as $username (table prefix '$tablePrefix')"
}
