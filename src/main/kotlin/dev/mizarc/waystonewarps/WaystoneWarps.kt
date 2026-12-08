package dev.mizarc.waystonewarps

import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.infrastructure.services.payment.PaymentServiceBukkit
import dev.mizarc.waystonewarps.infrastructure.services.payment.PendingRefundsYaml
import dev.mizarc.waystonewarps.application.services.PendingRefunds
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import co.aikar.commands.PaperCommandManager
import dev.mizarc.waystonewarps.api.WaystoneWarpsAPI
import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.actions.administration.ListInvalidWarps
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.coowner.OwnerTransferWarp
import dev.mizarc.waystonewarps.application.actions.administration.RemoveAllInvalidWarps
import dev.mizarc.waystonewarps.application.actions.administration.RemoveInvalidWarpsForWorld
import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverNearbyWarps
import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverWarp
import dev.mizarc.waystonewarps.application.actions.discovery.GetFavouritedWarpAccess
import dev.mizarc.waystonewarps.application.actions.teleport.LogPlayerMovement
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayerImmediately
import dev.mizarc.waystonewarps.application.actions.coowner.AddCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.coowner.RemoveCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.SetCoOwnerPermission
import dev.mizarc.waystonewarps.application.actions.notifications.CycleNotificationMode
import dev.mizarc.waystonewarps.application.actions.notifications.GetNotificationMode
import dev.mizarc.waystonewarps.application.actions.notifications.IsDiscoveryNotificationEnabled
import dev.mizarc.waystonewarps.application.actions.notifications.ToggleDiscoveryNotification
import dev.mizarc.waystonewarps.application.actions.world.BreakWarpBlock
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.actions.discovery.GetPlayerWarpAccess
import dev.mizarc.waystonewarps.application.actions.world.GetWarpAtPosition
import dev.mizarc.waystonewarps.application.actions.discovery.GetWarpPlayerAccess
import dev.mizarc.waystonewarps.application.actions.discovery.IsPlayerFavouriteWarp
import dev.mizarc.waystonewarps.application.actions.discovery.RevokeDiscovery
import dev.mizarc.waystonewarps.application.actions.discovery.ToggleFavouriteDiscovery
import dev.mizarc.waystonewarps.application.actions.groups.CreateWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.DeleteWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.application.actions.groups.RenameWarpGroup
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroup
import dev.mizarc.waystonewarps.application.actions.management.GetAllWarpSkins
import dev.mizarc.waystonewarps.application.actions.management.GetOwnedWarps
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpIcon
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpName
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpSkin
import dev.mizarc.waystonewarps.application.actions.whitelist.ToggleWhitelist
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.actions.world.AddAllDisplays
import dev.mizarc.waystonewarps.application.actions.teleport.ReleasePlayerState
import dev.mizarc.waystonewarps.application.actions.world.IsPositionInTeleportZone
import dev.mizarc.waystonewarps.application.actions.world.IsValidWarpBase
import dev.mizarc.waystonewarps.application.actions.world.MoveWarp
import dev.mizarc.waystonewarps.application.actions.world.RemoveAllDisplays
import dev.mizarc.waystonewarps.application.services.*
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.services.TownyService
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.domain.inactive.InactiveExemptions
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.audit.AuditLogRepository
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.trash.DeletedWarpRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.usage.UsageRepositorySQLite
import dev.mizarc.waystonewarps.application.actions.administration.FindDeletedWarps
import dev.mizarc.waystonewarps.application.actions.administration.RestoreWarp
import dev.mizarc.waystonewarps.application.actions.administration.InactiveWarpCleanup
import dev.mizarc.waystonewarps.infrastructure.services.AuditSearchRunner
import dev.mizarc.waystonewarps.infrastructure.services.ServerStatusService
import dev.mizarc.waystonewarps.infrastructure.services.InactiveCleanupRunner
import dev.mizarc.waystonewarps.infrastructure.services.PlayerActivityBukkit
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.infrastructure.persistence.audit.AuditLogRepositorySQLite
import dev.mizarc.waystonewarps.domain.playerstate.PlayerStateRepository
import dev.mizarc.waystonewarps.domain.warps.WarpGroupRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerAwareWhitelistRepository
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.domain.world.WorldService
import dev.mizarc.waystonewarps.infrastructure.config.ConfigMigrator
import dev.mizarc.waystonewarps.infrastructure.services.DisplayTags
import dev.mizarc.waystonewarps.infrastructure.services.SkinEffectPlayer
import dev.mizarc.waystonewarps.infrastructure.config.ConfigValidatorBukkit
import dev.mizarc.waystonewarps.infrastructure.services.Metrics
import dev.mizarc.waystonewarps.infrastructure.services.PlatformBlocksFile
import dev.mizarc.waystonewarps.infrastructure.services.SkinService
import dev.mizarc.waystonewarps.infrastructure.localization.PropertiesLocalizationProvider
import net.milkbowl.vault.chat.Chat
import org.bukkit.plugin.java.JavaPlugin
import dev.mizarc.waystonewarps.interaction.commands.ReloadCommand
import dev.mizarc.waystonewarps.interaction.commands.UpdateCommand
import dev.mizarc.waystonewarps.infrastructure.update.UpdateChecker
import dev.mizarc.waystonewarps.interaction.commands.WarpGroupsCommand
import dev.mizarc.waystonewarps.interaction.commands.WaystoneAdminCommand
import dev.mizarc.waystonewarps.interaction.commands.WarpMenuCommand
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.playerstate.PlayerStateRepositoryMemory
import dev.mizarc.waystonewarps.infrastructure.persistence.groups.WarpGroupRepositorySQLite
import dev.mizarc.waystonewarps.application.actions.groups.UpdateWarpGroupIcon
import dev.mizarc.waystonewarps.infrastructure.persistence.coowner.CoOwnerRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.notifications.DiscoveryNotificationRepositorySQLite
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SchemaMigrator
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlSettings
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlStorage
import dev.mizarc.waystonewarps.domain.warps.DefaultWarpGroup
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SQLiteStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.whitelist.WhitelistRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.services.*
import dev.mizarc.waystonewarps.infrastructure.integrations.IntegrationManager
import dev.mizarc.waystonewarps.infrastructure.integrations.IntegrationRegistry
import dev.mizarc.waystonewarps.infrastructure.integrations.plan.PlanLegacyEntry
import dev.mizarc.waystonewarps.infrastructure.integrations.worldguard.WorldGuardSupport
import dev.mizarc.waystonewarps.application.services.RegionFlag
import dev.mizarc.waystonewarps.application.services.RegionRules
import dev.mizarc.waystonewarps.application.services.SwitchableRegionRules
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.TeleportationServiceBukkit
import dev.mizarc.waystonewarps.infrastructure.services.TownyServiceBukkit
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.SchedulerServiceBukkit
import dev.mizarc.waystonewarps.interaction.commands.InvalidsCommand
import dev.mizarc.waystonewarps.interaction.commands.WarpCreateCommand
import dev.mizarc.waystonewarps.interaction.listeners.*
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.ExternalPlaceholders
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.localization.MessageTemplateResolver
import net.milkbowl.vault.economy.Economy
import org.bukkit.Bukkit
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.ServicePriority
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class WaystoneWarps: JavaPlugin() {
    companion object {
        lateinit var api: WaystoneWarpsAPI
            private set

        @JvmStatic
        fun getAPI(): WaystoneWarpsAPI = api

        private const val MAINTENANCE_FIRST_DELAY_TICKS = 20L * 60
        private const val MAINTENANCE_PERIOD_TICKS = 20L * 60 * 60 * 6
    }

    private var commandManager: PaperCommandManager? = null
    private lateinit var platformScheduler: PlatformScheduler
    private lateinit var metadata: Chat
    private var economy: Economy? = null
    private var townyService: TownyService? = null
    private var worldGroupService: WorldGroupService? = null
    private var integrationManager: IntegrationManager? = null

    /** The GitHub update checker; null before startup. `/ww update` uses it. */
    var updateChecker: UpdateChecker? = null
        private set

    /** The jar this plugin was loaded from, so the updater can name the new file the same. */
    val jarFile: File get() = file

    /** True for the one start that migrated a 1.9.0 config; the Plan integration takes it once (see [takePlanCleanup]). */
    private var planCleanupPending = false

    /** Returns true once, on the start that updated from 1.9.0: the old "Waystone Warps" Plan entry needs fixing. */
    fun takePlanCleanup(): Boolean {
        val pending = planCleanupPending
        planCleanupPending = false
        return pending
    }

    // Storage
    private lateinit var storage: Storage

    // Repositories
    internal lateinit var warpRepository: WarpRepository
    private lateinit var discoveryRepository: DiscoveryRepository
    private lateinit var playerStateRepository: PlayerStateRepository
    private lateinit var whitelistRepository: WhitelistRepository
    private lateinit var coOwnerRepository: CoOwnerRepository
    private lateinit var discoveryNotificationRepository: DiscoveryNotificationRepository
    private lateinit var warpGroupRepository: WarpGroupRepository
    private lateinit var auditLogRepository: AuditLogRepository
    private lateinit var deletedWarpRepository: DeletedWarpRepository
    private lateinit var usageRepository: UsageRepositorySQLite

    // Services
    private lateinit var movementMonitorService: MovementMonitorService
    private lateinit var playerAttributeService: PlayerAttributeService
    private lateinit var structureBuilderService: StructureBuilderService
    private lateinit var displayTags: DisplayTags
    private lateinit var addAllDisplays: AddAllDisplays
    private lateinit var teleportationService: TeleportationService
    private lateinit var structureParticleService: StructureParticleService
    private lateinit var playerParticleService: PlayerParticleService
    private lateinit var playerCountdownService: PlayerCountdownService
    private lateinit var worldService: WorldService
    private lateinit var hologramService: HologramService
    private lateinit var configService: ConfigService
    private lateinit var skinService: SkinService
    private lateinit var platformBlocksFile: PlatformBlocksFile
    private lateinit var paymentService: PaymentService
    private lateinit var pendingRefunds: PendingRefunds
    private lateinit var scheduler: SchedulerService
    private lateinit var warpEventPublisher: WarpEventPublisher
    private lateinit var playerLocaleService: PlayerLocaleService
    private lateinit var localizationProvider: LocalizationProvider
    private lateinit var messageProvider: PropertiesLocalizationProvider
    private lateinit var waystoneStats: WaystoneStatsService
    private lateinit var messageResolver: MessageTemplateResolver

    /** PlaceholderAPI's lookup for other plugins' placeholders; set while that integration runs, null otherwise. */
    @Volatile private var externalPlaceholders: ExternalPlaceholders? = null
    private lateinit var auditLog: AuditLog
    private lateinit var warpArchive: WarpArchive
    private lateinit var trashNotice: TrashNotice
    private lateinit var usageStats: UsageStatsService
    private var usageSaveTask: Task? = null
    private var metrics: Metrics? = null

    /** What region plugins (WorldGuard) say about waystones. Allows everything until that integration starts. */
    private val regionRules = SwitchableRegionRules()

    /** WorldGuard locks its flag registry when it enables, so the flags have to be registered this early. */
    override fun onLoad() {
        WorldGuardSupport.registerFlags { logger.warning(it) }
    }

    override fun onEnable() {
        // Runs the same way on Paper and Folia. On Folia, work is handed to the thread that owns what it touches
        platformScheduler = PlatformScheduler(this)
        if (platformScheduler.isFolia) {
            logger.info("Folia detected; waystone work will run on region threads.")
        }

        // Work around an upstream InventoryFramework bug (unfixed as of IF 0.12.0/master) where
        // its bundled Anvil GUI implementation for MC 26.1+ throws IllegalAccessError on
        // Slot.slot. Must run before any anvil-based menu (naming, renaming, search, etc.) can
        // possibly open. See dev.mizarc.waystonewarps.compat.anvil.FixedAnvilInventoryImpl.
        dev.mizarc.waystonewarps.compat.anvil.AnvilInventoryPatch.apply(logger)

        // Create plugin folder
        importDataFromPreviousFolder()
        if (!dataFolder.exists()) dataFolder.mkdir()

        // The config is read first because the storage settings are in it
        initialiseConfig()

        // Get storage type. A database that cannot be opened or brought up to date stops the plugin instead of
        // letting it run without saving, and never falls back to another database type
        val databaseType = (config.getString("database.type") ?: "SQLITE").trim().uppercase()
        val asyncWrites = config.getBoolean("database.async_writes", true)
        try {
            storage = when (databaseType) {
                "SQLITE" -> openSqliteStorage(asyncWrites)
                "MYSQL", "MARIADB" -> openMySqlStorage(asyncWrites)
                else -> throw IllegalArgumentException("database.type must be SQLITE or MYSQL, not '$databaseType'")
            }
        } catch (ex: Exception) {
            logger.severe("Failed to open the $databaseType database: ${ex.message}")
            ex.printStackTrace()
            server.pluginManager.disablePlugin(this)
            return
        }
        storage.sanitizeOrphans()

        // Get command manager. If it can't start on this server the admin reload command is still registered
        commandManager = try {
            PaperCommandManager(this)
        } catch (e: Throwable) {
            logger.warning("The command library could not start (${e.message}). Only /waystonewarps reload will be available.")
            null
        }

        // Initialise everything else
        // Language files must be on disk before the localization provider reads them in initialiseServices()
        initialiseLang()
        BedrockSupport.initialize(this)
        MenuIcons.load(this)
        initialiseVaultDependency()
        initialiseTownyDependency()
        initialiseMultiverseInventoriesDependency()
        initialiseRepositories()
        initialiseServices()
        registerDependencies()
        registerCommands()
        registerEvents()
        initialiseIntegrations()
        applyMessagePlaceholders()
        initialiseUpdateChecker()
        initialiseMetrics()
        addAllDisplays.execute()
        scheduleMaintenance()
        scheduleUsageSaves()
        // Worlds from other plugins may not exist yet, so the config is checked a couple of seconds after startup
        platformScheduler.runGlobalLater(40L) { validateConfig() }

        // Initialise API
        api = WaystoneWarpsAPI(warpRepository)
        server.servicesManager.register( WaystoneWarpsAPI::class.java, api, this, ServicePriority.Normal )

        for (warp in warpRepository.getAll()) {
            structureParticleService.spawnParticles(warp)
        }

        logger.info("WaystoneWarps has been Enabled")
    }

    /**
     * Housekeeping that repeats while the server runs: it starts a little after startup and then every six hours, on
     * the global thread (it touches no block, entity or player). It deletes trash entries past `soft_delete_days` and
     * runs the inactive-owner check (`inactive_owner_days`).
     */
    private fun scheduleMaintenance() {
        val inactiveRunner = org.koin.core.context.GlobalContext.get().get<InactiveCleanupRunner>()
        platformScheduler.runGlobalTimer(MAINTENANCE_FIRST_DELAY_TICKS, MAINTENANCE_PERIOD_TICKS) {
            try {
                val purged = warpArchive.purgeExpired()
                if (purged > 0) logger.info("Removed $purged expired waystone(s) from the trash.")
            } catch (e: Exception) {
                logger.warning("Cleaning up the trash failed: ${e.message}")
            }
            // Off by default (inactive_owner_days 0); the waystone and player data reads happen off the main thread
            try {
                inactiveRunner.runConfigured()
            } catch (e: Exception) {
                logger.warning("The inactive-owner check failed: ${e.message}")
            }
        }
    }

    /**
     * Saves the usage counters in the background (the counting itself never touches the database): on a repeating
     * async timer (`usage_flush_seconds`, the guarantee on both Paper and Folia), when the database writer runs a batch
     * anyway, and on world save. The last save happens in [onDisable]. Nothing is scheduled when the statistics are off.
     */
    private fun scheduleUsageSaves() {
        if (!usageStats.enabled) return
        val seconds = configService.getUsageFlushSeconds().toLong()
        usageSaveTask = platformScheduler.runAsyncTimer(seconds, seconds) {
            try {
                usageStats.flush()
            } catch (e: Exception) {
                logger.warning("Saving the usage statistics failed: ${e.message}")
            }
        }
        usageRepository.attachToWriter { usageStats.takeChangesIfDue() }
        server.pluginManager.registerEvents(UsageSaveListener(usageStats, platformScheduler), this)
    }

    /** The SQLite file in the plugin folder, migrated to the latest schema. */
    private fun openSqliteStorage(asyncWrites: Boolean): Storage {
        val migrations = SQLiteMigrations.all()
        val sqliteStorage = SQLiteStorage(
            this.dataFolder, this.logger, asyncWrites,
            backupMinHours = config.getInt("database.backup_min_hours", 6).coerceIn(0, 168),
            latestSchemaVersion = migrations.maxOf { it.toVersion }
        )
        // Assigned before migrating so onDisable still saves and closes it if a migration fails
        storage = sqliteStorage
        SchemaMigrator(db = sqliteStorage.idb, migrations = migrations).migrateToLatest()
        sqliteStorage.afterMigration()
        return sqliteStorage
    }

    /** A MySQL or MariaDB database from the `database.mysql` section of config.yml. */
    private fun openMySqlStorage(asyncWrites: Boolean): Storage {
        val section = "database.mysql."
        val settings = MySqlSettings.create(
            host = config.getString(section + "host"),
            port = config.getInt(section + "port", 3306),
            database = config.getString(section + "database"),
            username = config.getString(section + "username"),
            password = config.getString(section + "password"),
            tablePrefix = config.getString(section + "table_prefix", "waystones_"),
            useSsl = config.getBoolean(section + "use_ssl", false),
            poolSize = config.getInt(section + "pool_size", 4),
            driver = config.getString(section + "driver", "AUTO"),
            extraOptions = config.getString(section + "extra_url_options", ""),
            importFromSqlite = config.getBoolean(section + "import_from_sqlite", true)
        )
        return MySqlStorage.open(settings, this.dataFolder, this.logger, asyncWrites)
    }

    override fun onDisable() {
        metrics?.shutdown()
        integrationManager?.disableAll()
        updateChecker?.disable()
        // Folia can't edit blocks and entities from the shutdown thread. Leftover displays are cleared when the
        // waystones are spawned again on the next start instead.
        // The plugin may have been disabled part way through starting, so only use what was set up
        if (!platformScheduler.isFolia && ::warpRepository.isInitialized &&
            ::structureBuilderService.isInitialized && ::hologramService.isInitialized) {
            RemoveAllDisplays(warpRepository, structureBuilderService, hologramService).execute()
        }
        // The counters are saved first, so they are part of what the database writer saves before it stops
        usageSaveTask?.cancel()
        if (::usageStats.isInitialized) {
            try {
                usageStats.flushAll()
            } catch (e: Exception) {
                logger.warning("The usage statistics could not be saved: ${e.message}")
            }
        }
        // Saves any database writes that are still queued
        if (::storage.isInitialized) storage.shutdown()
        logger.info("WaystoneWarps has been Disabled")
    }

    private fun initialiseVaultDependency() {
        if (config.getBoolean("integrations.vault.enabled", true) && Bukkit.getPluginManager().getPlugin("Vault") != null) {
            server.servicesManager.getRegistration(Chat::class.java)?.let { metadata = it.provider }
            server.servicesManager.getRegistration(Economy::class.java)?.let {economy = it.provider}
            logger.info(Chat::class.java.toString())
        }
    }

    private fun initialiseTownyDependency() {
        if (config.getBoolean("integrations.towny.enabled", true) && Bukkit.getPluginManager().getPlugin("Towny") != null) {
            townyService = TownyServiceBukkit()
            logger.info("Towny detected; same-town warp travel will be free.")
        }
    }

    private fun initialiseMultiverseInventoriesDependency(){
        if (config.getBoolean("integrations.multiverse_inventories.enabled", true) &&
            Bukkit.getPluginManager().getPlugin("Multiverse-Inventories") != null) {
            worldGroupService = WorldGroupBukkitMultiverse(this)
            logger.info("Multiverse-Inventories detected; inter-world-group warps can be enabled")
        }
    }

    /**
     * The plugin used to be named WaystoneWarps, so its data lives in plugins/WaystoneWarps. A server that updates
     * to this name would otherwise start with an empty database and no waystones. When this plugin has no database
     * yet and the old folder has one, everything in it is copied over: the database, config.yml, icons.yml, language
     * overrides and so on. The old folder is left untouched. This runs before the config is loaded, so the copied
     * config.yml is then brought up to date by ConfigMigrator like any other old config. Files already in the new
     * folder are replaced, which is safe because there is no database there yet, so no waystone data exists.
     */
    private fun importDataFromPreviousFolder() {
        val previous = File(dataFolder.parentFile, "WaystoneWarps")
        if (previous.absoluteFile == dataFolder.absoluteFile) return
        if (File(dataFolder, "storage.sqlite").exists()) return
        if (!File(previous, "storage.sqlite").exists()) return
        try {
            previous.copyRecursively(dataFolder, overwrite = true)
            logger.info("Copied all data (database, config and other files) from plugins/WaystoneWarps to plugins/${dataFolder.name}.")
        } catch (e: IOException) {
            logger.severe("Could not copy data from plugins/WaystoneWarps: ${e.message}")
        }
    }

    private fun initialiseConfig() {
        val configFile = File(dataFolder, "config.yml")
        val versionBefore = if (configFile.isFile) YamlConfiguration.loadConfiguration(configFile).getInt("config_version", 0) else null
        planCleanupPending = PlanLegacyEntry.isNeeded(versionBefore)
        saveDefaultConfig()
        ConfigMigrator(this).run()
        getResource("config.yml")?.use { defaultConfigStream ->
            val sampleConfigFile = File(dataFolder, "sample-config.yml")
            try {
                Files.copy(defaultConfigStream, sampleConfigFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                logger.severe("Failed to copy config: ${e.message}")
            }
        } ?: logger.warning("Default config file not found in the plugin resources")
    }

    private fun initialiseRepositories() {
        warpRepository = WarpRepositorySQLite(storage)
        discoveryRepository = DiscoveryRepositorySQLite(storage)
        playerStateRepository = PlayerStateRepositoryMemory()
        coOwnerRepository = CoOwnerRepositorySQLite(storage)
        discoveryNotificationRepository = DiscoveryNotificationRepositorySQLite(storage)
        // Co-owners count as whitelisted everywhere, so private waystones stay usable by the people who help run them
        whitelistRepository = CoOwnerAwareWhitelistRepository(WhitelistRepositorySQLite(storage), coOwnerRepository)
        warpGroupRepository = WarpGroupRepositorySQLite(storage)
        val auditMemory = config.getInt("audit_log_max_entries", 5000).let { if (it <= 0) 5000 else it }
        auditLogRepository = AuditLogRepositorySQLite(storage, auditMemory)
        pruneAuditLog()
        deletedWarpRepository = DeletedWarpRepositorySQLite(storage)
        usageRepository = UsageRepositorySQLite(storage)
    }

    /** Deletes audit entries past `audit_log_retention_days` and beyond `audit_log_max_entries`. Runs once at startup. */
    private fun pruneAuditLog() {
        val days = config.getInt("audit_log_retention_days", 90)
        val cutoff = if (days > 0) java.time.Instant.now().minus(java.time.Duration.ofDays(days.toLong())) else null
        val keep = config.getInt("audit_log_max_entries", 5000).coerceAtLeast(0)
        try {
            auditLogRepository.prune(cutoff, keep)
        } catch (e: Exception) {
            logger.warning("The audit log could not be cleaned up: ${e.message}")
        }
    }

    private fun initialiseServices() {
        movementMonitorService = MovementMonitorServiceBukkit()
        skinService = SkinService(this, allPrice = { if (::configService.isInitialized) configService.getAllSkinsPrice() else null })
            .also { it.reload() }
        platformBlocksFile = PlatformBlocksFile(this).also { it.reload() }
        configService = ConfigServiceBukkit { config }.also { it.platformBlocksFile = platformBlocksFile }
        playerAttributeService = if (::metadata.isInitialized) {
            PlayerAttributeServiceVault(configService, metadata)
        } else {
            PlayerAttributeServiceSimple(configService)
        }
        displayTags = DisplayTags(this)
        structureBuilderService = StructureBuilderServiceBukkit(platformScheduler, configService, skinService, displayTags)
        scheduler = SchedulerServiceBukkit(platformScheduler)
        paymentService = PaymentServiceBukkit(economy)
        pendingRefunds = PendingRefundsYaml(File(dataFolder, "pending-refunds.yml"), logger)
        teleportationService = TeleportationServiceBukkit(
            playerAttributeService, configService, movementMonitorService, whitelistRepository,
            playerStateRepository, scheduler, paymentService, townyService, worldGroupService, platformScheduler,
            SkinEffectPlayer(skinService), regionRules
        )
        structureParticleService = StructureParticleServiceBukkit(platformScheduler, discoveryRepository, whitelistRepository)
        playerParticleService = PlayerParticleServiceBukkit(platformScheduler, playerAttributeService)
        hologramService = HologramServiceBukkit(platformScheduler, configService, displayTags) { x, y, z ->
            localizationProvider.getConsole(LocalizationKeys.HOLOGRAM_COORDINATES, x, y, z)
        }
        addAllDisplays = AddAllDisplays(warpRepository, structureBuilderService, hologramService)
        worldService = WorldServiceBukkit()
        warpEventPublisher = WarpEventPublisherBukkit()
        auditLog = AuditLogService(
            auditLogRepository, { configService.isAuditLogEnabled() },
            { Bukkit.getWorld(it)?.name ?: it.toString().take(8) },
            memoryLimit = config.getInt("audit_log_max_entries", 5000).let { if (it <= 0) 5000 else it }
        )
        warpArchive = WarpArchive(deletedWarpRepository, coOwnerRepository, whitelistRepository, discoveryRepository,
            { configService.getSoftDeleteDays() })
        trashNotice = TrashNotice(deletedWarpRepository, TrashNoticeFile(File(dataFolder, "trash-notice.properties")),
            { configService.isTrashStartupNoticeEnabled() })
        // Read once: switching the option on later would count from zero and save totals over the stored ones
        usageStats = UsageStatsService(usageRepository, configService.isUsageStatsEnabled(), logger)
        playerLocaleService = PlayerLocaleServicePaper()
        // One instance for everything (menus, countdown, listeners): reload and the placeholder resolver reach all of them
        messageProvider = PropertiesLocalizationProvider(configService, dataFolder, playerLocaleService)
        localizationProvider = messageProvider
        waystoneStats = WaystoneStatsService(
            warps = warpRepository,
            discoveries = discoveryRepository,
            usage = usageStats,
            limitProvider = { playerAttributeService.getWarpLimit(it) },
            defaultLimit = { configService.getWarpLimit() },
            nameOf = { Bukkit.getOfflinePlayer(it).name ?: it.toString().take(8) },
            worldNameOf = { Bukkit.getWorld(it)?.name ?: it.toString().take(8) },
            isPrimaryThread = { Bukkit.isPrimaryThread() }
        )
        // Own %waystones_*% always resolve; PlaceholderAPI's lookup is read when a message is built, so starting or
        // stopping that integration needs no new resolver
        messageResolver = MessageTemplateResolver(
            own = WaystonePlaceholders(waystoneStats),
            external = ExternalPlaceholders { playerId, token -> externalPlaceholders?.resolve(playerId, token) },
            isOnline = { Bukkit.getPlayer(it) != null }
        )
        playerCountdownService = PlayerCountdownServiceBukkit(platformScheduler, localizationProvider, playerAttributeService, configService)
    }

    /**
     * Starts every plugin integration that is switched on in `integrations:` and whose plugin is installed (the web
     * maps today). A broken one is logged and skipped; it never stops the plugin.
     */
    private fun initialiseIntegrations() {
        integrationManager = IntegrationManager(
            IntegrationRegistry.entries(this, warpRepository, regionRules, waystoneStats) { externalPlaceholders = it },
            isPluginInstalled = { name -> Bukkit.getPluginManager().getPlugin(name) != null },
            isEnabledInConfig = { key -> config.getBoolean("integrations.$key.enabled", true) },
            info = { logger.info(it) },
            warning = { logger.warning(it) }
        ).also { it.enableAll() }
    }

    /**
     * Anonymous usage numbers for bStats (plugin id 35925), off with `metrics.enabled: false` or the global bStats
     * switch. Read once at startup. Never runs for a development build, and a failure only logs.
     */
    private fun initialiseMetrics() {
        if (!config.getBoolean("metrics.enabled", true)) return
        if (pluginMeta.version.startsWith("0.0.0")) return
        metrics = try {
            Metrics(
                this,
                databaseType = { if (config.getString("database.type")?.trim()?.uppercase() == "SQLITE") "SQLite" else "MySQL" },
                language = { configService.getPluginLanguage() },
                integrations = { integrationManager?.activeNames().orEmpty() },
                bedrockFormsActive = { BedrockSupport.formsActive },
                waystoneCount = { warpRepository.getAll().size }
            ).takeIf { it.start() }
        } catch (e: Throwable) {
            logger.warning("Usage statistics (bStats) could not start: ${e.message}")
            null
        }
    }

    /**
     * Switches `%placeholder%` replacement in the plugin's own messages on or off (`integrations.placeholderapi.parse_messages`).
     * Own `%waystones_*%` work in messages whether or not PlaceholderAPI is installed or enabled.
     */
    private fun applyMessagePlaceholders() {
        val parse = config.getBoolean("integrations.placeholderapi.parse_messages", true)
        messageProvider.templateResolver = if (parse) messageResolver else null
    }

    private fun initialiseUpdateChecker() {
        updateChecker = try {
            UpdateChecker(this, localizationProvider).also { it.renameJarToVersion(); it.enable() }
        } catch (e: Throwable) {
            logger.warning("The update checker could not start: ${e.message}")
            null
        }
    }

    /**
     * Re-reads config.yml and the language files without restarting the server. Config values are read live, so
     * they apply straight away, and the web map and Bedrock integrations are set up again to pick up their options (Vault, Towny and
     * Multiverse-Inventories are read at startup only).
     *
     * @return true if everything reloaded.
     */
    fun reloadSettings(): Boolean {
        return try {
            ConfigMigrator(this).run()
            skinService.reload()
            platformBlocksFile.reload()
            initialiseLang()
            localizationProvider.reload()
            MenuIcons.load(this)
            BedrockSupport.initialize(this)
            integrationManager?.reload()
            applyMessagePlaceholders()
            updateChecker?.disable()
            initialiseUpdateChecker()
            validateConfig()
            true
        } catch (e: Exception) {
            logger.severe("Failed to reload settings: ${e.message}")
            false
        }
    }

    /** Logs problems in config.yml, one line each. */
    private fun validateConfig() {
        ConfigValidatorBukkit.run(config, skinService.catalog, warpGroupRepository.getAll(), logger)
    }

    fun initialiseLang() {
        val defaultLanguageFilenames = listOf(
            "en.properties"
        )

        // Move languages to the required folder and add readme for override instructions
        defaultLanguageFilenames.forEach { filename ->
            val resourcePathInJar = "lang/defaults/$filename"
            saveResource(resourcePathInJar, true)
        }
        saveResource("lang/overrides/README.txt", true)
    }

    private fun registerDependencies() {
        // Inside module { } the name `logger` is Koin's own logger, so the plugin's is captured here
        val pluginLogger = this.logger
        // True when waystones are switched off in the world (config `disabled_worlds`); read live, so reloads apply
        val worldDisabled: (UUID) -> Boolean = { id ->
            Bukkit.getWorld(id)?.name?.let { configService.isWorldDisabled(it) } == true
        }
        val unresolvedExemptions = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val repositories = module {
            single<WarpRepository> { warpRepository }
            single<DiscoveryRepository> { discoveryRepository }
            single<PlayerStateRepository> { playerStateRepository }
            single<WhitelistRepository> { whitelistRepository }
            single<CoOwnerRepository> { coOwnerRepository }
            single<DiscoveryNotificationRepository> { discoveryNotificationRepository }
            single<WarpGroupRepository> { warpGroupRepository }
            single<AuditLog> { auditLog }
            single<UsageStats> { usageStats }
            single<WaystoneStats> { waystoneStats }
            single<RegionRules> { regionRules }
            single<ServerStatus> {
                ServerStatusService(
                    databaseType = if (storage is SQLiteStorage) "SQLite" else "MySQL",
                    warps = warpRepository,
                    discoveries = discoveryRepository,
                    audit = auditLogRepository,
                    trash = deletedWarpRepository,
                    usage = usageStats,
                    writer = { ServerStatusService.writerStatus(storage.writer) },
                    backup = {
                        val newest = storage.lastBackup()
                        BackupStatus(storage is SQLiteStorage, newest?.name, newest?.time)
                    },
                    integrations = { integrationManager?.activeNames().orEmpty() },
                    update = { updateChecker?.status() ?: UpdateStatus(false, null, false, null) }
                )
            }
            single<ConfigService> { configService }
            single { skinService }
            single<SkinCatalogSource> { skinService }
            single<PaymentService> { paymentService }
            single<PendingRefunds> { pendingRefunds }
            single<SchedulerService> { scheduler }
            single<TeleportationService> { teleportationService }
            single<WarpEventPublisher> { warpEventPublisher }
            single<WorldGroupService?> { worldGroupService }
        }

        val actions = module {
            single { CalculateExtraWarpCost(warpRepository, playerAttributeService, configService) }
            single { RefundExtraWarpCost(paymentService, configService, pendingRefunds) }
            single { CreateWarp(warpRepository, structureBuilderService,
                discoveryRepository, structureParticleService, hologramService, warpEventPublisher,
                get(), paymentService,
                { MenuIcons.material("default.waystone_icon").name },
                {
                    if (!configService.warpGroupsEnabled()) null
                    else DefaultWarpGroup.resolve(configService.getDefaultGroupName(), warpGroupRepository.getAll())?.id
                },
                auditLog, isWorldDisabled = worldDisabled,
                regionAllows = { playerId, worldId, position ->
                    regionRules.allows(RegionFlag.CREATE, playerId, worldId, position.x, position.y, position.z)
                }) }
            single { GetWarpPlayerAccess(discoveryRepository) }
            single { GetPlayerWarpAccess(discoveryRepository, warpRepository, isHidden = { worldDisabled(it.worldId) }) }
            single { UpdateWarpIcon(warpRepository, warpEventPublisher, coOwnerRepository) }
            single { UpdateWarpName(warpRepository, hologramService, warpEventPublisher, coOwnerRepository, auditLog) }
            single { GetWarpAtPosition(warpRepository) }
            single { BreakWarpBlock(warpRepository, structureBuilderService,
                discoveryRepository, whitelistRepository, structureParticleService, hologramService, warpEventPublisher,
                coOwnerRepository, discoveryNotificationRepository, audit = auditLog, archive = warpArchive) }
            single { TeleportPlayerImmediately(teleportationService) }
            single { TeleportPlayer(teleportationService, playerAttributeService, playerParticleService, playerCountdownService,
                discoveryRepository, warpEventPublisher, get(), playerStateRepository, usageStats = usageStats)}
            single { LogPlayerMovement(movementMonitorService) }
            single { ReleasePlayerState(playerStateRepository, playerAttributeService) }
            single { DiscoverWarp(discoveryRepository, warpEventPublisher) }
            single { DiscoverNearbyWarps(warpRepository, discoveryRepository, whitelistRepository, coOwnerRepository, get<DiscoverWarp>(),
                canDiscover = { playerId, warp ->
                    regionRules.allows(RegionFlag.DISCOVER, playerId, warp.worldId, warp.position.x, warp.position.y, warp.position.z)
                }) }
            single { MoveWarp(warpRepository, structureBuilderService, structureParticleService, hologramService, warpEventPublisher, configService, coOwnerRepository, auditLog) }
            single { ToggleLock(warpRepository, warpEventPublisher, coOwnerRepository, hologramService, auditLog) }
            single { GetWhitelistedPlayers(whitelistRepository) }
            single { ToggleWhitelist(whitelistRepository, warpRepository, coOwnerRepository) }
            single { AddCoOwner(coOwnerRepository, warpRepository, discoveryRepository, auditLog,
                defaultPermissions = { configService.getCoOwnerDefaultPermissions() }) }
            single { GetCoOwnerPermissions(coOwnerRepository) }
            single { SetCoOwnerPermission(coOwnerRepository, warpRepository) }
            single { RemoveCoOwner(coOwnerRepository, warpRepository, discoveryNotificationRepository, auditLog) }
            single { ListCoOwners(coOwnerRepository) }
            single { ToggleDiscoveryNotification(discoveryNotificationRepository) }
            single { IsDiscoveryNotificationEnabled(discoveryNotificationRepository) }
            single { GetNotificationMode(discoveryNotificationRepository) }
            single { CycleNotificationMode(discoveryNotificationRepository) }
            single { RevokeDiscovery(discoveryRepository) }
            single { IsPositionInTeleportZone(warpRepository) }
            single { UpdateWarpSkin(warpRepository, structureBuilderService, skinService, paymentService, warpEventPublisher, pendingRefunds, auditLog) }
            single { IsValidWarpBase(skinService) }
            single { GetAllWarpSkins(skinService) }
            single { IsPlayerFavouriteWarp(discoveryRepository) }
            single { ToggleFavouriteDiscovery(discoveryRepository) }
            single { GetFavouritedWarpAccess(discoveryRepository, warpRepository, isHidden = { worldDisabled(it.worldId) }) }
            single { GetOwnedWarps(warpRepository) }
            single { ListInvalidWarps(warpRepository, worldService) }
            single { FindWarps(warpRepository) }
            single { DeleteWarp(warpRepository, structureBuilderService, discoveryRepository, whitelistRepository,
                structureParticleService, hologramService, warpEventPublisher, coOwnerRepository, discoveryNotificationRepository, auditLog, warpArchive) }
            single { FindDeletedWarps(deletedWarpRepository) }
            single { trashNotice }
            single { InactiveWarpCleanup(warpRepository, coOwnerRepository, discoveryRepository, get<DeleteWarp>(),
                get<RefundExtraWarpCost>(), hologramService, warpEventPublisher, auditLog,
                isOnline = { Bukkit.getPlayer(it) != null },
                exempt = {
                    val resolved = InactiveExemptions.resolve(configService.getInactiveOwnerExempt()) {
                        Bukkit.getOfflinePlayerIfCached(it)?.uniqueId
                    }
                    resolved.unresolved.filter { unresolvedExemptions.add(it) }.forEach {
                        pluginLogger.warning("inactive_owner_exempt: '$it' is not a UUID or a player name the server knows, so it is ignored.")
                    }
                    resolved.ids
                },
                maxRemovals = { configService.getInactiveOwnerMaxRemovals() }) }
            single { InactiveCleanupRunner(platformScheduler, get(), PlayerActivityBukkit(), configService, pluginLogger) }
            single { AuditSearchRunner(platformScheduler, auditLog, pluginLogger) }
            single { RestoreWarp(deletedWarpRepository, warpRepository, worldService, coOwnerRepository, whitelistRepository,
                discoveryRepository, warpGroupRepository, structureBuilderService, structureParticleService, hologramService,
                warpEventPublisher, auditLog) }
            single { TransferWarp(warpRepository, coOwnerRepository, discoveryRepository, warpEventPublisher, auditLog) }
            single { OwnerTransferWarp(warpRepository, coOwnerRepository, discoveryRepository, get<TransferWarp>(),
                enabled = { configService.isOwnerTransferEnabled() }) }
            single { RemoveAllInvalidWarps(warpRepository, worldService, discoveryRepository, whitelistRepository, coOwnerRepository, discoveryNotificationRepository, warpEventPublisher, auditLog) }
            single { RemoveInvalidWarpsForWorld(warpRepository, worldService, discoveryRepository, whitelistRepository, coOwnerRepository, discoveryNotificationRepository, warpEventPublisher, auditLog) }

            // Group actions
            single { CreateWarpGroup(warpGroupRepository) }
            single { DeleteWarpGroup(warpGroupRepository, warpRepository) }
            single { RenameWarpGroup(warpGroupRepository) }
            single { UpdateWarpGroupIcon(warpGroupRepository) }
            single { GetAllWarpGroups(warpGroupRepository) }
            single { AssignWarpGroup(warpRepository, warpGroupRepository, coOwnerRepository) }


            single<LocalizationProvider> { localizationProvider }
        }

        startKoin { modules(repositories, actions) }
    }

    private fun registerCommands() {
        val manager = commandManager
        if (manager != null) {
            try {
                manager.registerCommand(WarpMenuCommand())
                manager.registerCommand(InvalidsCommand())
                manager.registerCommand(WaystoneAdminCommand())
                manager.registerCommand(WarpCreateCommand())
                manager.registerCommand(WarpGroupsCommand())
                manager.registerCommand(ReloadCommand())
                manager.registerCommand(UpdateCommand())
                return
            } catch (e: Throwable) {
                logger.warning("The commands could not be registered (${e.message}). Only /waystonewarps reload will be available.")
            }
        }
        registerFallbackReloadCommand()
    }

    /** A plain Bukkit version of the reload command, for servers where the command library can't run. */
    private fun registerFallbackReloadCommand() {
        val plugin = this
        val command = object : org.bukkit.command.Command(
            "waystonewarps", "Waystone Warps admin commands", "/waystonewarps reload", listOf("ww")
        ) {
            override fun execute(sender: org.bukkit.command.CommandSender, commandLabel: String, args: Array<out String>): Boolean {
                if (args.isEmpty() || !args[0].equals("reload", ignoreCase = true)) {
                    sender.sendMessage(net.kyori.adventure.text.Component.text("Usage: /waystonewarps reload"))
                    return true
                }
                if (!sender.hasPermission("waystonewarps.admin.reload")) {
                    sender.sendMessage(net.kyori.adventure.text.Component.text("You don't have permission to do that.",
                        net.kyori.adventure.text.format.NamedTextColor.RED))
                    return true
                }
                val reloaded = plugin.reloadSettings()
                val key = if (reloaded) dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys.COMMAND_RELOAD_SUCCESS
                    else dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys.COMMAND_RELOAD_FAILED
                val message = if (sender is org.bukkit.entity.Player) {
                    plugin.localizationProvider.get(sender.uniqueId, key)
                } else {
                    plugin.localizationProvider.getConsole(key)
                }
                sender.sendMessage(net.kyori.adventure.text.Component.text(message,
                    if (reloaded) net.kyori.adventure.text.format.NamedTextColor.GREEN
                    else net.kyori.adventure.text.format.NamedTextColor.RED))
                return true
            }
        }
        server.commandMap.register("waystonewarps", command)
    }


    private fun registerEvents() {
        server.pluginManager.registerEvents(WaystoneInteractListener(configService), this)
        server.pluginManager.registerEvents(WaystoneDestructionListener(), this)
        server.pluginManager.registerEvents(PlayerMovementListener(), this)
        server.pluginManager.registerEvents(ProximityDiscoveryListener(configService, localizationProvider), this)
        server.pluginManager.registerEvents(PlayerDamageListener(configService), this)
        server.pluginManager.registerEvents(PlayerQuitListener(platformScheduler), this)
        server.pluginManager.registerEvents(WorldLoadListener(addAllDisplays), this)
        server.pluginManager.registerEvents(
            ChunkDisplayListener(platformScheduler, displayTags, warpRepository, addAllDisplays), this)
        server.pluginManager.registerEvents(MoveToolListener(), this)
        server.pluginManager.registerEvents(ToolRemovalListener(), this)
        server.pluginManager.registerEvents(TeleportZoneProtectionListener(), this)
        server.pluginManager.registerEvents(WarpItemListener(configService), this)
        server.pluginManager.registerEvents(WaystoneBaseInteractListener(), this)
        server.pluginManager.registerEvents(PendingRefundListener(), this)
        server.pluginManager.registerEvents(ServerBootListener(trashNotice, logger), this)
        server.pluginManager.registerEvents(
            DiscoveryNotificationListener(discoveryNotificationRepository, coOwnerRepository, warpRepository, localizationProvider),
            this
        )
    }
}
