package dev.mizarc.waystonewarps.infrastructure.persistence.storage;

/**
 * One row of a query result.
 *
 * This is written in Java on purpose: the types are "platform types" in Kotlin, exactly like the rows of the SQLite
 * library the repositories were written against, so reading a column needs no null handling in the repositories.
 * A SQL NULL comes back as null.
 */
public interface SqlRow {
    /** The text in [column], or null for SQL NULL. */
    String getString(String column);

    /** The number in [column], or null for SQL NULL. */
    Integer getInt(String column);
}
