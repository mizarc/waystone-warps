package dev.mizarc.waystonewarps.application.actions.teleport

import dev.mizarc.waystonewarps.application.results.TeleportResult

/**
 * Every rule that decides whether a player may teleport to a waystone right now, in one place. The server side gathers
 * the facts (permissions, cooldown, funds) into an [Input] and this returns the first rule that is broken. Both the
 * instant teleport and the timed one use it, so they can never disagree.
 */
object TeleportChecks {
    data class Input(
        val hasTeleportPermission: Boolean,
        val cooldownSeconds: Long,
        val lastTeleportMillis: Long,
        val nowMillis: Long,
        val sameWorld: Boolean,
        val sameWorldGroup: Boolean,
        val hasInterworldGroupPermission: Boolean,
        val hasInterworldPermission: Boolean,
        val canAffordCost: Boolean,
        val warpIsPrivate: Boolean,
        val isOwner: Boolean,
        val isWhitelisted: Boolean,
        val hasPrivateBypass: Boolean
    )

    /** SUCCESS when every rule passes. */
    fun check(input: Input): TeleportResult {
        if (!input.hasTeleportPermission) return TeleportResult.PERMISSION_DENIED
        if (cooldownRemainingSeconds(input.cooldownSeconds, input.lastTeleportMillis, input.nowMillis) > 0) {
            return TeleportResult.ON_COOLDOWN
        }
        val worldAllowed = input.sameWorld ||
                (input.sameWorldGroup && input.hasInterworldGroupPermission) ||
                input.hasInterworldPermission
        if (!worldAllowed) return TeleportResult.INTERWORLD_PERMISSION_DENIED
        if (!input.canAffordCost) return TeleportResult.INSUFFICIENT_FUNDS
        if (input.warpIsPrivate && !input.isOwner && !input.isWhitelisted && !input.hasPrivateBypass) {
            return TeleportResult.LOCKED
        }
        return TeleportResult.SUCCESS
    }

    /** Whole seconds left on the cooldown, rounded up, or 0 when the player may teleport. */
    fun cooldownRemainingSeconds(cooldownSeconds: Long, lastTeleportMillis: Long, nowMillis: Long): Int {
        if (cooldownSeconds <= 0 || lastTeleportMillis <= 0L) return 0
        val cooldownMillis = cooldownSeconds * 1000L
        val elapsed = nowMillis - lastTeleportMillis
        if (elapsed >= cooldownMillis) return 0
        return ((cooldownMillis - elapsed) / 1000 + 1).toInt()
    }
}
