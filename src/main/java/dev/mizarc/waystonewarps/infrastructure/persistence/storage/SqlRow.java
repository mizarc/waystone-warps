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

    /**
     * The whole number in [column] as a 64-bit value (counters and epoch milliseconds do not fit an Int), or null for
     * SQL NULL or a value that is not a number. The default reads the text of the column; the real rows override it.
     */
    default Long getLong(String column) {
        String text = getString(column);
        if (text == null) return null;
        try {
            return Long.valueOf(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
