package dev.mizarc.waystonewarps.domain.trash

import java.time.Instant
import java.util.UUID

/** Where deleted waystones wait to be restored. Reads come from memory; writes go to the database. */
interface DeletedWarpRepository {
    /** Keeps [entry]. A waystone that was deleted before (same id) is replaced by the newer entry. */
    fun add(entry: DeletedWarp)

    fun getById(id: UUID): DeletedWarp?

    /** Everything in the trash, newest first. */
    fun getAll(): List<DeletedWarp>

    /** What the player owned when it was deleted, newest first. */
    fun getByOwner(playerId: UUID): List<DeletedWarp>

    fun remove(id: UUID)

    /** Deletes the entries deleted before [cutoff]. Returns how many there were. */
    fun purgeOlderThan(cutoff: Instant): Int

    /** How many waystones are in the trash, for the admin status view. */
    fun count(): Int = getAll().size
}
