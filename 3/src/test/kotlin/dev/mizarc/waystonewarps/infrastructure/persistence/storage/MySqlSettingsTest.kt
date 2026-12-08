package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MySqlSettingsTest {
    private fun settings(
        host: String? = "localhost",
        port: Int = 3306,
        database: String? = "waystones",
        username: String? = "ws",
        password: String? = "pw",
        prefix: String? = "waystones_",
        ssl: Boolean = false,
        pool: Int = 4,
        driver: String? = "AUTO",
        extra: String? = "",
        importData: Boolean = true
    ) = MySqlSettings.create(host, port, database, username, password, prefix, ssl, pool, driver, extra, importData)

    private fun message(block: () -> Unit): String = assertFailsWith<IllegalArgumentException> { block() }.message ?: ""

    @Test
    fun `valid settings are kept and trimmed`() {
        val s = settings(host = " db.example.com ", database = " ws ", username = " user ", prefix = " p_ ", driver = "mariadb")
        assertEquals("db.example.com", s.host)
        assertEquals("ws", s.database)
        assertEquals("user", s.username)
        assertEquals("p_", s.tablePrefix)
        assertEquals(DriverChoice.MARIADB, s.driver)
        assertEquals("pw", s.password)
    }

    @Test
    fun `an empty prefix and an IPv6 host are allowed`() {
        assertEquals("", settings(prefix = "").tablePrefix)
        assertEquals("[::1]", settings(host = "[::1]").host)
    }

    @Test
    fun `bad values are rejected with the config key in the message`() {
        assertTrue(message { settings(host = "") }.contains("database.mysql.host"))
        assertTrue(message { settings(host = null) }.contains("database.mysql.host"))
        assertTrue(message { settings(host = "a/b") }.contains("database.mysql.host"))
        assertTrue(message { settings(port = 0) }.contains("database.mysql.port"))
        assertTrue(message { settings(port = 70000) }.contains("database.mysql.port"))
        assertTrue(message { settings(database = "") }.contains("database.mysql.database"))
        assertTrue(message { settings(database = "a;drop") }.contains("database.mysql.database"))
        assertTrue(message { settings(username = " ") }.contains("database.mysql.username"))
        assertTrue(message { settings(prefix = "bad-prefix") }.contains("database.mysql.table_prefix"))
        assertTrue(message { settings(prefix = "a".repeat(33)) }.contains("database.mysql.table_prefix"))
        assertTrue(message { settings(pool = 1) }.contains("database.mysql.pool_size"))
        assertTrue(message { settings(pool = 33) }.contains("database.mysql.pool_size"))
        assertTrue(message { settings(driver = "postgres") }.contains("database.mysql.driver"))
        assertTrue(message { settings(extra = "a=b c") }.contains("database.mysql.extra_url_options"))
        assertTrue(message { settings(extra = "a=b;c") }.contains("database.mysql.extra_url_options"))
    }

    @Test
    fun `mysql url without ssl asks the driver to fetch the key`() {
        val url = settings().jdbcUrl(JdbcDrivers.MYSQL)
        assertEquals(
            "jdbc:mysql://localhost:3306/waystones?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectTimeout=10000&socketTimeout=30000",
            url
        )
    }

    @Test
    fun `mariadb url with ssl and extra options`() {
        val url = settings(host = "h", port = 3307, database = "db", ssl = true, extra = "?a=b&c=d").jdbcUrl(JdbcDrivers.MARIADB)
        assertEquals("jdbc:mariadb://h:3307/db?sslMode=trust&connectTimeout=10000&socketTimeout=30000&a=b&c=d", url)
    }

    @Test
    fun `the password is never part of the url or the description`() {
        val s = settings(password = "s3cret")
        assertTrue(!s.jdbcUrl(JdbcDrivers.MYSQL).contains("s3cret"))
        assertTrue(!s.describe().contains("s3cret"))
    }

    @Test
    fun `auto picks mysql first, then mariadb`() {
        assertEquals(JdbcDrivers.MYSQL, JdbcDrivers.resolve(DriverChoice.AUTO) { true })
        assertEquals(JdbcDrivers.MARIADB, JdbcDrivers.resolve(DriverChoice.AUTO) { it == JdbcDrivers.MARIADB.className })
    }

    @Test
    fun `a forced driver is not replaced by another`() {
        assertEquals(JdbcDrivers.MARIADB, JdbcDrivers.resolve(DriverChoice.MARIADB) { true })
        val error = assertFailsWith<IllegalStateException> {
            JdbcDrivers.resolve(DriverChoice.MYSQL) { it == JdbcDrivers.MARIADB.className }
        }
        assertTrue(error.message!!.contains("com.mysql.cj.jdbc.Driver"))
    }

    @Test
    fun `no driver at all is explained`() {
        val error = assertFailsWith<IllegalStateException> { JdbcDrivers.resolve(DriverChoice.AUTO) { false } }
        assertTrue(error.message!!.contains("database.mysql.driver"))
    }
}
