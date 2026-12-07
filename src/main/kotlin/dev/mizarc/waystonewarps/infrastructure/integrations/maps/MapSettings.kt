package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.integrations.ValueSource

/**
 * The options every web map shares, read once from its section of config.yml
 * (`integrations.maps.<map>`). A map's own extra options (BlueMap's anchor, Dynmap's zoom) are read by that map from
 * the same [ValueSource]. Pure Kotlin, so it is unit tested.
 */
class MapSettings(
    /** Name of the layer in the map's menu. */
    val markerSetLabel: String,
    /** Whether the popup names the owner. */
    val showOwner: Boolean,
    /** The access levels that get a marker; the others stay off the map. */
    val visibleAccessLevels: Set<WarpAccess>,
    /** The `icon` option, trimmed. Empty means the built-in icon; what else it can be depends on the map. */
    val iconSetting: String,
    /** Size in pixels of the built-in icon, kept between [MIN_ICON_SIZE] and [MAX_ICON_SIZE]. */
    val iconSize: Int,
    /** Whether the layer starts switched off for each viewer. */
    val hideByDefault: Boolean
) {
    companion object {
        const val DEFAULT_LABEL = "Waystones"
        const val DEFAULT_ICON_SIZE = 20
        const val MIN_ICON_SIZE = 8
        const val MAX_ICON_SIZE = 64

        /** The keys every map section must have in config.yml (a test checks this). */
        val COMMON_KEYS = listOf("enabled", "marker_set_label", "show_access_levels", "show_owner", "icon")

        fun read(values: ValueSource): MapSettings = MapSettings(
            markerSetLabel = values.getString("marker_set_label") ?: DEFAULT_LABEL,
            showOwner = values.getBoolean("show_owner", true),
            visibleAccessLevels = parseAccessLevels(values.getStringList("show_access_levels")),
            iconSetting = values.getString("icon")?.trim() ?: "",
            iconSize = values.getInt("icon_size", DEFAULT_ICON_SIZE).coerceIn(MIN_ICON_SIZE, MAX_ICON_SIZE),
            hideByDefault = values.getBoolean("hide_by_default", false)
        )

        /** Access level names, any case, spaces ignored. A name that is not a level is dropped (ConfigValidator reports it). */
        fun parseAccessLevels(names: List<String>): Set<WarpAccess> =
            names.mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }.toSet()
    }
}