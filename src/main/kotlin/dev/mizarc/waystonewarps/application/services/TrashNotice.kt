package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import java.time.Instant

/** Remembers when an admin last ignored the list of deleted waystones. */
interface TrashNoticeStore {
    /** When the list was last ignored, or null when it never was. */
    fun ignoredAt(): Instant?

    /** Remembers [time] as the moment the list was ignored. Throws when it cannot be saved. */
    fun saveIgnoredAt(time: Instant)
}

/**
 * The console message printed once after the server has started when deleted waystones are waiting in the trash.
 * Entries are never expired by default (`soft_delete_days: -1`), so the message is how an admin is reminded that the
 * trash exists. `/ww waystones trash ignore` hides the current list: the message only comes back when a waystone has
 * been deleted after that moment. `trash_startup_notice: false` turns the message off altogether.
 */
class TrashNotice(
    private val repository: DeletedWarpRepository,
    private val store: TrashNoticeStore,
    private val enabled: () -> Boolean,
    private val clock: () -> Instant = Instant::now
) {
    /** The entries deleted after the last ignore (all of them when the list was never ignored), newest first. */
    fun pending(): List<DeletedWarp> {
        val mark = try {
            store.ignoredAt()
        } catch (e: Exception) {
            null
        }
        return repository.getAll().filter { mark == null || it.deletedAt.isAfter(mark) }
    }

    /** The console lines to print at startup: empty when the notice is off or nothing is pending. */
    fun startupLines(): List<String> {
        if (!enabled()) return emptyList()
        val count = pending().size
        if (count == 0) return emptyList()
        return listOf(
            "$count deleted waystone(s) are waiting in the trash.",
            "Review them with /ww waystones trash and put one back with /ww waystones restore <id>.",
            "Run /ww waystones trash ignore to hide this message until another waystone is deleted, " +
                "or set trash_startup_notice to false in config.yml to turn it off."
        )
    }

    /**
     * Hides the entries that are in the trash now from the startup message. Returns how many there were, or null when
     * the choice could not be saved.
     */
    fun ignore(): Int? {
        val count = pending().size
        return try {
            store.saveIgnoredAt(clock())
            count
        } catch (e: Exception) {
            null
        }
    }
}
