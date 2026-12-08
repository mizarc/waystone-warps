package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import dev.mizarc.waystonewarps.application.services.RegionFlag

/**
 * The three region flags. `StateFlag(name, true)` means a region that does not set the flag allows the action, so
 * nothing changes until an admin writes `/rg flag <region> waystone-use deny`.
 * Only touch this class after checking that WorldGuard is installed (see [WorldGuardSupport]).
 */
object WorldGuardFlags {
    const val CREATE_NAME = "waystone-create"
    const val USE_NAME = "waystone-use"
    const val DISCOVER_NAME = "waystone-discover"

    @Volatile var create: StateFlag? = null
        private set
    @Volatile var use: StateFlag? = null
        private set
    @Volatile var discover: StateFlag? = null
        private set

    /** Registers (or adopts an already registered copy of) every flag. */
    fun register() {
        create = registerOne(CREATE_NAME)
        use = registerOne(USE_NAME)
        discover = registerOne(DISCOVER_NAME)
    }

    fun flagFor(flag: RegionFlag): StateFlag? = when (flag) {
        RegionFlag.CREATE -> create
        RegionFlag.USE -> use
        RegionFlag.DISCOVER -> discover
    }

    private fun registerOne(name: String): StateFlag? {
        val registry = WorldGuard.getInstance().flagRegistry
        return try {
            val flag = StateFlag(name, true)
            registry.register(flag)
            flag
        } catch (e: FlagConflictException) {
            // A reload or another plugin already registered that name: use that one if it is a state flag
            registry.get(name) as? StateFlag
        }
    }
}
