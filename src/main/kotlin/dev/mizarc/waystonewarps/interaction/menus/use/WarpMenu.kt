package dev.mizarc.waystonewarps.interaction.menus.use

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.PaginatedPane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.discovery.GetFavouritedWarpAccess
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.discovery.GetPlayerWarpAccess
import dev.mizarc.waystonewarps.application.actions.management.GetOwnedWarps
import dev.mizarc.waystonewarps.application.actions.notifications.CycleNotificationMode
import dev.mizarc.waystonewarps.application.actions.notifications.GetNotificationMode
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.services.WorldGroupService
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpMenu
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.utils.iconKey
import dev.mizarc.waystonewarps.interaction.utils.nameKey
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.interaction.utils.WarpSortMode
import dev.mizarc.waystonewarps.domain.positioning.distanceInBlocks
import dev.mizarc.waystonewarps.interaction.utils.recentVisits
import dev.mizarc.waystonewarps.interaction.utils.sortWarps
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.models.toViewModel
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import me.xdrop.fuzzywuzzy.FuzzySearch
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.translation.GlobalTranslator
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID
import kotlin.math.roundToInt

class WarpMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val groupId: UUID? = null,
    private val groupName: String? = null
): Menu, KoinComponent {
    private val getPlayerWarpAccess: GetPlayerWarpAccess by inject()
    private val teleportPlayer: TeleportPlayer by inject()
    private val getWhitelistedPlayers: GetWhitelistedPlayers by inject()
    private val getFavouritedWarpAccess: GetFavouritedWarpAccess by inject()
    private val getOwnedWarps: GetOwnedWarps by inject()
    private val coOwnerRepository: CoOwnerRepository by inject()
    private val getNotificationMode: GetNotificationMode by inject()
    private val cycleNotificationMode: CycleNotificationMode by inject()
    private val teleportationService: TeleportationService by inject()
    private val configService: ConfigService by inject()
    private val worldGroupService: WorldGroupService? by inject()
    private val discoveryRepository: DiscoveryRepository by inject()

    private var viewMode = 0  // 0 = All, Favourites, Owned
    private var page = 1
    private var warpNameSearch: String = ""
    private var usableOnly = true  // if true filters out unusable (other world, locked, etc.)
    private var sortMode = WarpSortMode.FAVOURITES_FIRST

    // Bedrock players get a native form instead of the inventory menu
    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) {
            BedrockWarpMenu(player, menuNavigator, localizationProvider, groupId, groupName)
        } else {
            null
        }
    }

    override fun open() {
        bedrockMenu?.let {
            it.open()
            return
        }

        val title = if (groupName != null) {
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_TITLE_GROUPED, groupName)
        } else {
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_TITLE)
        }
        val gui = ChestGui(6, title)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Add controls pane
        addControlsSection(gui)

        // Switch what warps to display depending on view mode
        val warps = when (viewMode) {
            0 -> getPlayerWarpAccess.execute(player.uniqueId)
            1 -> getFavouritedWarpAccess.execute(player.uniqueId)
            2 -> getOwnedWarps.execute(player.uniqueId)
            else -> emptyList()
        }.let { list -> if (groupId != null) list.filter { it.groupId == groupId } else list }
            .let { list ->
                sortWarps(
                    list, getFavouritedWarpAccess.execute(player.uniqueId).map { it.id }.toSet(), sortMode,
                    recentVisits(discoveryRepository.getByPlayer(player.uniqueId)), sortOrigin()
                )
            }

        // Filter by warp name if specified
        val filteredWarps = if (warpNameSearch.isNotBlank()) {
            val playerNames = warps.map { WarpNames.plain(it.name) }
            val searchResults = FuzzySearch.extractAll(warpNameSearch, playerNames)
                .filter { it.score >= 60 }
                .take(21)
            searchResults.mapNotNull { result -> warps.find { WarpNames.plain(it.name) == result.string } }
        } else {
            warps
        }

        // Display warps
        val warpPane = displayWarps(filteredWarps)
        gui.addPane(Slot.fromXY(1, 2), warpPane)

        // Add warp paginator
        addPaginator(gui, warpPane.pages.coerceAtLeast(1), page) { newPage ->
            page = newPage
            warpPane.page = page - 1 // Subtract 1 since pages start at 0
        }

        gui.show(player)
    }

    /** Where "nearest first" and the distance in each tooltip are measured from. */
    private fun sortOrigin(): WorldPoint {
        val location = player.location
        return WorldPoint(player.world.uid, location.x, location.y, location.z)
    }

    override fun passData(data: Any?) {
        bedrockMenu?.passData(data)
        if (data is String) {
            warpNameSearch = data
        }
    }

    private fun addControlsSection(gui: ChestGui): StaticPane {
        // The notification button only matters to people who own or co-own a waystone. It sits in the middle of the
        // bottom border, so that row of the border gets a gap for it.
        val showNotificationButton = getOwnedWarps.execute(player.uniqueId).isNotEmpty() ||
                coOwnerRepository.warpsCoOwnedBy(player.uniqueId).isNotEmpty()
        val bottomBorder = if (showNotificationButton) "111101111" else "111111111"

        // Add outline
        val outlinePane = OutlinePane(9, 5)
        val dividerItem = MenuIcons.item("generic.border").name(" ")
        val guiDividerItem = GuiItem(dividerItem) { guiEvent -> guiEvent.isCancelled = true }
        outlinePane.applyMask(Mask(
            "111111111",
            "100000001",
            "100000001",
            "100000001",
            bottomBorder
        ))
        outlinePane.addItem(guiDividerItem)
        outlinePane.setRepeat(true)
        gui.addPane(Slot.fromXY(0, 1), outlinePane)

        if (showNotificationButton) {
            val mode = getNotificationMode.execute(player.uniqueId)
            // Lore lines are kept no wider than the longest possible title, "Discovery Notifications: Chat and Action Bar"
            val widestNotificationName = NotificationMode.entries.maxOf { entry ->
                localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.MENU_WARP_ITEM_NOTIFICATIONS_NAME,
                    localizationProvider.get(player.uniqueId, entry.nameKey())
                ).length
            }
            val notificationItem = MenuIcons.item(mode.iconKey())
                .name(localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.MENU_WARP_ITEM_NOTIFICATIONS_NAME,
                    localizationProvider.get(player.uniqueId, mode.nameKey())
                ))
                .lore(wrapText(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_NOTIFICATIONS_LORE),
                    widestNotificationName
                ))
            val notificationPane = StaticPane(1, 1)
            notificationPane.addItem(GuiItem(notificationItem) {
                cycleNotificationMode.execute(player.uniqueId)
                open()
            }, 0, 0)
            gui.addPane(Slot.fromXY(4, 5), notificationPane)
        }

        // Add controls pane
        val controlsPane = StaticPane(6, 1)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        // Add go back item
        val exitItem = MenuIcons.item("generic.close")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CLOSE_NAME), PrimaryColourPalette.CANCELLED.color!!)
        val guiExitItem = GuiItem(exitItem) { menuNavigator.goBack() }
        controlsPane.addItem(guiExitItem, 0, 0)

        // Add groups browse button (slot 1) — or group info label when in group-filtered mode
        if (configService.warpGroupsEnabled()) {
            if (groupId != null) {
                val groupInfoItem = MenuIcons.item("user.browse.group_info")
                    .name(groupName ?: "")
                    .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUPS_BUTTON_LORE))
                controlsPane.addItem(GuiItem(groupInfoItem) { it.isCancelled = true }, 1, 0)
            } else {
                val groupsItem = MenuIcons.item("user.browse.groups")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUPS_BUTTON_NAME))
                    .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUPS_BUTTON_LORE))
                controlsPane.addItem(GuiItem(groupsItem) {
                    menuNavigator.openMenu(WarpGroupBrowseMenu(player, menuNavigator, localizationProvider))
                }, 1, 0)
            }
        }

        // Add view mode item
        val viewModeItem = when (viewMode) {
            0 -> MenuIcons.item("user.browse.view_discovered")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_LORE))
            1 -> MenuIcons.item("user.browse.view_favourites")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_LORE))
            else -> MenuIcons.item("user.browse.view_owned")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_OWNED_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_OWNED_LORE))
        }
        val guiViewModeItem = GuiItem(viewModeItem) { guiEvent ->
            // Cycle through 0, 1, 2
            viewMode = when (guiEvent.isLeftClick) {
                true -> (viewMode + 1) % 3 // Cycle forwards on left click
                false -> (viewMode - 1 + 3) % 3 // Cycle backwards on right click
            }
            page = 1
            open()
        }
        controlsPane.addItem(guiViewModeItem, 2, 0)

        // Add clear/search button depending on state
        if (warpNameSearch.isNotEmpty()) {
            // Add clear search button
            val clearSearchItem = MenuIcons.item("generic.clear_search")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_CLEAR_SEARCH_NAME))
            val guiClearSearchItem = GuiItem(clearSearchItem) {
                warpNameSearch = ""
                page = 1
                open()
            }
            controlsPane.addItem(guiClearSearchItem, 3, 0)
        } else {
            // Add search button
            val searchItem = MenuIcons.item("generic.search")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_SEARCH_NAME))
            val guiSearchItem = GuiItem(searchItem) {
                val warpSearchMenu = WarpSearchMenu(player, menuNavigator, localizationProvider)
                menuNavigator.openMenu(warpSearchMenu)
            }
            controlsPane.addItem(guiSearchItem, 3, 0)
        }

        // Add filter item
        val filterItem = when (usableOnly) {
            true -> MenuIcons.item("user.browse.filter_usable")
                .name(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_FILTER_USABLE_NAME),
                )
                .lore(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_FILTER_USABLE_LORE),
                )

            false -> MenuIcons.item("user.browse.filter_unusable")
                .name(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_FILTER_UNUSABLE_NAME),
                )
                .lore(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_FILTER_UNUSABLE_LORE),
                )
        }
        val guiFilterItem = GuiItem(filterItem) { guiEvent ->
            // invert usable filter
            usableOnly = !usableOnly
            page = 1
            open()
        }
        controlsPane.addItem(guiFilterItem, 4, 0)

        // Add sort item. Left-click goes to the next ordering, right-click to the previous one
        val sortItem = MenuIcons.item(sortMode.iconKey())
            .name(localizationProvider.get(
                player.uniqueId,
                LocalizationKeys.MENU_WARP_ITEM_SORT_NAME,
                localizationProvider.get(player.uniqueId, sortMode.nameKey())
            ))
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_SORT_LORE))
        val guiSortItem = GuiItem(sortItem) { guiEvent ->
            sortMode = if (guiEvent.isLeftClick) sortMode.next() else sortMode.previous()
            page = 1
            open()
        }
        controlsPane.addItem(guiSortItem, 5, 0)

        return controlsPane
    }

    private fun addPaginator(gui: ChestGui, totalPages: Int, page: Int, updateContent: (Int) -> Unit) {
        var currentPage = page // Make currentPage mutable
        val paginatorPane = StaticPane(3, 1)

        fun updatePaginator() {
            paginatorPane.clear()

            // Update page number item
            val pageNumberText = localizationProvider.get(
                player.uniqueId,
                LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME,
                currentPage.toString(),
                totalPages.toString()
            )
            val pageNumberItem = MenuIcons.item("generic.page").name(pageNumberText, PrimaryColourPalette.INFO.color!!)
            val guiPageNumberItem = GuiItem(pageNumberItem)
            paginatorPane.addItem(guiPageNumberItem, 1, 0)

            // Update left arrow
            val prevItem: ItemStack
            val guiPrevItem: GuiItem
            if (currentPage <= 1) {
                prevItem = MenuIcons.item("generic.prev_disabled")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME), PrimaryColourPalette.UNAVAILABLE.color!!)
                guiPrevItem = GuiItem(prevItem)
            } else {
                prevItem = MenuIcons.item("generic.prev")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME))
                guiPrevItem = GuiItem(prevItem) {
                    currentPage--
                    updateContent(currentPage)
                    updatePaginator()
                    gui.update()
                }
            }
            paginatorPane.addItem(guiPrevItem, 0, 0)

            // Update right arrow
            val nextItem: ItemStack
            val guiNextItem: GuiItem
            if (currentPage >= totalPages) {
                nextItem = MenuIcons.item("generic.next_disabled")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME),
                        PrimaryColourPalette.UNAVAILABLE.color!!)
                guiNextItem = GuiItem(nextItem)
            } else {
                nextItem = MenuIcons.item("generic.next")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME))
                guiNextItem = GuiItem(nextItem) {
                    currentPage++
                    updateContent(currentPage)
                    updatePaginator()
                    gui.update()
                }
            }
            paginatorPane.addItem(guiNextItem, 2, 0)

        }

        updatePaginator()
        gui.addPane(Slot.fromXY(6, 0), paginatorPane)
    }

    private fun displayWarps(warps: List<Warp>): PaginatedPane {
        val playerPane = PaginatedPane(7, 3)
        var currentPagePane = OutlinePane(7, 3)
        var playerCounter = 0
        val stockLore = listOf(
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_RIGHT_CLICK)
        )

        val playerLocale = player.locale()
        val origin = sortOrigin()
        // The item a cost is paid in can differ per world, so its name is worked out for each waystone
        fun costItemName(item: String): String? {
            val material = Material.getMaterial(item.uppercase()) ?: return null
            val rendered = GlobalTranslator.render(Component.translatable(material.translationKey()), playerLocale)
            return LegacyComponentSerializer.legacySection().serialize(rendered)
        }

            for (warp in warps) {
            val warpModel = warp.toViewModel()
            val locationText = warpModel.location?.let { location ->
                if (configService.worldNameEnabled()) {
                    "${location.world.name}: ${location.blockX}, ${location.blockY}, ${location.blockZ}"
                } else {
                    "${location.blockX}, ${location.blockY}, ${location.blockZ}"
                }
            } ?: run {
                "Location not found"
            }

            val customLore = stockLore.toMutableList()
            val costSettings = configService.getTeleportCostSettings(org.bukkit.Bukkit.getWorld(warp.worldId)?.name)
            if (costSettings.enabled && costSettings.type == CostType.ITEM) {
                val cost = teleportationService.calculateCost(player.uniqueId, warp)
                val itemDisplayName = costItemName(costSettings.item)
                if (cost > 0 && itemDisplayName != null) {
                    customLore.add(0, "§a${localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_COST, cost, itemDisplayName)}")
                }
            }
            val distanceText = distanceInBlocks(warp, origin)?.let { blocks ->
                "  §7• " + localizationProvider.get(
                    player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_DISTANCE, blocks.roundToInt().toString())
            } ?: ""
            customLore.add(0, "§8$locationText$distanceText")
            customLore.add(0, "§b${warpModel.player.name}")

            val hasTeleportPermission = player.hasPermission("waystonewarps.teleport")
            val isDifferentWorld = warp.worldId != player.world.uid
            val hasInterworldPermission = !isDifferentWorld || player.hasPermission("waystonewarps.teleport.interworld")
            val hasIntergroupPermission =
                hasInterworldPermission || (
                        player.hasPermission("waystonewarps.teleport.interworldgroup") &&
                        worldGroupService != null &&
                        worldGroupService!!.inSameGroup(warp.worldId, player.world.uid)
                )
            val hasPermission = hasTeleportPermission && (hasInterworldPermission || hasIntergroupPermission)

            // Check if the warp is locked for this player
            val isLocked = warp.accessLevel == WarpAccess.PRIVATE && !getWhitelistedPlayers.execute(warp.id).contains(player.uniqueId) && player.uniqueId != warp.playerId && !player.hasPermission("waystonewarps.bypass.private_access")

            // Skip to next warp if we are filtering
            if (usableOnly) {
                if (!hasPermission || isLocked) {
                    continue
                }
            }

            // Add the locked status if applicable
            if (isLocked) {
                customLore.add(2, "§c${localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_LOCKED)}")
            }

            // Add permission-related lore (only show one message at a time, priority order)
            when {
                !hasTeleportPermission -> {
                    customLore.add(3, "§c${
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_TELEPORT_PERMISSION)
                    }")
                }
                !hasInterworldPermission && !hasIntergroupPermission -> {
                    customLore.add(3, "§c${
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_INTERWORLD_PERMISSION)
                    }")
                }
                isLocked -> {
                    // No additional message needed if locked
                }
                else -> {
                    customLore.add(3, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_LEFT_CLICK))
                }
            }

            val warpItem = ItemStack(warpModel.icon).applyIconMeta(warp.iconMeta)
                .name(warpModel.name).lore(customLore)

            val guiWarpItem = if (hasPermission && !isLocked) {
                // Player has permission and warp is not locked to them - allow interaction
                GuiItem(warpItem) { guiEvent ->
                    if (guiEvent.isRightClick) {
                        // Right click to open options
                        menuNavigator.openMenu(WarpOptionsMenu(player, menuNavigator, warp, localizationProvider))
                    } else {
                        // Left click to teleport
                        teleportPlayer.execute(
                            player.uniqueId, warp,
                            onPending = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_PENDING, warp.name)
                                    ).color(PrimaryColourPalette.INFO.color)
                                )
                            },
                            onSuccess = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_SUCCESS, warp.name)
                                    ).color(PrimaryColourPalette.SUCCESS.color)
                                )
                            },
                            onFailure = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_FAILED)
                                    ).color(PrimaryColourPalette.FAILED.color)
                                )
                            },
                            onInsufficientFunds = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_INSUFFICIENT_FUNDS)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            },
                            onWorldNotFound = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_WORLD_NOT_FOUND)
                                    ).color(PrimaryColourPalette.FAILED.color)
                                )
                            },
                            onLocked = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_LOCKED)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            },
                            onCanceled = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_CANCELLED)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            },
                            onPermissionDenied = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_NO_PERMISSION)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            },
                            onInterworldPermissionDenied = {
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_NO_INTERWORLD_PERMISSION)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            },
                            onCooldown = { secondsRemaining ->
                                player.sendActionBar(
                                    Component.text(
                                        localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_TELEPORT_ON_COOLDOWN, secondsRemaining)
                                    ).color(PrimaryColourPalette.CANCELLED.color)
                                )
                            }
                        )
                        player.closeInventory()
                        guiEvent.isCancelled = true
                    }
                }
            } else {
                // Player doesn't have permission or warp is locked - show item but disable interaction
                GuiItem(warpItem) { guiEvent ->
                    // Only allow right-click for options menu if the player has access to the warp
                    if (guiEvent.isRightClick && !(warp.accessLevel == WarpAccess.PRIVATE && !getWhitelistedPlayers.execute(warp.id).contains(player.uniqueId) && player.uniqueId != warp.playerId && !player.hasPermission("waystonewarps.bypass.private_access"))) {
                        menuNavigator.openMenu(WarpOptionsMenu(player, menuNavigator, warp, localizationProvider))
                    } else {
                        // Show appropriate message for left click or no permission
                        if (!hasTeleportPermission) {
                            player.sendActionBar(Component.text(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_TELEPORT_PERMISSION)
                ).color(PrimaryColourPalette.CANCELLED.color))
                        } else if (isDifferentWorld && !hasInterworldPermission) {
                            player.sendActionBar(Component.text(
                                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_INTERWORLD_PERMISSION)
                            ).color(PrimaryColourPalette.CANCELLED.color))
                        } else if (warp.accessLevel == WarpAccess.PRIVATE) {
                            player.sendActionBar(Component.text(
                                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_LOCKED)
                            ).color(PrimaryColourPalette.CANCELLED.color))
                        }
                    }
                    guiEvent.isCancelled = true
                }
            }

            // Add player menu item
            currentPagePane.addItem(guiWarpItem)
            playerCounter++

            // Check if the current page is full (21 players)
            if (playerCounter >= 21) {
                playerPane.addPage(Slot.fromXY(0, 0), currentPagePane)
                currentPagePane = OutlinePane(7, 3)
                playerCounter = 0
            }
        }

        // Add the last page if it's not empty
        if (playerCounter > 0) {
            playerPane.addPage(Slot.fromXY(0, 0), currentPagePane)
        }

        return playerPane
    }
}
