package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import org.bukkit.Material
import org.bukkit.inventory.ItemStack

private fun materialOrDefault(name: String?, defaultKey: String): Material {
    val material = name?.let { Material.matchMaterial(it) }
    return if (material != null && material.isItem && !material.isAir) material else MenuIcons.material(defaultKey)
}

/** The material of the icon this waystone has been given, or the default waystone icon. */
fun Warp.iconMaterial(): Material = materialOrDefault(icon, "default.waystone_icon")

/** The material of the icon this group has been given, or the default group icon. */
fun WarpGroup.iconMaterial(): Material = materialOrDefault(icon, "default.group_icon")

/** The group's icon as an item, with any extra details (like a potion type) applied. */
fun WarpGroup.iconItem(): ItemStack = ItemStack(iconMaterial()).applyIconMeta(iconMeta)

/** The group's icon as a Bedrock button image. */
fun WarpGroup.iconTexture(): String = MenuIcons.textureOf(iconMaterial())

/** The waystone's icon as a Bedrock button image. */
fun Warp.iconTexture(): String = MenuIcons.textureOf(iconMaterial())
