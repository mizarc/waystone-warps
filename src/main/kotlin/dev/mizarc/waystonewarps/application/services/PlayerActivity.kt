package dev.mizarc.waystonewarps.application.services

import java.time.Instant
import java.util.UUID

/** When players were last on the server. The server already keeps this, so the plugin stores nothing of its own. */
interface PlayerActivity {
    /**
     * When [playerId] was last seen: now for someone who is online. Null when it is unknown (the server has never
     * recorded them), which callers must not read as "long ago".
     */
    fun lastSeen(playerId: UUID): Instant?
}
