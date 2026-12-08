package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.services.ServerStatus
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.StatusReport
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the admin status view (see AdminStatusMenu): the lines as the text of a form with a refresh
 * and a back button.
 */
internal class BedrockAdminStatusMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val serverStatus: ServerStatus by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun open() {
        val lines = StatusReport.lines(serverStatus.snapshot()) { key, args -> text(key, *args.toTypedArray()) }
        val buttons = listOf(
            BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_STATUS_REFRESH_NAME), MenuIcons.texture("generic.confirm")) {
                open()
            },
            BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
                menuNavigator.goBack()
            }
        )
        BedrockForms.menu(player, text(LocalizationKeys.MENU_ADMIN_STATUS_TITLE), lines.joinToString("\n\n"), buttons)
    }
}
