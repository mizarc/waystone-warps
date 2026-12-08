package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.services.StatusSnapshot
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Instant

/**
 * The lines of the admin status view (`/ww waystones status` and the menu), one message per topic. Pure: the wording
 * comes from the [text] function the caller gives (a language key and its arguments in, a message out), so this is
 * tested without a server. Every number is passed as a String, so none gets thousands separators.
 */
object StatusReport {
    /** A database error message longer than this is cut, so one line stays readable. */
    const val MAX_ERROR_LENGTH = 120

    fun lines(status: StatusSnapshot, text: (String, List<String>) -> String): List<String> {
        val lines = ArrayList<String>()
        val writer = status.writer

        lines += text(
            if (writer.async) LocalizationKeys.STATUS_DATABASE_ASYNC else LocalizationKeys.STATUS_DATABASE_SYNC,
            listOf(status.databaseType)
        )
        if (writer.async) {
            lines += text(LocalizationKeys.STATUS_WRITER, listOf(
                writer.queued.toString(), writer.statements.toString(), writer.batches.toString(),
                writer.lastBatchMillis.toString()
            ))
            lines += if (writer.lastErrorAt > 0) {
                val age = AgeText.format(Instant.ofEpochMilli(writer.lastErrorAt), status.now, text)
                text(LocalizationKeys.STATUS_WRITER_ERROR, listOf(shorten(writer.lastErrorMessage), age))
            } else {
                text(LocalizationKeys.STATUS_WRITER_NO_ERROR, emptyList())
            }
        }

        lines += text(LocalizationKeys.STATUS_COUNTS, listOf(
            status.waystones.toString(), status.discoveries.toString(), status.trashed.toString(),
            status.auditEntries.toString()
        ))

        lines += if (status.usageEnabled) {
            text(LocalizationKeys.STATUS_USAGE, listOf(
                status.usageWarpRows.toString(), status.usagePlayerRows.toString(), status.usageUnsaved.toString()
            ))
        } else {
            text(LocalizationKeys.STATUS_USAGE_OFF, emptyList())
        }

        val backup = status.backup
        lines += when {
            !backup.kept -> text(LocalizationKeys.STATUS_BACKUP_NOT_KEPT, emptyList())
            backup.name == null || backup.time == null -> text(LocalizationKeys.STATUS_BACKUP_NONE, emptyList())
            else -> text(LocalizationKeys.STATUS_BACKUP, listOf(backup.name, AgeText.format(backup.time, status.now, text)))
        }

        lines += if (status.integrations.isEmpty()) {
            text(LocalizationKeys.STATUS_INTEGRATIONS_NONE, emptyList())
        } else {
            text(LocalizationKeys.STATUS_INTEGRATIONS, listOf(status.integrations.joinToString(", ")))
        }

        val update = status.update
        lines += when {
            !update.enabled -> text(LocalizationKeys.STATUS_UPDATE_OFF, emptyList())
            update.availableVersion != null -> text(
                if (update.staged) LocalizationKeys.STATUS_UPDATE_STAGED else LocalizationKeys.STATUS_UPDATE_AVAILABLE,
                listOf(update.availableVersion)
            )
            update.lastFailure != null -> text(LocalizationKeys.STATUS_UPDATE_FAILED, listOf(shorten(update.lastFailure)))
            else -> text(LocalizationKeys.STATUS_UPDATE_NONE, emptyList())
        }
        return lines
    }

    private fun shorten(message: String?): String {
        val clean = (message ?: "unknown").replace('\n', ' ').replace('\r', ' ').trim().ifEmpty { "unknown" }
        return if (clean.length <= MAX_ERROR_LENGTH) clean else clean.take(MAX_ERROR_LENGTH - 3) + "..."
    }
}
