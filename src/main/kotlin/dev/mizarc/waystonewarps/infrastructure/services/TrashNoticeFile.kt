package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.TrashNoticeStore
import java.io.File
import java.time.Instant
import java.util.Properties

/** Keeps the moment the trash list was last ignored in a small properties file in the plugin folder. */
class TrashNoticeFile(private val file: File) : TrashNoticeStore {
    override fun ignoredAt(): Instant? {
        if (!file.isFile) return null
        val properties = Properties()
        file.inputStream().use { properties.load(it) }
        val millis = properties.getProperty(KEY)?.trim()?.toLongOrNull() ?: return null
        return Instant.ofEpochMilli(millis)
    }

    override fun saveIgnoredAt(time: Instant) {
        file.parentFile?.mkdirs()
        val properties = Properties()
        properties.setProperty(KEY, time.toEpochMilli().toString())
        file.outputStream().use { properties.store(it, "Deleted waystones listed before this moment are left out of the startup message") }
    }

    private companion object {
        const val KEY = "ignored_at"
    }
}
