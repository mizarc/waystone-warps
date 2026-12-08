package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.lang.reflect.Proxy
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.ResultSetMetaData
import java.sql.Types
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JdbcSqlDatabaseTest {
    private enum class Mode { ALL, NEW }

    private fun recordingStatement(calls: MutableList<Pair<String, List<Any?>>>): PreparedStatement =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PreparedStatement::class.java)) { _, method, args ->
            calls.add(method.name to (args?.toList() ?: emptyList()))
            null
        } as PreparedStatement

    @Test
    fun `parameters are converted the way MySQL needs them`() {
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
        val time = Instant.parse("2026-01-02T03:04:05Z")
        Jdbc.bind(
            recordingStatement(calls),
            arrayOf<Any?>("text", id, time, Mode.NEW, true, false, 7, 8L, null, 1.5, StringBuilder("sb"))
        )
        assertEquals<List<Pair<String, List<Any?>>>>(
            listOf(
                "setString" to listOf(1, "text"),
                "setString" to listOf(2, "123e4567-e89b-12d3-a456-426614174000"),
                "setString" to listOf(3, "2026-01-02T03:04:05Z"),
                "setString" to listOf(4, "NEW"),
                "setInt" to listOf(5, 1),
                "setInt" to listOf(6, 0),
                "setInt" to listOf(7, 7),
                "setLong" to listOf<Any?>(8, 8L),
                "setNull" to listOf(9, Types.VARCHAR),
                "setDouble" to listOf(10, 1.5),
                "setString" to listOf(11, "sb")
            ),
            calls
        )
    }

    @Test
    fun `rows are read by column name without regard to case`() {
        val row = JdbcRow(mapOf("warpid" to "abc", "total" to 5L, "flag" to true, "bytes" to "xyz".toByteArray(), "nothing" to null))
        assertEquals("abc", row.getString("warpId"))
        assertEquals(5, row.getInt("TOTAL"))
        assertEquals(1, row.getInt("flag"))
        assertEquals("xyz", row.getString("bytes"))
        assertNull(row.getString("nothing"))
        assertNull(row.getInt("nothing"))
        assertNull(row.getString("missing"))
        assertEquals("5", row.getString("total"))
    }

    @Test
    fun `a numeric string can be read as a number`() {
        assertEquals(12, JdbcRow(mapOf("n" to " 12 ")).getInt("n"))
        assertNull(JdbcRow(mapOf("n" to "abc")).getInt("n"))
    }

    @Test
    fun `result sets are copied into rows`() {
        val labels = listOf("Id", "Name", "Count")
        val data = listOf(listOf<Any?>("a", "Alpha", 1), listOf<Any?>("b", null, 2L))
        var cursor = -1
        val meta = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ResultSetMetaData::class.java)) { _, method, args ->
            when (method.name) {
                "getColumnCount" -> labels.size
                "getColumnLabel" -> labels[(args!![0] as Int) - 1]
                else -> null
            }
        } as ResultSetMetaData
        val resultSet = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ResultSet::class.java)) { _, method, args ->
            when (method.name) {
                "getMetaData" -> meta
                "next" -> { cursor++; cursor < data.size }
                "getObject" -> data[cursor][(args!![0] as Int) - 1]
                else -> null
            }
        } as ResultSet

        val rows = Jdbc.readRows(resultSet)
        assertEquals(2, rows.size)
        assertEquals("a", rows[0].getString("id"))
        assertEquals("Alpha", rows[0].getString("name"))
        assertEquals(1, rows[0].getInt("count"))
        assertNull(rows[1].getString("name"))
        assertEquals(2, rows[1].getInt("count"))
    }

    @Test
    fun `table names carry the prefix`() {
        val t = Tables("ws_")
        assertEquals("ws_warps", t.warps)
        assertEquals("ws_warp_groups", t.warpGroups)
        assertEquals("ws_warp_coowners", t.warpCoOwners)
        assertEquals("ws_discovery_notification_warps", t.notificationWarps)
        assertEquals("ws_discovery_notification_modes", t.notificationModes)
        assertEquals("ws_schema_version", t.schemaVersion)
        assertEquals("warps", Tables.DEFAULT.warps)
        assertEquals("schema_version", Tables.DEFAULT.schemaVersion)
    }

    @Test
    fun `a table prefix that could break a statement is refused`() {
        assertFailsWith<IllegalArgumentException> { Tables("a b") }
        assertFailsWith<IllegalArgumentException> { Tables("x;") }
        assertTrue(Tables("a".repeat(32)).prefix.length == 32)
        assertFailsWith<IllegalArgumentException> { Tables("a".repeat(33)) }
    }

    @Test
    fun `dialects spell insert-ignore for their own database`() {
        assertEquals("INSERT OR IGNORE", SqlDialect.SQLITE.insertIgnore)
        assertEquals("INSERT IGNORE", SqlDialect.MYSQL.insertIgnore)
    }
}
