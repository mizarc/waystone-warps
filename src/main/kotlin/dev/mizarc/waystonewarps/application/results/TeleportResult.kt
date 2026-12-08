package dev.mizarc.waystonewarps.application.results

enum class TeleportResult {
    SUCCESS,
    INSUFFICIENT_FUNDS,
    WORLD_NOT_FOUND,
    LOCKED,
    PERMISSION_DENIED,
    INTERWORLD_PERMISSION_DENIED,
    ON_COOLDOWN,
    /** A region rule (WorldGuard flag `waystone-use`) forbids using the destination waystone. */
    REGION_DENIED,
    FAILED
}