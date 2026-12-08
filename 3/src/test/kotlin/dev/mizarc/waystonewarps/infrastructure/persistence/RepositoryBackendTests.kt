package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The contract on the real SQLite path: SQLiteStorage, the library pool and the real migrations. */
class SqliteRepositoriesTest : RepositoryContractTest() {
    private val db = SqliteTestDb()
    override fun createStorage(): Storage = db.open()
    override fun closeStorage() = db.close()

    @Test
    fun asyncWritesReachTheDatabase() {
        val asyncDb = SqliteTestDb()
        try {
            val async = asyncDb.open(asyncWrites = true)
            val warp = simpleWarp("queued")
            WarpRepositorySQLite(async).add(warp)
            assertTrue(async.writer.flush(10_000), "the writer did not finish in time")
            assertEquals("queued", WarpRepositorySQLite(async).getById(warp.id)?.name)
        } finally {
            asyncDb.close()
        }
    }
}

/** The contract on the MySQL code path (plain JDBC, table prefix, MySQL column definitions). See [JdbcTestStorage]. */
class PrefixedJdbcRepositoriesTest : RepositoryContractTest() {
    private var jdbcStorage: JdbcTestStorage? = null
    override fun createStorage(): Storage = JdbcTestStorage("ww_").also { jdbcStorage = it }
    override fun closeStorage() { jdbcStorage?.close() }

    @Test
    fun everyTableCarriesThePrefix() {
        val names = storage.connection.getResults("SELECT name FROM sqlite_master WHERE type='table'").map { it.getString("name") }
        assertTrue(names.isNotEmpty() && names.all { it!!.startsWith("ww_") }, "unprefixed table in $names")
    }
}
