package dev.mizarc.waystonewarps.application.actions.teleport

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.domain.playerstate.PlayerState
import dev.mizarc.waystonewarps.infrastructure.persistence.playerstate.PlayerStateRepositoryMemory
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Player state is dropped on quit, but not while it holds a running teleport cooldown (that would skip the cooldown). */
class ReleasePlayerStateTest {
    private val now = 1_000_000L
    private val player = UUID.randomUUID()
    private val states = PlayerStateRepositoryMemory()
    private val attributes = TestAttributes()
    private val action = ReleasePlayerState(states, attributes)

    @Test
    fun aPlayerWithNoCooldownIsForgotten() {
        states.add(PlayerState(player))
        assertEquals(0L, action.onQuit(player, now))
        assertFalse(states.isExists(player))
    }

    @Test
    fun anExpiredCooldownIsForgotten() {
        attributes.teleportCooldown = 30
        states.add(PlayerState(player).also { it.lastTeleportTime = now - 31_000 })
        assertEquals(0L, action.onQuit(player, now))
        assertFalse(states.isExists(player))
    }

    @Test
    fun aRunningCooldownIsKeptAndTheTimeLeftIsReturned() {
        attributes.teleportCooldown = 30
        states.add(PlayerState(player).also { it.lastTeleportTime = now - 10_000; it.isTeleporting = true })
        assertEquals(20_000L, action.onQuit(player, now))
        val kept = assertNotNull(states.getById(player))
        assertFalse(kept.isTeleporting, "a teleport in progress is over once they leave")
    }

    @Test
    fun removeDropsTheKeptStateAfterwards() {
        attributes.teleportCooldown = 30
        states.add(PlayerState(player).also { it.lastTeleportTime = now })
        action.onQuit(player, now)
        assertTrue(states.isExists(player))
        action.remove(player)
        assertFalse(states.isExists(player))
    }

    @Test
    fun aPlayerWithoutAnyStateIsFine() {
        assertEquals(0L, action.onQuit(player, now))
    }
}
