package dev.mizarc.waystonewarps.infrastructure.persistence

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Data that databases like to mangle: quotes, backslashes, wildcard characters, 4-byte characters (MySQL's old `utf8`
 * would drop them), colour codes, very long text, extreme numbers, odd timestamps and upper-case ids. Each value must
 * come back exactly from a brand new repository (so it really went through the database, not just the cache).
 */
abstract class HostileDataContract {
    protected lateinit var storage: Storage
    protected abstract fun createStorage(): Storage
    protected open fun closeStorage() {}

    @BeforeTest fun openStorage() { storage = createStorage() }
    @AfterTest fun closeIt() { closeStorage() }

    private fun reload() = WarpRepositorySQLite(storage)

    @Test
    fun awkwardNamesComeBackExactly() {
        val emoji = "\uD83D\uDE00\uD83C\uDFD7\uFE0F"
        val names = listOf(
            "it's", "say \"hi\"", "back\\slash", "100% _wild_", "trailing space ", "  leading space",
            "emoji $emoji", "caf\u00e9 \u00fcn\u00efc\u00f6de \u2713 \u65e5\u672c\u8a9e", "\u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70Orange \u00a7lbold",
            "line\nbreak\ttab", "'; DROP TABLE warps; --", "x".repeat(4_000),
            // 40 000 bytes: inside a MySQL TEXT column (64 KB), well past any VARCHAR(255)
            "\u00e9".repeat(20_000)
        )
        val saved = names.mapIndexed { i, name -> simpleWarp(name, x = i).also { WarpRepositorySQLite(storage).add(it) } }
        val fresh = reload()
        for (warp in saved) assertEquals(warp.name, fresh.getById(warp.id)?.name, "name '${warp.name.take(30)}' changed")
    }

    @Test
    fun aHugeIconMetaComesBackEqual() {
        val meta = IconMeta(strings = List(3_000) { "line $it " + "z".repeat(40) })
        val warp = simpleWarp("big").also { it.iconMeta = meta }
        WarpRepositorySQLite(storage).add(warp)
        assertEquals(meta, reload().getById(warp.id)?.iconMeta)
    }

    @Test
    fun extremeCoordinatesSurvive() {
        val warp = simpleWarp("edge").also { it.position = Position3D(Int.MIN_VALUE, -2048, Int.MAX_VALUE) }
        WarpRepositorySQLite(storage).add(warp)
        assertEquals(warp.position, reload().getById(warp.id)?.position)
    }

    @Test
    fun timestampsWithAndWithoutFractionsComeBackEqual() {
        val times = listOf(
            Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:00:00.5Z"),
            Instant.parse("2026-01-01T00:00:00.123456789Z"), Instant.EPOCH, Instant.parse("1969-12-31T23:59:59.999Z"),
            Instant.parse("2999-12-31T23:59:59Z")
        )
        val saved = times.mapIndexed { i, time ->
            Warp(UUID.randomUUID(), UUID.randomUUID(), time, "t$i", UUID.randomUUID(), Position3D(i, 64, 0), "LODESTONE", IconMeta(),
                "STONE", WarpAccess.PUBLIC).also { WarpRepositorySQLite(storage).add(it) }
        }
        val fresh = reload()
        for (warp in saved) assertEquals(warp.creationTime, fresh.getById(warp.id)?.creationTime)
    }

    @Test
    fun aUpperCaseIdInTheDatabaseIsStillTheSameWaystone() {
        val warp = simpleWarp("upper")
        WarpRepositorySQLite(storage).add(warp)
        val table = storage.connection.tables.warps
        storage.connection.executeUpdate("UPDATE $table SET id = UPPER(id), playerId = UPPER(playerId) WHERE id = ?", warp.id.toString())
        val back = reload().getById(warp.id)
        assertNotNull(back, "an upper-case id was not recognised")
        assertEquals(warp.playerId, back.playerId)
    }
}

class SqliteHostileDataTest : HostileDataContract() {
    private val db = SqliteTestDb()
    override fun createStorage(): Storage = db.open()
    override fun closeStorage() = db.close()
}

class PrefixedJdbcHostileDataTest : HostileDataContract() {
    private var jdbc: JdbcTestStorage? = null
    override fun createStorage(): Storage = JdbcTestStorage("ww_").also { jdbc = it }
    override fun closeStorage() { jdbc?.close() }
}

/** The same on a real MySQL or MariaDB server. Skipped unless `WW_TEST_MYSQL_HOST` is set. */
class RealMySqlHostileDataTest : HostileDataContract() {
    private var opened: RealMySql.Opened? = null
    override fun createStorage(): Storage = RealMySql.open().also { opened = it }.storage
    override fun closeStorage() { opened?.close() }
}
