package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

/**
 * The decision behind [WorldGuardRegionRules], free of WorldGuard and Bukkit types so it is unit tested. The lookups come
 * in as lambdas and run in this order, each only when the earlier ones did not already allow: the flag (null = not
 * registered), the player (null = offline), the bypass permission, the world (null = unknown), then the region query.
 * Anything missing allows. Any Throwable allows too (fail open) and is reported through [warning] once.
 */
class RegionDecision(private val warning: (String) -> Unit) {
    @Volatile
    private var warned = false

    fun <F : Any, P : Any, W : Any> decide(
        flag: () -> F?,
        player: () -> P?,
        hasBypass: (P) -> Boolean,
        world: () -> W?,
        query: (F, P, W) -> Boolean
    ): Boolean {
        return try {
            val stateFlag = flag() ?: return true
            val who = player() ?: return true
            if (hasBypass(who)) return true
            val where = world() ?: return true
            query(stateFlag, who, where)
        } catch (e: Throwable) {
            if (!warned) {
                warned = true
                warning("WorldGuard region check failed, waystone flags are ignored: ${e.message ?: e}")
            }
            true
        }
    }
}
