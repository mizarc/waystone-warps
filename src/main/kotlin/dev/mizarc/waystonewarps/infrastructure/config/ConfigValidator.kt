package dev.mizarc.waystonewarps.infrastructure.config

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.skins.SkinCostParser
import java.util.Locale

/**
 * Checks config.yml for values that are wrong and would be silently replaced or ignored, and says what the plugin
 * does instead. It never blocks the start. The core is pure (it only reads through the lambdas in [Input]) so it can
 * be tested without a server; [ConfigValidatorBukkit] wires it to the real config.
 *
 * Every problem is one line, and several problems of one kind (two bad worlds, for example) share that line.
 */
object ConfigValidator {
    class Input(
        /** The raw value at a dotted path (`database.type`), or null when it isn't set. */
        val get: (String) -> Any?,
        /** The child keys of a section, or empty when there is none. */
        val childKeys: (String) -> Set<String>,
        /** Whether a material name is known to the server. */
        val materialExists: (String) -> Boolean,
        /** Names of the worlds loaded right now, or null when that can't be told yet (so world names aren't checked). */
        val worldNames: Set<String>?,
        /** Keys of every skin in the enabled packs, or null when unknown. */
        val skinKeys: Set<String>?,
        /** Names of the waystone groups that exist, or null when unknown. */
        val groupNames: Set<String>?
    )

    private val costTypes = setOf("ITEM", "XP", "MONEY")
    private val scaleModes = setOf("ADDITIVE", "MULTIPLICATIVE", "ROUNDED")
    private val inactiveActions = setOf("FLAG", "GLOBAL", "REMOVE")
    private val databaseTypes = setOf("SQLITE", "MYSQL")
    private val accessLevels = setOf("PUBLIC", "PRIVATE", "GLOBAL")
    /** The web maps under `integrations.maps`. A new map (see WebMapIntegration) is added here too. */
    private val mapSections = listOf("bluemap", "dynmap", "squaremap", "pl3xmap")

    /** A number setting that is limited to a range, and the range. [max] null means no upper limit. */
    private class Range(val key: String, val min: Double, val max: Double?)

    private val ranges = listOf(
        Range("extra_warp_cost_start", 0.0, null),
        Range("extra_warp_cost_increase", 0.0, null),
        Range("extra_warp_cost_scale_every", 0.0, null),
        Range("teleport_pets_radius", 1.0, 32.0),
        Range("teleport_pets_max", 0.0, 20.0),
        Range("discovery_proximity_radius", 0.0, 64.0),
        Range("menu_action_cooldown", 0.0, null),
        Range("audit_log_retention_days", 0.0, null),
        Range("audit_log_max_entries", 0.0, null),
        Range("soft_delete_days", -1.0, 3650.0),
        Range("usage_flush_seconds", 30.0, 3600.0),
        Range("database.backup_min_hours", 0.0, 168.0),
        Range("inactive_owner_days", 0.0, 36500.0),
        Range("inactive_owner_max_removals", 0.0, 100000.0),
        Range("integrations.maps.bluemap.icon_size", 8.0, 64.0),
        Range("integrations.maps.squaremap.icon_size", 8.0, 64.0),
        Range("integrations.maps.pl3xmap.icon_size", 8.0, 64.0),
        Range("integrations.maps.dynmap.min_zoom", -1.0, 20.0)
    )

    fun validate(input: Input): List<String> {
        val problems = ArrayList<String>()

        // Materials
        val badMaterials = listOf("extra_warp_cost_item", "teleport_cost_item")
            .filter { key -> input.get(key)?.toString()?.trim()?.let { it.isNotEmpty() && !input.materialExists(it) } == true }
        if (badMaterials.isNotEmpty()) {
            problems += badMaterials.joinToString("; ") { key ->
                "$key '${input.get(key)}' is not an item the server knows, so that cost can't be paid until it is fixed"
            }
        }

        // Enum-like values
        fun checkEnum(key: String, allowed: Set<String>, fallback: String) {
            val raw = input.get(key)?.toString()?.trim() ?: return
            if (raw.uppercase(Locale.ROOT) !in allowed) {
                problems += "$key '$raw' is not one of ${allowed.joinToString(", ")}, so $fallback is used"
            }
        }
        checkEnum("extra_warp_cost_type", costTypes, "ITEM")
        checkEnum("teleport_cost_type", costTypes, "ITEM")
        checkEnum("extra_warp_cost_scale_mode", scaleModes, "ADDITIVE")
        checkEnum("inactive_owner_action", inactiveActions, "FLAG")
        checkEnum("database.type", databaseTypes, "SQLITE")
        for (world in input.childKeys("teleport_cost_worlds")) {
            checkEnum("teleport_cost_worlds.$world.type", costTypes, "the default cost type")
        }

        // The one price for every skin (only when it is switched on; the problem text says what is used instead)
        if (input.get("skins_global_price.enabled")?.toString()?.trim().equals("true", ignoreCase = true)) {
            SkinCostParser.parseAllPrice(
                enabled = true,
                costType = input.get("skins_global_price.cost_type")?.toString(),
                cost = input.get("skins_global_price.cost")?.toString(),
                amount = input.get("skins_global_price.amount"),
                isItem = { input.materialExists(it) },
                warn = { problems += it }
            )
        }

        // Co-owner starting permissions
        val startNames = input.get("coowner_default_permissions")
        if (startNames != null) {
            if (startNames !is List<*>) {
                problems += "coowner_default_permissions must be a list of permission names, so all permissions are used"
            } else {
                val unknown = CoOwnerPermissions.fromNames(startNames.map { it.toString() }).unknown
                if (unknown.isNotEmpty()) {
                    problems += "coowner_default_permissions has unknown names (${unknown.joinToString(", ")}) that are ignored; " +
                        "use ${CoOwnerPermission.entries.joinToString(", ") { it.name }}"
                }
            }
        }

        // Numbers that get clamped
        for (range in ranges) {
            val raw = input.get(range.key) ?: continue
            val number = (raw as? Number)?.toDouble() ?: raw.toString().trim().toDoubleOrNull()
            if (number == null) {
                problems += "${range.key} '$raw' is not a number, so the default is used"
                continue
            }
            val used = number.coerceAtLeast(range.min).let { if (range.max != null) it.coerceAtMost(range.max) else it }
            if (used != number) {
                problems += "${range.key} $raw is out of range (${describe(range)}), so ${format(used)} is used"
            }
        }

        // Access levels listed for the web maps
        val badLevels = LinkedHashSet<String>()
        for (section in mapSections) {
            val levels = input.get("integrations.maps.$section.show_access_levels") as? List<*> ?: continue
            for (level in levels) {
                if (level.toString().trim().uppercase(Locale.ROOT) !in accessLevels) badLevels += "$section: '$level'"
            }
        }
        if (badLevels.isNotEmpty()) {
            problems += "show_access_levels has unknown levels (${badLevels.joinToString(", ")}); use PUBLIC, PRIVATE or GLOBAL"
        }

        // Things that must exist
        val defaultGroup = input.get("default_group")?.toString()?.trim().orEmpty()
        val groups = input.groupNames
        if (defaultGroup.isNotEmpty() && groups != null && groups.none { it.equals(defaultGroup, ignoreCase = true) }) {
            problems += "default_group '$defaultGroup' is not a group that exists, so new waystones start without a group"
        }
        val defaultSkin = input.get("default_waystone_skin")?.toString()?.trim().orEmpty()
        val skins = input.skinKeys
        if (defaultSkin.isNotEmpty() && skins != null && skins.isNotEmpty() && skins.none { it.equals(defaultSkin, ignoreCase = true) }) {
            problems += "default_waystone_skin '$defaultSkin' is not a skin in an enabled pack, so the first skin that fits is used"
        }

        // World names
        val worlds = input.worldNames?.map { it.lowercase(Locale.ROOT) }?.toSet()
        if (worlds != null) {
            val unknownCostWorlds = input.childKeys("teleport_cost_worlds").filter { it.lowercase(Locale.ROOT) !in worlds }
            if (unknownCostWorlds.isNotEmpty()) {
                problems += "teleport_cost_worlds lists worlds the server doesn't have: ${unknownCostWorlds.joinToString(", ")}"
            }
            val disabled = (input.get("disabled_worlds") as? List<*>).orEmpty().map { it.toString().trim() }.filter { it.isNotEmpty() }
            val unknownDisabled = disabled.filter { it.lowercase(Locale.ROOT) !in worlds }
            if (unknownDisabled.isNotEmpty()) {
                problems += "disabled_worlds lists worlds the server doesn't have: ${unknownDisabled.joinToString(", ")}"
            }
        }
        return problems
    }

    private fun describe(range: Range): String =
        if (range.max == null) "${format(range.min)} or more" else "${format(range.min)} to ${format(range.max)}"

    private fun format(value: Double): String =
        if (value == Math.floor(value) && !value.isInfinite()) value.toLong().toString() else value.toString()
}
