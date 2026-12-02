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
    fun getAllSkinTypes(): List<String>

    /** The skin used when a waystone's own skin no longer exists. The name of an entry in the skin list. */
    fun getDefaultSkin(): String
    fun getStructureBlocks(blockType: String): List<String>
    fun allowWarpsMenuViaCompass(): Boolean
    fun allowWarpsMenuViaWaystone(): Boolean
    fun hologramsEnabled(): Boolean
    fun worldNameEnabled(): Boolean
    fun bossBarEnabled(): Boolean
    fun warpGroupsEnabled(): Boolean
    fun getWarpMoveRadius(): Double
}
