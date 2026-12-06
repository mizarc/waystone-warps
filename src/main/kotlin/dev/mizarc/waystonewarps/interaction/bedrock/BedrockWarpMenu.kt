package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.discovery.GetFavouritedWarpAccess
import dev.mizarc.waystonewarps.application.actions.discovery.GetPlayerWarpAccess
import dev.mizarc.waystonewarps.application.actions.management.GetOwnedWarps
import dev.mizarc.waystonewarps.application.actions.notifications.CycleNotificationMode
import dev.mizarc.waystonewarps.application.actions.notifications.GetNotificationMode
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.use.WarpGroupBrowseMenu
import dev.mizarc.waystonewarps.interaction.menus.use.WarpOptionsMenu
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.compassHand
import dev.mizarc.waystonewarps.interaction.utils.iconKey
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import dev.mizarc.waystonewarps.interaction.utils.nameKey
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.interaction.utils.WarpSortMode
import dev.mizarc.waystonewarps.interaction.utils.recentVisits
import dev.mizarc.waystonewarps.interaction.utils.sortWarps
import me.xdrop.fuzzywuzzy.FuzzySearch
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.CustomForm
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

/**
 * The Bedrock version of the warp list menu (see WarpMenu). Tapping a waystone teleports straight to it, unless the
 * player is holding a compass, which opens the waystone's options instead so they can bind the compass to it.
 * A single "Filters and Search" form replaces the Java menu's cycling buttons.
 */
internal class BedrockWarpMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val groupId: UUID?,
    private val groupName: String?
) : KoinComponent {
    private val getPlayerWarpAccess: GetPlayerWarpAccess by inject()
    private val getFavouritedWarpAccess: GetFavouritedWarpAccess by inject()
    private val getOwnedWarps: GetOwnedWarps by inject()
    private val configService: ConfigService by inject()
    private val coOwnerRepository: CoOwnerRepository by inject()
    private val discoveryRepository: DiscoveryRepository by inject()
    private val getNotificationMode: GetNotificationMode by inject()
    private val cycleNotificationMode: CycleNotificationMode by inject()

    private val access = BedrockWarpAccess(player, localizationProvider)

    private var viewMode = 0 // 0 = discovered, 1 = favourites, 2 = owned
    private var usableOnly = true
    private var warpNameSearch = ""
    private var sortMode = WarpSortMode.FAVOURITES_FIRST

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun passData(data: Any?) {
        if (data is String) warpNameSearch = data
    }

    fun open() {
        val title = if (groupName != null) {
            text(LocalizationKeys.MENU_WARP_TITLE_GROUPED, groupName)
        } else {
            text(LocalizationKeys.MENU_WARP_TITLE)
        }

        // Pick the warps to show, using the same rules as the Java menu
        val favouriteIds = getFavouritedWarpAccess.execute(player.uniqueId).map { it.id }.toSet()
        var warps = when (viewMode) {
            0 -> getPlayerWarpAccess.execute(player.uniqueId)
            1 -> getFavouritedWarpAccess.execute(player.uniqueId)
            else -> getOwnedWarps.execute(player.uniqueId)
        }.let { list -> if (groupId != null) list.filter { it.groupId == groupId } else list }
        val here = player.location
        warps = sortWarps(
            warps, favouriteIds, sortMode, recentVisits(discoveryRepository.getByPlayer(player.uniqueId)),
            WorldPoint(player.world.uid, here.x, here.y, here.z)
        )

        if (warpNameSearch.isNotBlank()) {
            val names = warps.map { WarpNames.plain(it.name) }
            val matches = FuzzySearch.extractAll(warpNameSearch, names).filter { it.score >= 60 }
            warps = matches.mapNotNull { result -> warps.find { WarpNames.plain(it.name) == result.string } }
        }

        val buttons = mutableListOf<BedrockForms.Button>()

        buttons.add(BedrockForms.Button(text(LocalizationKeys.BEDROCK_WARP_BUTTON_FILTERS), MenuIcons.texture("bedrock.filters")) {
            openFilterForm()
        })

        // One button cycles how this player is told about discoveries, for owners and co-owners only
        val ownsOrCoOwns = getOwnedWarps.execute(player.uniqueId).isNotEmpty() ||
                coOwnerRepository.warpsCoOwnedBy(player.uniqueId).isNotEmpty()
        if (ownsOrCoOwns) {
            val mode = getNotificationMode.execute(player.uniqueId)
            buttons.add(BedrockForms.Button(
                text(LocalizationKeys.MENU_WARP_ITEM_NOTIFICATIONS_NAME, text(mode.nameKey())),
                MenuIcons.texture(mode.iconKey())
            ) {
                cycleNotificationMode.execute(player.uniqueId)
                open()
            })
        }

        if (configService.warpGroupsEnabled() && groupId == null) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_GROUPS_BUTTON_NAME), MenuIcons.texture("user.browse.groups")) {
                menuNavigator.openMenu(WarpGroupBrowseMenu(player, menuNavigator, localizationProvider))
            })
        }

        // One button per waystone
        var shown = 0
        for (warp in warps) {
            val usability = access.check(warp)
            if (usableOnly && !usability.canTeleport) continue

            val ownerName = Bukkit.getOfflinePlayer(warp.playerId).name ?: "?"
            val prefix = buildString {
                if (warp.playerId == player.uniqueId) append("§6★ ")
                if (warp.id in favouriteIds) append("§c♥ ")
            }
            val reason = access.unusableReason(usability)
            val subtitle = if (reason != null) {
                "§c$reason"
            } else {
                "§8$ownerName  •  ${access.locationText(warp)}"
            }

            buttons.add(BedrockForms.Button("$prefix§r§l${WarpNames.forBedrock(warp.name)}§r\n$subtitle", warp.iconTexture()) {
                when {
                    usability.isLocked -> {
                        player.sendActionBar(Component.text(reason ?: ""))
                        open()
                    }
                    // Holding a compass means the player wants the options, to bind it to the waystone
                    player.compassHand() != null ->
                        menuNavigator.openMenu(WarpOptionsMenu(player, menuNavigator, warp, localizationProvider))
                    !usability.canTeleport -> {
                        player.sendActionBar(Component.text(reason ?: ""))
                        open()
                    }
                    else -> access.teleport(warp)
                }
            })
            shown++
        }

        val backKey = if (groupId != null) LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME else LocalizationKeys.MENU_COMMON_ITEM_CLOSE_NAME
        val backIcon = if (groupId != null) "generic.back" else "generic.close"
        buttons.add(BedrockForms.Button(text(backKey), MenuIcons.texture(backIcon)) { menuNavigator.goBack() })

        BedrockForms.menu(player, title, buildSummary(shown), buttons)
    }

    /** A short description of the current filters, shown above the list. */
    private fun buildSummary(shown: Int): String {
        val viewName = when (viewMode) {
            0 -> text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_NAME)
            1 -> text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_NAME)
            else -> text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_OWNED_NAME)
        }
        val usableName = if (usableOnly) {
            text(LocalizationKeys.MENU_WARP_ITEM_FILTER_USABLE_NAME)
        } else {
            text(LocalizationKeys.MENU_WARP_ITEM_FILTER_UNUSABLE_NAME)
        }

        val summary = StringBuilder("$viewName  •  $usableName")
        if (sortMode != WarpSortMode.FAVOURITES_FIRST) summary.append("  •  ").append(text(sortMode.nameKey()))
        if (warpNameSearch.isNotBlank()) summary.append("  •  \"$warpNameSearch\"")
        if (shown == 0) summary.append("\n\n").append(text(LocalizationKeys.BEDROCK_WARP_NONE))
        return summary.toString()
    }

    private fun openFilterForm() {
        val viewNames = listOf(
            text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_DISCOVERED_NAME),
            text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_FAVOURITES_NAME),
            text(LocalizationKeys.MENU_WARP_ITEM_VIEW_MODE_OWNED_NAME)
        )

        val form = CustomForm.builder()
            .title(text(LocalizationKeys.BEDROCK_FILTER_TITLE))
            .dropdown(text(LocalizationKeys.BEDROCK_FILTER_VIEW), viewNames, viewMode)
            .toggle(text(LocalizationKeys.BEDROCK_FILTER_USABLE_ONLY), usableOnly)
            .input(text(LocalizationKeys.BEDROCK_FILTER_SEARCH), text(LocalizationKeys.BEDROCK_FILTER_SEARCH_PLACEHOLDER), warpNameSearch)
            .dropdown(text(LocalizationKeys.BEDROCK_FILTER_SORT), WarpSortMode.entries.map { text(it.nameKey()) }, sortMode.ordinal)
            .validResultHandler { response ->
                val newViewMode = response.asDropdown(0)
                val newUsableOnly = response.asToggle(1)
                val newSearch = (response.asInput(2) ?: "").trim()
                val newSort = WarpSortMode.entries[response.asDropdown(3).coerceIn(0, WarpSortMode.entries.size - 1)]
                BedrockForms.runSync(player) {
                    viewMode = newViewMode
                    usableOnly = newUsableOnly
                    warpNameSearch = newSearch
                    sortMode = newSort
                    open()
                }
            }
            .closedOrInvalidResultHandler(Runnable { BedrockForms.runSync(player) { open() } })
            .build()
        BedrockForms.send(player, form)
    }
}
