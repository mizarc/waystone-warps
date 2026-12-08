package dev.mizarc.waystonewarps.application.services

import java.util.UUID

/** The region rules a server owner can set (WorldGuard flags today). */
enum class RegionFlag {
    /** A player placing a new waystone. */
    CREATE,

    /** A player teleporting to a waystone standing in the region. */
    USE,

    /** A player discovering a waystone standing in the region. */
    DISCOVER
}

/**
 * Asks whether a region protection plugin lets a player do something at a spot. Everything is allowed when no such
 * plugin runs, and an implementation must fail open: a broken plugin never locks players out of their waystones.
 */
interface RegionRules {
    fun allows(flag: RegionFlag, playerId: UUID, worldId: UUID, x: Int, y: Int, z: Int): Boolean
}

object AllowAllRegionRules : RegionRules {
    override fun allows(flag: RegionFlag, playerId: UUID, worldId: UUID, x: Int, y: Int, z: Int): Boolean = true
}

/** Lets the rules be swapped while the plugin runs (an integration starting, stopping or reloading). */
class SwitchableRegionRules : RegionRules {
    @Volatile
    var delegate: RegionRules = AllowAllRegionRules

    override fun allows(flag: RegionFlag, playerId: UUID, worldId: UUID, x: Int, y: Int, z: Int): Boolean =
        delegate.allows(flag, playerId, worldId, x, y, z)
}
