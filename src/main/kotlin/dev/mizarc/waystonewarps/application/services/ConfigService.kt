package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType

interface ConfigService {
    fun getPluginLanguage(): String
    fun getWarpLimit(): Int
    fun getTeleportTimer(): Int
    fun getTeleportCooldown(): Int

    /** The teleport cost settings for teleporting to the world with this name. A null name gets the defaults. */
    fun getTeleportCostSettings(worldName: String?): TeleportCostSettings

    /** If distances are measured in overworld-equivalent blocks, so travel in the nether and the end costs more. */
    fun isTeleportCostDimensionScaling(): Boolean
    fun getTeleportCostNetherMultiplier(): Double
    fun getTeleportCostEndMultiplier(): Double
    fun getMaximumWarpLimit(): Int
    fun getExtraWarpCostType(): CostType
    fun getExtraWarpCostItem(): String
    fun getExtraWarpCostItemModel(): String
    fun getExtraWarpCostStart(): Double
    fun getExtraWarpCostIncrease(): Double
    fun getExtraWarpCostScaleEvery(): Int
    fun getExtraWarpCostScaleMode(): ExtraCostScaleMode
    fun isExtraWarpCostRefund(): Boolean
    fun isExtraWarpCostMenu(): Boolean
    fun getPlatformReplaceBlocks(): Set<String>

    /** The skin used when a waystone's own skin no longer exists. The key of a skin in an enabled pack. */
    fun getDefaultSkin(): String
    fun allowWarpsMenuViaCompass(): Boolean
    fun allowWarpsMenuViaWaystone(): Boolean
    /** Whether taking damage cancels a teleport that is still counting down. */
    fun isTeleportCancelOnDamage(): Boolean = false

    /** Whether tame pets close to the player are taken along when they teleport. */
    fun isTeleportPets(): Boolean = false

    /** How far from the player (in blocks) a pet may be and still come along. */
    fun getTeleportPetsRadius(): Double = 8.0

    /** The most pets that follow one player in a single teleport. */
    fun getTeleportPetsMax(): Int = 5

    /** Whether mobs on the player's lead come along (only when [isTeleportPets] is on). */
    fun isTeleportLeashed(): Boolean = true

    /** Whether the mob the player is riding comes along, rider still on it (only when [isTeleportPets] is on). */
    fun isTeleportMounts(): Boolean = true

    /** Walking within this many blocks of an undiscovered waystone discovers it. 0 means only right-clicking does. */
    fun getDiscoveryProximityRadius(): Int = 0

    /** Seconds a player must wait between two skin changes or two renames. 0 means no limit. */
    fun getMenuActionCooldown(): Int = 0

    /** Whether changes to waystones are written to the audit log. */
    fun isAuditLogEnabled(): Boolean = true

    /** Audit entries older than this many days are deleted at startup. 0 keeps them for ever. */
    fun getAuditLogRetentionDays(): Int = 90

    /** The most audit entries kept (and held in memory). 0 means no limit in the database. */
    fun getAuditLogMaxEntries(): Int = 5000

    /**
     * How many days a deleted waystone waits in the trash to be restored. -1 keeps it for ever (the default), 0 turns
     * the trash off (nothing is kept).
     */
    fun getSoftDeleteDays(): Int = -1

    /**
     * Whether teleports to each waystone, and by each player, are counted (`usage_stats`). Read once at startup:
     * switching it on needs a restart.
     */
    fun isUsageStatsEnabled(): Boolean = true

    /**
     * What a co-owner may do right after the owner appoints them (`coowner_default_permissions`). Existing co-owners
     * are never changed by it. Everything when the option is missing, which is how co-owners worked before it existed.
     */
    fun getCoOwnerDefaultPermissions(): dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions =
        dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions.ALL

    /**
     * The one price every skin costs instead of what its pack says (`skins_global_price`), or null while the option is off
     * (or its values are unusable). A FREE cost makes every skin free. Read each time, so a reload switches it.
     */
    fun getAllSkinsPrice(): dev.mizarc.waystonewarps.domain.skins.SkinCost? = null

    /** Whether an owner may give a waystone to another player from the menu (`owner_transfer`). */
    fun isOwnerTransferEnabled(): Boolean = true

    /** Seconds between saves of the usage counters (`usage_flush_seconds`, 30 to 3600). Read once at startup. */
    fun getUsageFlushSeconds(): Int = 300

    /** Whether the console prints a reminder after startup when deleted waystones are waiting in the trash. */
    fun isTrashStartupNoticeEnabled(): Boolean = true

    /** Days without the owner (or any co-owner) showing up before a waystone counts as inactive. 0 turns the check off. */
    fun getInactiveOwnerDays(): Int = 0

    /** What the check does to an inactive waystone. */
    fun getInactiveOwnerAction(): InactiveAction = InactiveAction.FLAG

    /** The most waystones one REMOVE run deletes. 0 = no limit (the default). */
    fun getInactiveOwnerMaxRemovals(): Int = 0

    /** Owners (UUIDs or player names) whose waystones the inactive-owner check never touches. */
    fun getInactiveOwnerExempt(): List<String> = emptyList()

    fun hologramsEnabled(): Boolean
    fun worldNameEnabled(): Boolean
    fun bossBarEnabled(): Boolean
    fun warpGroupsEnabled(): Boolean
    /** The name of the group new waystones are put in, or blank for none. */
    fun getDefaultGroupName(): String = ""

    /** Names of worlds where waystones can't be created or used, lower case. Existing waystones there are kept. */
    fun getDisabledWorlds(): Set<String> = emptySet()

    /** Whether waystones are switched off in the world with this name (not case sensitive). */
    fun isWorldDisabled(worldName: String): Boolean =
        getDisabledWorlds().contains(worldName.trim().lowercase(java.util.Locale.ROOT))
    fun getWarpMoveRadius(): Double
}
