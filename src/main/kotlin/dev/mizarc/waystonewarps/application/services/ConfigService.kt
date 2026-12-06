package dev.mizarc.waystonewarps.application.services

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

    fun hologramsEnabled(): Boolean
    fun worldNameEnabled(): Boolean
    fun bossBarEnabled(): Boolean
    fun warpGroupsEnabled(): Boolean
    /** The name of the group new waystones are put in, or blank for none. */
    fun getDefaultGroupName(): String = ""
    fun getWarpMoveRadius(): Double
}
