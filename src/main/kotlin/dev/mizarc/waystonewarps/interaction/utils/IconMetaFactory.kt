package dev.mizarc.waystonewarps.interaction.utils

import IconMeta
import com.destroystokyo.paper.profile.ProfileProperty
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BannerMeta
import org.bukkit.inventory.meta.FireworkEffectMeta
import org.bukkit.inventory.meta.LeatherArmorMeta
import org.bukkit.inventory.meta.PotionMeta
import org.bukkit.inventory.meta.SkullMeta

/**
 * Captures everything that makes an item look the way it does (potion type, dye colour, armour trim, banner
 * patterns, skull skin, custom model data...) so it can be used as a waystone icon.
 *
 * Shared by the Java and Bedrock icon menus so both pick up exactly the same details.
 */
@Suppress("UnstableApiUsage")
fun ItemStack.toIconMeta(): IconMeta {
    val registryAccess = RegistryAccess.registryAccess()

    // Get potion type
    val potionTypeKey = (itemMeta as? PotionMeta)
        ?.basePotionType
        ?.key
        ?.toString()

    // Get leather armour colour
    val leatherColorRgb = (itemMeta as? LeatherArmorMeta)
        ?.color
        ?.asRGB()

    // Get armour trim pattern and material
    val armorTrim = (itemMeta as? ArmorMeta)?.trim
    val patternRegistry = registryAccess.getRegistry(RegistryKey.TRIM_PATTERN)
    val materialRegistry = registryAccess.getRegistry(RegistryKey.TRIM_MATERIAL)
    val trimPatternKey = armorTrim?.let { patternRegistry.getKey(it.pattern).toString() }
    val trimMaterialKey = armorTrim?.let { materialRegistry.getKey(it.material).toString() }

    // Get banner pattern and colour
    val bannerPatternRegistry = registryAccess.getRegistry(RegistryKey.BANNER_PATTERN)
    val bannerMeta = itemMeta as? BannerMeta
    val bannerPatterns = bannerMeta?.patterns?.mapNotNull { p ->
        val patternKey = bannerPatternRegistry.getKey(p.pattern)
        if (patternKey != null) {
            "${patternKey}|${p.color.name}"
        } else {
            null
        }
    } ?: emptyList()

    // Get skull skin
    val skullMeta = itemMeta as? SkullMeta
    val textures: ProfileProperty? = skullMeta
        ?.playerProfile
        ?.properties
        ?.firstOrNull { it.name.equals("textures", ignoreCase = true) }
    val skullTextureValue = textures?.value
    val skullTextureSignature = textures?.signature

    // Get firework colour
    val fireworkStarColorRgb = (itemMeta as? FireworkEffectMeta)
        ?.effect
        ?.colors
        ?.firstOrNull()
        ?.asRGB()

    val paperCmd = getData(DataComponentTypes.CUSTOM_MODEL_DATA)
    return if (paperCmd != null) {
        IconMeta(
            strings = paperCmd.strings(),
            floats = paperCmd.floats(),
            flags = paperCmd.flags(),
            colorsArgb = paperCmd.colors().map { it.asARGB() },
            potionTypeKey = potionTypeKey,
            leatherColorRgb = leatherColorRgb,
            trimPatternKey = trimPatternKey,
            trimMaterialKey = trimMaterialKey,
            bannerPatterns = bannerPatterns,
            skullTextureValue = skullTextureValue,
            skullTextureSignature = skullTextureSignature,
            fireworkStarColorRgb = fireworkStarColorRgb
        )
    } else {
        IconMeta(
            potionTypeKey = potionTypeKey,
            leatherColorRgb = leatherColorRgb,
            trimPatternKey = trimPatternKey,
            trimMaterialKey = trimMaterialKey,
            bannerPatterns = bannerPatterns,
            skullTextureValue = skullTextureValue,
            skullTextureSignature = skullTextureSignature,
            fireworkStarColorRgb = fireworkStarColorRgb
        )
    }
}
