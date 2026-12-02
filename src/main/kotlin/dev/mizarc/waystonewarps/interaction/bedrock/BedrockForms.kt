package dev.mizarc.waystonewarps.interaction.bedrock

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.Material
import org.geysermc.cumulus.form.CustomForm
import org.geysermc.cumulus.form.Form
import org.geysermc.cumulus.form.ModalForm
import org.geysermc.cumulus.form.SimpleForm
import org.geysermc.cumulus.util.FormImage
import org.geysermc.floodgate.api.FloodgateApi
import org.geysermc.geyser.api.GeyserApi
import java.util.UUID

/**
 * Small helpers for building and sending Bedrock forms.
 *
 * Floodgate calls the response handlers on a network thread, so every handler is moved back onto the main server
 * thread before it runs. That means menu code can use the Bukkit API and the plugin's actions normally.
 */
internal object BedrockForms {

    class Button(val text: String, val icon: String? = null, val onClick: () -> Unit)

    /**
     * A list of tappable buttons, optionally with a block of text above them.
     */
    fun menu(player: Player, title: String, content: String = "", buttons: List<Button>) {
        val builder = SimpleForm.builder().title(title).content(content)
        for (button in buttons) {
            if (button.icon != null) {
                builder.button(button.text, FormImage.Type.PATH, button.icon)
            } else {
                builder.button(button.text)
            }
        }
        builder.validResultHandler { response ->
            val clicked = buttons.getOrNull(response.clickedButtonId())
            if (clicked != null) runSync(player) { clicked.onClick() }
        }
        send(player, builder.build())
    }

    /**
     * A single text box. [onSubmit] gets the trimmed text, [onCancel] runs if the form is closed.
     */
    fun input(
        player: Player,
        title: String,
        label: String,
        placeholder: String = "",
        default: String = "",
        onCancel: (() -> Unit)? = null,
        onSubmit: (String) -> Unit
    ) {
        val builder = CustomForm.builder()
            .title(title)
            .input(label, placeholder, default)
            .validResultHandler { response ->
                val text = (response.asInput(0) ?: "").trim()
                runSync(player) { onSubmit(text) }
            }
        if (onCancel != null) {
            builder.closedOrInvalidResultHandler(Runnable { runSync(player) { onCancel() } })
        }
        send(player, builder.build())
    }

    /**
     * A yes/no question.
     */
    fun confirm(
        player: Player,
        title: String,
        content: String,
        yesText: String,
        noText: String,
        onNo: () -> Unit = {},
        onYes: () -> Unit
    ) {
        val form = ModalForm.builder()
            .title(title)
            .content(content)
            .button1(yesText)
            .button2(noText)
            .validResultHandler { response ->
                runSync(player) { if (response.clickedFirst()) onYes() else onNo() }
            }
            .build()
        send(player, form)
    }

    /**
     * Sends any form to the player. Use for forms that need custom components, such as the filter form.
     */
    fun send(player: Player, form: Form) {
        try {
            val sent = if (BedrockSupport.isGeyserPlayer(player.uniqueId)) {
                GeyserFormSender.send(player.uniqueId, form)
            } else {
                FloodgateFormSender.send(player.uniqueId, form)
            }
            if (!sent) BedrockSupport.plugin.logger.warning("A Bedrock form could not be delivered to ${player.name}.")
        } catch (e: Throwable) {
            BedrockSupport.plugin.logger.warning("Could not send a Bedrock form to ${player.name}: ${e.message}")
        }
    }

    /**
     * Runs [task] on the thread that owns [player]. Form answers arrive on a network thread, and on Folia a
     * player's menus and inventory can only be used from the thread that owns them.
     */
    fun runSync(player: Player, task: () -> Unit) {
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            task()
            return
        }
        try {
            player.scheduler.run(BedrockSupport.plugin, { task() }, null)
        } catch (_: IllegalPluginAccessException) {
            // The plugin is shutting down
        }
    }

    /** "SMOOTH_STONE" -> "Smooth Stone" */
    fun prettyName(material: Material): String = prettyName(material.name)

    fun prettyName(materialName: String): String {
        return materialName.lowercase().split('_').joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }
    }
}

/** Delivers forms through Geyser. Only used when Geyser's API is present. */
private object GeyserFormSender {
    fun send(playerId: UUID, form: Form): Boolean = GeyserApi.api().sendForm(playerId, form)
}

/** Delivers forms through Floodgate. Only used when Floodgate's API is present. */
private object FloodgateFormSender {
    fun send(playerId: UUID, form: Form): Boolean = FloodgateApi.getInstance().sendForm(playerId, form)
}
