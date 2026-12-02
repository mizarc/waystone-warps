package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import org.bukkit.configuration.file.FileConfiguration

class ConfigServiceBukkit(private val configSource: () -> FileConfiguration) : ConfigService {
    // Plugin code reads the config through here, so a reload is picked up straight away
    private val configFile: FileConfiguration get() = configSource()

    constructor(configFile: FileConfiguration) : this({ configFile })

    override fun getPluginLanguage(): String {
        return configFile.getString("plugin_language", "en").toString()
    }

    override fun getWarpLimit(): Int {
        return configFile.getInt("warp_limit", 3)
    }

    override fun getTeleportTimer(): Int {
        return configFile.getInt("teleport_timer", 5)
    }

    override fun getTeleportCooldown(): Int {
        return configFile.getInt("teleport_cooldown", 30)
    }

    override fun isTeleportCostEnabled(): Boolean {
        return configFile.getBoolean("teleport_cost", false)
    }

    override fun getTeleportCostType(): CostType {
        return runCatching {
            CostType.valueOf(configFile.getString("teleport_cost_type", "ITEM").toString())
        }.getOrDefault(CostType.ITEM)
    }

    override fun getTeleportCostItem(): String {
        return configFile.getString("teleport_cost_item", "ENDER_PEARL").toString()
    }

    override fun getTeleportCostItemModel(): String {
        return configFile.getString("teleport_cost_item_model", "").toString()
    }

    override fun getTeleportCostAmount(): Double {
        return configFile.getDouble("teleport_cost_amount", 3.0)
    }

    override fun isTeleportCostDistanceScaling(): Boolean {
        return configFile.getBoolean("teleport_cost_distance_scaling", true)
    }

    override fun getTeleportCostMin(): Int {
        return configFile.getInt("teleport_cost_min", 1)
    }

    override fun getTeleportCostMax(): Int {
        return configFile.getInt("teleport_cost_max", 30)
    }

    override fun getTeleportCostScaleDistance(): Double {
        return configFile.getDouble("teleport_cost_scale_distance", 10000.0)
    }

    override fun getMaximumWarpLimit(): Int {
        return configFile.getInt("maximum_warp_limit", 0)
    }

    override fun getExtraWarpCostType(): CostType {
        return runCatching {
            CostType.valueOf(configFile.getString("extra_warp_cost_type", "ITEM").toString().uppercase())
        }.getOrDefault(CostType.ITEM)
    }

    override fun getExtraWarpCostItem(): String {
        return configFile.getString("extra_warp_cost_item", "DIAMOND").toString()
    }

    override fun getExtraWarpCostItemModel(): String {
        return configFile.getString("extra_warp_cost_item_model", "").toString()
    }

    override fun getExtraWarpCostStart(): Double {
        return configFile.getDouble("extra_warp_cost_start", 5.0).coerceAtLeast(0.0)
    }

    override fun getExtraWarpCostIncrease(): Double {
        return configFile.getDouble("extra_warp_cost_increase", 1.2).coerceAtLeast(0.0)
    }

    override fun getExtraWarpCostScaleEvery(): Int {
        return configFile.getInt("extra_warp_cost_scale_every", 1).coerceAtLeast(0)
    }

    override fun getExtraWarpCostScaleMode(): ExtraCostScaleMode {
        return runCatching {
            ExtraCostScaleMode.valueOf(configFile.getString("extra_warp_cost_scale_mode", "ADDITIVE").toString().uppercase())
        }.getOrDefault(ExtraCostScaleMode.ADDITIVE)
    }

    override fun isExtraWarpCostRefund(): Boolean {
        return configFile.getBoolean("extra_warp_cost_refund", true)
    }

    override fun isExtraWarpCostMenu(): Boolean {
        return configFile.getBoolean("extra_warp_cost_menu", true)
    }

    override fun getPlatformReplaceBlocks(): Set<String> {
        return configFile.getStringList("platform_replace_blocks").toSet()
    }

    override fun getAllSkinTypes(): List<String> {
        return configFile.getConfigurationSection("waystone_skins")?.getKeys(false)?.toList() ?: emptyList()
    }

    override fun getStructureBlocks(blockType: String): List<String> {
        if (blockType !in getAllSkinTypes()) return emptyList()
        return configFile.getStringList("waystone_skins.$blockType")
    }

    override fun allowWarpsMenuViaCompass(): Boolean {
        return configFile.getBoolean("warps_menu_via_compass")
    }

    override fun allowWarpsMenuViaWaystone(): Boolean {
        return configFile.getBoolean("warps_menu_via_waystone")
    }

    override fun hologramsEnabled(): Boolean {
        return configFile.getBoolean("holograms_enabled")
    }

    override fun worldNameEnabled(): Boolean {
        return configFile.getBoolean("world_name_enabled")
    }

    override fun bossBarEnabled(): Boolean {
        return configFile.getBoolean("boss_bar_enabled", false)
    }

    override fun warpGroupsEnabled(): Boolean {
        return configFile.getBoolean("warp_groups_enabled", false)
    }

    override fun getWarpMoveRadius(): Double {
        return configFile.getDouble("warp_move_radius", 500.0)
    }
}
