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
import dev.mizarc.waystonewarps.application.actions.administration.RemoveAllInvalidWarps
import dev.mizarc.waystonewarps.application.actions.administration.RemoveInvalidWarpsForWorld
import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverNearbyWarps
import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverWarp
import dev.mizarc.waystonewarps.application.actions.discovery.GetFavouritedWarpAccess
import dev.mizarc.waystonewarps.application.actions.teleport.LogPlayerMovement
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayerImmediately
import dev.mizarc.waystonewarps.application.actions.coowner.AddCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.coowner.RemoveCoOwner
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
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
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
import dev.mizarc.waystonewarps.infrastructure.services.SkinService
import dev.mizarc.waystonewarps.infrastructure.localization.PropertiesLocalizationProvider
import net.milkbowl.vault.chat.Chat
import org.bukkit.plugin.java.JavaPlugin
import dev.mizarc.waystonewarps.interaction.commands.ReloadCommand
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
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.TeleportationServiceBukkit
import dev.mizarc.waystonewarps.infrastructure.services.TownyServiceBukkit
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.SchedulerServiceBukkit
import dev.mizarc.waystonewarps.interaction.commands.InvalidsCommand
import dev.mizarc.waystonewarps.interaction.commands.WarpCreateCommand
import dev.mizarc.waystonewarps.interaction.listeners.*
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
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

class WaystoneWarps: JavaPlugin() {
    companion object {
        lateinit var api: WaystoneWarpsAPI
            private set

        @JvmStatic
        fun getAPI(): WaystoneWarpsAPI = api
    }

    private var commandManager: PaperCommandManager? = null
    private lateinit var platformScheduler: PlatformScheduler
    private lateinit var metadata: Chat
    private var economy: Economy? = null
    private var townyService: TownyService? = null
    private var worldGroupService: WorldGroupService? = null
    private var blueMapIntegration: BlueMapIntegration? = null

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
    private lateinit var paymentService: PaymentService
    private lateinit var pendingRefunds: PendingRefunds
    private lateinit var scheduler: SchedulerService
    private lateinit var warpEventPublisher: WarpEventPublisher
    private lateinit var playerLocaleService: PlayerLocaleService
    private lateinit var localizationProvider: LocalizationProvider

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
        initialiseBlueMapIntegration()
        addAllDisplays.execute()

        // Initialise API
        api = WaystoneWarpsAPI(warpRepository)
        server.servicesManager.register( WaystoneWarpsAPI::class.java, api, this, ServicePriority.Normal )

        for (warp in warpRepository.getAll()) {
            structureParticleService.spawnParticles(warp)
        }

        logger.info("WaystoneWarps has been Enabled")
    }

    /** The SQLite file in the plugin folder, migrated to the latest schema. */
    private fun openSqliteStorage(asyncWrites: Boolean): Storage {
        val sqliteStorage = SQLiteStorage(this.dataFolder, this.logger, asyncWrites)
        // Assigned before migrating so onDisable still saves and closes it if a migration fails
        storage = sqliteStorage
        SchemaMigrator(db = sqliteStorage.idb, migrations = SQLiteMigrations.all()).migrateToLatest()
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
        blueMapIntegration?.disable()
        // Folia can't edit blocks and entities from the shutdown thread. Leftover displays are cleared when the
        // waystones are spawned again on the next start instead.
        // The plugin may have been disabled part way through starting, so only use what was set up
        if (!platformScheduler.isFolia && ::warpRepository.isInitialized &&
            ::structureBuilderService.isInitialized && ::hologramService.isInitialized) {
            RemoveAllDisplays(warpRepository, structureBuilderService, hologramService).execute()
        }
        // Saves any database writes that are still queued
        if (::storage.isInitialized) storage.shutdown()
        logger.info("WaystoneWarps has been Disabled")
    }

    private fun initialiseVaultDependency() {
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            server.servicesManager.getRegistration(Chat::class.java)?.let { metadata = it.provider }
            server.servicesManager.getRegistration(Economy::class.java)?.let {economy = it.provider}
            logger.info(Chat::class.java.toString())
        }
    }

    private fun initialiseTownyDependency() {
        if (Bukkit.getPluginManager().getPlugin("Towny") != null) {
            townyService = TownyServiceBukkit()
            logger.info("Towny detected; same-town warp travel will be free.")
        }
    }

    private fun initialiseMultiverseInventoriesDependency(){
        if (Bukkit.getPluginManager().getPlugin("Multiverse-Inventories") != null) {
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
    }

    private fun initialiseServices() {
        movementMonitorService = MovementMonitorServiceBukkit()
        skinService = SkinService(this).also { it.reload() }
        configService = ConfigServiceBukkit { config }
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
            SkinEffectPlayer(skinService)
        )
        structureParticleService = StructureParticleServiceBukkit(platformScheduler, discoveryRepository, whitelistRepository)
        playerParticleService = PlayerParticleServiceBukkit(platformScheduler, playerAttributeService)
        hologramService = HologramServiceBukkit(platformScheduler, configService, displayTags) { x, y, z ->
            localizationProvider.getConsole(LocalizationKeys.HOLOGRAM_COORDINATES, x, y, z)
        }
        addAllDisplays = AddAllDisplays(warpRepository, structureBuilderService, hologramService)
        worldService = WorldServiceBukkit()
        warpEventPublisher = WarpEventPublisherBukkit()
        playerLocaleService = PlayerLocaleServicePaper()
        localizationProvider = PropertiesLocalizationProvider(configService, dataFolder, PlayerLocaleServicePaper())
        playerCountdownService = PlayerCountdownServiceBukkit(platformScheduler, localizationProvider, playerAttributeService, configService)
    }

    private fun initialiseBlueMapIntegration() {
        if (config.getBoolean("bluemap.enabled", true) && Bukkit.getPluginManager().getPlugin("BlueMap") != null) {
            blueMapIntegration = try {
                BlueMapIntegration(this, warpRepository).also { it.enable() }
            } catch (e: Throwable) {
                logger.warning("BlueMap was found but the waystone markers could not start: ${e.message}")
                null
            }
            if (blueMapIntegration != null) logger.info("BlueMap detected; waystone markers enabled.")
        }
    }

    /**
     * Re-reads config.yml and the language files without restarting the server. Config values are read live, so
     * they apply straight away, and the BlueMap and Bedrock integrations are set up again to pick up their options.
     *
     * @return true if everything reloaded.
     */
    fun reloadSettings(): Boolean {
        return try {
            ConfigMigrator(this).run()
            skinService.reload()
            initialiseLang()
            localizationProvider.reload()
            MenuIcons.load(this)
            BedrockSupport.initialize(this)
            blueMapIntegration?.disable()
            blueMapIntegration = null
            initialiseBlueMapIntegration()
            true
        } catch (e: Exception) {
            logger.severe("Failed to reload settings: ${e.message}")
            false
        }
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
        val repositories = module {
            single<WarpRepository> { warpRepository }
            single<DiscoveryRepository> { discoveryRepository }
            single<PlayerStateRepository> { playerStateRepository }
            single<WhitelistRepository> { whitelistRepository }
            single<CoOwnerRepository> { coOwnerRepository }
            single<DiscoveryNotificationRepository> { discoveryNotificationRepository }
            single<WarpGroupRepository> { warpGroupRepository }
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
                }) }
            single { GetWarpPlayerAccess(discoveryRepository) }
            single { GetPlayerWarpAccess(discoveryRepository, warpRepository) }
            single { UpdateWarpIcon(warpRepository, warpEventPublisher, coOwnerRepository) }
            single { UpdateWarpName(warpRepository, hologramService, warpEventPublisher, coOwnerRepository) }
            single { GetWarpAtPosition(warpRepository) }
            single { BreakWarpBlock(warpRepository, structureBuilderService,
                discoveryRepository, whitelistRepository, structureParticleService, hologramService, warpEventPublisher,
                coOwnerRepository, discoveryNotificationRepository) }
            single { TeleportPlayerImmediately(teleportationService) }
            single { TeleportPlayer(teleportationService, playerAttributeService, playerParticleService, playerCountdownService,
                discoveryRepository, warpEventPublisher, get(), playerStateRepository)}
            single { LogPlayerMovement(movementMonitorService) }
            single { ReleasePlayerState(playerStateRepository, playerAttributeService) }
            single { DiscoverWarp(discoveryRepository, warpEventPublisher) }
            single { DiscoverNearbyWarps(warpRepository, discoveryRepository, whitelistRepository, coOwnerRepository, get<DiscoverWarp>()) }
            single { MoveWarp(warpRepository, structureBuilderService, structureParticleService, hologramService, warpEventPublisher, configService, coOwnerRepository) }
            single { ToggleLock(warpRepository, warpEventPublisher, coOwnerRepository, hologramService) }
            single { GetWhitelistedPlayers(whitelistRepository) }
            single { ToggleWhitelist(whitelistRepository, warpRepository, coOwnerRepository) }
            single { AddCoOwner(coOwnerRepository, warpRepository, discoveryRepository) }
            single { RemoveCoOwner(coOwnerRepository, warpRepository, discoveryNotificationRepository) }
            single { ListCoOwners(coOwnerRepository) }
            single { ToggleDiscoveryNotification(discoveryNotificationRepository) }
            single { IsDiscoveryNotificationEnabled(discoveryNotificationRepository) }
            single { GetNotificationMode(discoveryNotificationRepository) }
            single { CycleNotificationMode(discoveryNotificationRepository) }
            single { RevokeDiscovery(discoveryRepository) }
            single { IsPositionInTeleportZone(warpRepository) }
            single { UpdateWarpSkin(warpRepository, structureBuilderService, skinService, paymentService, warpEventPublisher, pendingRefunds) }
            single { IsValidWarpBase(skinService) }
            single { GetAllWarpSkins(skinService) }
            single { IsPlayerFavouriteWarp(discoveryRepository) }
            single { ToggleFavouriteDiscovery(discoveryRepository) }
            single { GetFavouritedWarpAccess(discoveryRepository, warpRepository) }
            single { GetOwnedWarps(warpRepository) }
            single { ListInvalidWarps(warpRepository, worldService) }
            single { FindWarps(warpRepository) }
            single { DeleteWarp(warpRepository, structureBuilderService, discoveryRepository, whitelistRepository,
                structureParticleService, hologramService, warpEventPublisher, coOwnerRepository, discoveryNotificationRepository) }
            single { TransferWarp(warpRepository, coOwnerRepository, discoveryRepository, warpEventPublisher) }
            single { RemoveAllInvalidWarps(warpRepository, worldService, discoveryRepository, whitelistRepository, coOwnerRepository, discoveryNotificationRepository, warpEventPublisher) }
            single { RemoveInvalidWarpsForWorld(warpRepository, worldService, discoveryRepository, whitelistRepository, coOwnerRepository, discoveryNotificationRepository, warpEventPublisher) }

            // Group actions
            single { CreateWarpGroup(warpGroupRepository) }
            single { DeleteWarpGroup(warpGroupRepository, warpRepository) }
            single { RenameWarpGroup(warpGroupRepository) }
            single { UpdateWarpGroupIcon(warpGroupRepository) }
            single { GetAllWarpGroups(warpGroupRepository) }
            single { AssignWarpGroup(warpRepository, warpGroupRepository, coOwnerRepository) }


            single<LocalizationProvider> { PropertiesLocalizationProvider(configService, dataFolder, playerLocaleService) }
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
        server.pluginManager.registerEvents(
            DiscoveryNotificationListener(discoveryNotificationRepository, coOwnerRepository, warpRepository, localizationProvider),
            this
        )
    }
}
