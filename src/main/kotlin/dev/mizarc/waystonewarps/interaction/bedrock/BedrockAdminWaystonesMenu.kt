package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminInactiveMenu
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminStatusMenu
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminTrashMenu
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminWaystoneMenu
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminWaystoneOps
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.CustomForm

/**
 * The Bedrock version of the admin waystone list (see AdminWaystonesMenu): a list of buttons, 30 to a page, with a
 * search and scope form instead of the Java menu's two buttons. Tapping a waystone opens [AdminWaystoneMenu], which
 * has its own Bedrock form.
 */
internal class BedrockAdminWaystonesMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) {
    private val ops = AdminWaystoneOps()
    private var page = 0
    private var scope = FindWarps.BrowseScope.ALL
    private var query = ""

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    private fun scopeName(scope: FindWarps.BrowseScope): String = when (scope) {
        FindWarps.BrowseScope.ALL -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_ALL)
        FindWarps.BrowseScope.THIS_WORLD -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_WORLD)
        FindWarps.BrowseScope.NEAR -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_NEAR, FindWarps.NEAR_RADIUS.toInt().toString())
    }

    fun open() {
        val entries = ops.browse(player, query, scope)
        val totalPages = ((entries.size + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(0, totalPages - 1)

        val buttons = mutableListOf<BedrockForms.Button>()
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SEARCH_NAME), MenuIcons.texture("generic.search")) {
            openSearchForm()
        })
        if (player.hasPermission("waystonewarps.admin.waystones.restore")) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_TRASH_NAME), MenuIcons.texture("generic.no")) {
                menuNavigator.openMenu(AdminTrashMenu(player, menuNavigator, localizationProvider))
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_INACTIVE_NAME), MenuIcons.texture("generic.info")) {
            menuNavigator.openMenu(AdminInactiveMenu(player, menuNavigator, localizationProvider))
        })
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_STATUS_NAME), MenuIcons.texture("generic.info")) {
            menuNavigator.openMenu(AdminStatusMenu(player, menuNavigator, localizationProvider))
        })
        for (entry in entries.drop(page * PER_PAGE).take(PER_PAGE)) {
            val warp = entry.warp
            val label = "${WarpNames.forBedrock(warp.name)}\n${ops.ownerName(warp.playerId)} - ${ops.worldName(warp)}"
            buttons.add(BedrockForms.Button(label, warp.iconTexture()) {
                menuNavigator.openMenu(AdminWaystoneMenu(player, menuNavigator, localizationProvider, warp))
            })
        }
        if (page > 0) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME), MenuIcons.texture("generic.prev")) {
                page--
                open()
            })
        }
        if (page < totalPages - 1) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME), MenuIcons.texture("generic.next")) {
                page++
                open()
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        val header = text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_NAME, scopeName(scope)) +
            (if (query.isNotEmpty()) "\n" + text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SEARCH_CLEAR, query) else "") +
            (if (entries.isEmpty()) "\n" + text(LocalizationKeys.MENU_ADMIN_WAYSTONES_EMPTY) else "")
        BedrockForms.menu(player, text(LocalizationKeys.MENU_ADMIN_WAYSTONES_TITLE), header, buttons)
    }

    /** One form for the search text and the scope. An empty search shows everything again. */
    private fun openSearchForm() {
        val scopes = FindWarps.BrowseScope.entries
        val form = CustomForm.builder()
            .title(text(LocalizationKeys.BEDROCK_ADMIN_WAYSTONES_SEARCH_TITLE))
            .dropdown(text(LocalizationKeys.BEDROCK_ADMIN_WAYSTONES_SCOPE_LABEL), scopes.map { scopeName(it) }, scope.ordinal)
            .input(text(LocalizationKeys.BEDROCK_ADMIN_WAYSTONES_SEARCH_LABEL),
                text(LocalizationKeys.BEDROCK_ADMIN_WAYSTONES_SEARCH_PLACEHOLDER), query)
            .validResultHandler { response ->
                val newScope = scopes[response.asDropdown(0).coerceIn(0, scopes.size - 1)]
                val newQuery = (response.asInput(1) ?: "").trim()
                BedrockForms.runSync(player) {
                    scope = newScope
                    query = newQuery
                    page = 0
                    open()
                }
            }
            .closedOrInvalidResultHandler(Runnable { BedrockForms.runSync(player) { open() } })
            .build()
        BedrockForms.send(player, form)
    }

    private companion object {
        const val PER_PAGE = 30
    }
}
