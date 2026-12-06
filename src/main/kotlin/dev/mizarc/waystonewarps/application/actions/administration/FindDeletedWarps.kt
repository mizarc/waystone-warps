package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import java.util.UUID

/** Looks things up in the trash, for the admin commands. */
class FindDeletedWarps(private val repository: DeletedWarpRepository) {
    /** Everything in the trash, newest first. */
    fun all(): List<DeletedWarp> = repository.getAll()

    /** What [ownerId] owned when it was deleted, newest first. */
    fun byOwner(ownerId: UUID): List<DeletedWarp> = repository.getByOwner(ownerId)

    /** The result of looking an id up by its first characters. */
    sealed class IdMatch {
        data object None : IdMatch()
        data class Found(val entry: DeletedWarp) : IdMatch()
        data class Ambiguous(val count: Int) : IdMatch()
    }

    /** Finds the entry whose id starts with [typed]. Dashes and capitals are ignored; at least [MIN_LENGTH] characters. */
    fun byIdPrefix(typed: String): IdMatch {
        val prefix = typed.trim().lowercase().replace("-", "")
        if (prefix.length < MIN_LENGTH) return IdMatch.None
        val matches = repository.getAll().filter { it.id.toString().replace("-", "").startsWith(prefix) }
        return when (matches.size) {
            0 -> IdMatch.None
            1 -> IdMatch.Found(matches.first())
            else -> IdMatch.Ambiguous(matches.size)
        }
    }

    companion object {
        const val MIN_LENGTH = 4
    }
}
