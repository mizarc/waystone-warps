package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.sqlite.SQLiteDataSource

/**
 * The MySQL storage class runs imports and upgrades through JdbcSqlDatabase.inTransaction and loads big tables through
 * executeBatch. The transaction logic is plain JDBC, so a real (file based SQLite) database stands in for MySQL here.
 * GET_LOCK is MySQL only and is not covered.
 */
class JdbcTransactionTest {
    private val folder: File = Files.createTempDirectory("ww-jdbc").toFile()
    private val db = JdbcSqlDatabase(
        SQLiteDataSource().apply { url = "jdbc:sqlite:${File(folder, "test.sqlite").path}" },
        Tables("x_"),
        SqlDialect.SQLITE
    ).also { it.executeUpdate("CREATE TABLE items (name TEXT NOT NULL)") }

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun count(): Int? = db.getFirstRow("SELECT COUNT(*) AS n FROM items")?.getInt("n")

    @Test
    fun `a transaction commits everything it did and returns its result`() {
        val result = db.inTransaction { tx ->
            tx.executeUpdate("INSERT INTO items (name) VALUES (?)", "a")
            tx.executeUpdate("INSERT INTO items (name) VALUES (?)", "b")
            "done"
        }
        assertEquals("done", result)
        assertEquals(2, count())
    }

    @Test
    fun `a failing transaction undoes everything and rethrows`() {
        db.executeUpdate("INSERT INTO items (name) VALUES (?)", "before")
        assertFailsWith<IllegalStateException> {
            db.inTransaction { tx ->
                tx.executeUpdate("INSERT INTO items (name) VALUES (?)", "a")
                tx.executeUpdate("INSERT INTO items (name) VALUES (?)", "b")
                throw IllegalStateException("bad row")
            }
        }
        assertEquals(1, count(), "only the row from before the transaction is left")

        db.executeUpdate("INSERT INTO items (name) VALUES (?)", "after")
        assertEquals(2, count(), "the database still accepts writes after a rollback")
    }

    @Test
    fun `a statement the database rejects rolls the whole transaction back`() {
        assertFailsWith<java.sql.SQLException> {
            db.inTransaction { tx ->
                tx.executeUpdate("INSERT INTO items (name) VALUES (?)", "fine")
                tx.executeUpdate("INSERT INTO items (name) VALUES (?)", null as String?) // name is NOT NULL
            }
        }
        assertEquals(0, count())
    }

    @Test
    fun `batches bigger than one flush write every row`() {
        val rows = (1..1203).map { listOf<Any?>("item $it") }
        assertEquals(1203, db.executeBatch("INSERT INTO items (name) VALUES (?)", rows))
        assertEquals(1203, count())
        assertEquals("item 1203", db.getFirstRow("SELECT name FROM items WHERE name = ?", "item 1203")?.getString("name"))
    }

    @Test
    fun `an empty batch does nothing`() {
        assertEquals(0, db.executeBatch("INSERT INTO items (name) VALUES (?)", emptyList()))
        assertEquals(0, count())
    }
}
