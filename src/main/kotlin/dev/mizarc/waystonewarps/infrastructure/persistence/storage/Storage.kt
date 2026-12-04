package dev.mizarc.waystonewarps.infrastructure.persistence.storage

interface Storage<T> {
    val connection: T

    /** Every INSERT, UPDATE and DELETE of the repositories goes through this. */
    val writer: DatabaseWriter

    /** Flushes anything still buffered and releases resources. Called once when the plugin is disabled. */
    fun shutdown() {}
}
