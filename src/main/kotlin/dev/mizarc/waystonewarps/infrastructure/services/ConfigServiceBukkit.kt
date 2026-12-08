package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.application.services.TeleportCostSettings
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostParser
import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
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

    override fun getTeleportCostSettings(worldName: String?): TeleportCostSettings {
        val world = worldSection(worldName)

        // A world's own value wins when it sets one, otherwise the default at the top of the config is used
        fun <T : Any> pick(worldKey: String, defaultValue: T, read: (ConfigurationSection) -> T): T =
            world?.takeIf { it.contains(worldKey) }?.let(read) ?: defaultValue

        val type = runCatching {
            CostType.valueOf(configFile.getString("teleport_cost_type", "ITEM").toString().uppercase())
        }.getOrDefault(CostType.ITEM)

        return TeleportCostSettings(
            enabled = pick("enabled", configFile.getBoolean("teleport_cost", false)) { it.getBoolean("enabled") },
            type = pick("type", type) {
                runCatching { CostType.valueOf(it.getString("type").toString().uppercase()) }.getOrDefault(type)
            },
            item = pick("item", configFile.getString("teleport_cost_item", "ENDER_PEARL").toString()) {
                it.getString("item").toString()
            },
            itemModel = pick("item_model", configFile.getString("teleport_cost_item_model", "").toString()) {
                it.getString("item_model").toString()
            },
            amount = pick("amount", configFile.getDouble("teleport_cost_amount", 3.0)) { it.getDouble("amount") },
            distanceScaling = pick("distance_scaling", configFile.getBoolean("teleport_cost_distance_scaling", true)) {
                it.getBoolean("distance_scaling")
            },
            min = pick("min", configFile.getInt("teleport_cost_min", 1)) { it.getInt("min") },
            max = pick("max", configFile.getInt("teleport_cost_max", 30)) { it.getInt("max") },
            scaleDistance = pick("scale_distance", configFile.getDouble("teleport_cost_scale_distance", 10000.0)) {
                it.getDouble("scale_distance")
            }
        )
    }

    /** The settings section for a world under teleport_cost_worlds, matched by name without regard to case. */
    private fun worldSection(worldName: String?): ConfigurationSection? {
        if (worldName == null) return null
        val worlds = configFile.getConfigurationSection("teleport_cost_worlds") ?: return null
        val key = worlds.getKeys(false).firstOrNull { it.equals(worldName, ignoreCase = true) } ?: return null
        return worlds.getConfigurationSection(key)
    }

    override fun isTeleportCostDimensionScaling(): Boolean {
        return configFile.getBoolean("teleport_cost_dimension_scaling", false)
    }

    override fun getTeleportCostNetherMultiplier(): Double {
        return configFile.getDouble("teleport_cost_nether_multiplier", 8.0).takeIf { it > 0.0 } ?: 8.0
    }

    override fun getTeleportCostEndMultiplier(): Double {
        return configFile.getDouble("teleport_cost_end_multiplier", 16.0).takeIf { it > 0.0 } ?: 16.0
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

    /** Where the platform blocks are read from when config.yml points at a file (see [PlatformBlocksFile]). */
    @Volatile
    var platformBlocksFile: PlatformBlocksFile? = null

    override fun getPlatformReplaceBlocks(): Set<String> {
        // An old config.yml still holds the list itself; a new one names a file
        if (configFile.isList("platform_replace_blocks")) {
            return configFile.getStringList("platform_replace_blocks").toSet()
        }
        return platformBlocksFile?.blocks.orEmpty()
    }

    override fun getDefaultSkin(): String {
        return configFile.getString("default_waystone_skin", "SMOOTH_STONE").toString().trim()
    }

    override fun allowWarpsMenuViaCompass(): Boolean {
        return configFile.getBoolean("warps_menu_via_compass")
    }

    override fun allowWarpsMenuViaWaystone(): Boolean {
        return configFile.getBoolean("warps_menu_via_waystone")
    }

    override fun isTeleportCancelOnDamage(): Boolean {
        return configFile.getBoolean("teleport_cancel_on_damage", false)
    }

    override fun isTeleportPets(): Boolean {
        return configFile.getBoolean("teleport_pets", false)
    }

    override fun getTeleportPetsRadius(): Double {
        return configFile.getDouble("teleport_pets_radius", 8.0).coerceIn(1.0, 32.0)
    }

    override fun getTeleportPetsMax(): Int {
        return configFile.getInt("teleport_pets_max", 5).coerceIn(0, 20)
    }

    override fun isTeleportLeashed(): Boolean {
        return configFile.getBoolean("teleport_leashed", true)
    }

    override fun isTeleportMounts(): Boolean {
        return configFile.getBoolean("teleport_mounts", true)
    }

    override fun getDiscoveryProximityRadius(): Int {
        return configFile.getInt("discovery_proximity_radius", 0).coerceIn(0, 64)
    }

    override fun getMenuActionCooldown(): Int {
        return configFile.getInt("menu_action_cooldown", 0).coerceAtLeast(0)
    }

    override fun isAuditLogEnabled(): Boolean {
        return configFile.getBoolean("audit_log_enabled", true)
    }

    override fun getAuditLogRetentionDays(): Int {
        return configFile.getInt("audit_log_retention_days", 90).coerceAtLeast(0)
    }

    override fun getAuditLogMaxEntries(): Int {
        return configFile.getInt("audit_log_max_entries", 5000).coerceAtLeast(0)
    }

    override fun getSoftDeleteDays(): Int {
        return configFile.getInt("soft_delete_days", -1).coerceIn(-1, 3650)
    }

    override fun isUsageStatsEnabled(): Boolean {
        return configFile.getBoolean("usage_stats", true)
    }

    override fun getCoOwnerDefaultPermissions(): dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions {
        // Missing or not a list: everything (the config check reports a value that isn't a list)
        val names = configFile.getList("coowner_default_permissions") ?: return dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions.ALL
        return dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions.fromNames(names.map { it.toString() }).permissions
    }

    override fun getUsageFlushSeconds(): Int {
        return configFile.getInt("usage_flush_seconds", 300).coerceIn(30, 3600)
    }

    override fun isTrashStartupNoticeEnabled(): Boolean {
        return configFile.getBoolean("trash_startup_notice", true)
    }

    override fun getInactiveOwnerDays(): Int {
        return configFile.getInt("inactive_owner_days", 0).coerceIn(0, 36500)
    }

    override fun getInactiveOwnerAction(): InactiveAction {
        return InactiveAction.parse(configFile.getString("inactive_owner_action", "FLAG"))
    }

    override fun getInactiveOwnerMaxRemovals(): Int {
        return configFile.getInt("inactive_owner_max_removals", 0).coerceIn(0, 100000)
    }

    override fun getInactiveOwnerExempt(): List<String> {
        return configFile.getStringList("inactive_owner_exempt").map { it.trim() }.filter { it.isNotEmpty() }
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

    override fun getAllSkinsPrice(): SkinCost? {
        val section = configFile.getConfigurationSection("skins_global_price") ?: return null
        return SkinCostParser.parseAllPrice(
            enabled = section.getBoolean("enabled", false),
            costType = section.getString("cost_type"),
            cost = section.getString("cost"),
            amount = section.get("amount"),
            isItem = { name -> Material.getMaterial(name)?.let { it.isItem && !it.isAir } == true }
        )
    }

    override fun isOwnerTransferEnabled(): Boolean = configFile.getBoolean("owner_transfer", true)

    override fun warpGroupsEnabled(): Boolean {
        return configFile.getBoolean("warp_groups_enabled", false)
    }

    override fun getDisabledWorlds(): Set<String> {
        return configFile.getStringList("disabled_worlds")
            .map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
    }

    override fun getDefaultGroupName(): String {
        return configFile.getString("default_group", "")?.trim() ?: ""
    }

    override fun getWarpMoveRadius(): Double {
        return configFile.getDouble("warp_move_radius", 500.0)
    }
}
