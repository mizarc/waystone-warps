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

    fun hologramsEnabled(): Boolean
    fun worldNameEnabled(): Boolean
    fun bossBarEnabled(): Boolean
    fun warpGroupsEnabled(): Boolean
    /** The name of the group new waystones are put in, or blank for none. */
    fun getDefaultGroupName(): String = ""
    fun getWarpMoveRadius(): Double
}
