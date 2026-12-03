package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import org.bukkit.Material

/** The item shown for a skin. A saved skin that no longer exists falls back to the key read as a block, then smooth stone. */
object SkinIcons {
    fun material(catalog: SkinCatalog, key: String): Material {
        val name = catalog.get(key)?.icon ?: key
        return Material.matchMaterial(name) ?: Material.SMOOTH_STONE
    }

    /** The name shown for a skin: its own name if it has one, otherwise the name of its first block. */
    fun displayName(skin: Skin): String =
        skin.name?.let { WarpNames.fromTyped(it) } ?: BedrockForms.prettyName(skin.blocks[0])

    /** The item shown for one block of a skin, falling back to stone for a block with no item form. */
    fun blockMaterial(blockName: String): Material =
        Material.matchMaterial(blockName)?.takeIf { it.isItem } ?: Material.STONE
}
