package dev.mizarc.waystonewarps.infrastructure.persistence.storage

interface Storage<T> {
    val connection: T

    /** Flushes anything still buffered and releases resources. Called once when the plugin is disabled. */
    fun shutdown() {}
}
