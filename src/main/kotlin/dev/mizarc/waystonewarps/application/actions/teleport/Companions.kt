package dev.mizarc.waystonewarps.application.actions.teleport

import java.util.UUID
import kotlin.math.ceil

/**
 * Rules for the mobs that travel with a player besides tame pets (see [PetSelection]): mobs on the player's lead, and
 * the mob the player is riding. Pure, so the rules can be tested without a server.
 */
object LeashedSelection {
    /** Most leashed mobs moved in one teleport, whatever the config says. */
    const val MAX = 20

    /** @param heldByPlayer the lead is held by this player (not by a fence post or somebody else). */
    data class Candidate(val id: UUID, val distance: Double, val heldByPlayer: Boolean, val isBusy: Boolean)

    /** Mobs on the player's own lead that carry nobody and ride nothing, nearest first, at most [max]. */
    fun select(candidates: List<Candidate>, max: Int = MAX): List<UUID> {
        if (max <= 0) return emptyList()
        return candidates.filter { it.heldByPlayer && !it.isBusy }.sortedBy { it.distance }.take(max).map { it.id }
    }
}

object MountTransport {
    /** A mount wider than this (in blocks) is left behind: it would not fit the landing spot. */
    const val MAX_WIDTH = 2.0

    /** The tallest landing column that is prepared (mount plus rider). Taller mounts stay behind. */
    const val MAX_HEADROOM = 5

    /** Whole blocks of clear height a mount of [mountHeight] and its rider need, never less than the player's 2. */
    fun headroom(mountHeight: Double): Int = maxOf(2, ceil(mountHeight + 1.2).toInt())

    /**
     * Whether the mount the player sits on comes along. Only when the player is its only passenger (nobody else is
     * pulled through a waystone), it is alive, and it fits the landing spot.
     */
    fun mayCarry(otherPassengers: Int, width: Double, height: Double, isAlive: Boolean): Boolean =
        isAlive && otherPassengers == 0 && width <= MAX_WIDTH && headroom(height) <= MAX_HEADROOM
}

/** How long and how strongly a mob that has just arrived is protected. Same values the player gets. */
object ArrivalProtection {
    const val TICKS = 200
    const val AMPLIFIER = 4
}
