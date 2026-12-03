package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import org.bukkit.Material

/** The item shown for a skin. A saved skin that no longer exists falls back to the key read as a block, then smooth stone. */
object SkinIcons {
    fun material(catalog: SkinCatalog, key: String): Material {
        val name = catalog.get(key)?.icon ?: key
        return Material.matchMaterial(name) ?: Material.SMOOTH_STONE
    }
}
