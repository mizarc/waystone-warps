package dev.mizarc.waystonewarps.domain.skins

/**
 * Turns the raw `cost_type` / `cost` / `amount` values of a skin entry into a [SkinCost].
 * Rule: anything unclear warns and falls back to FREE, so a typo never charges the wrong thing.
 */
object SkinCostParser {
    /**
     * @param ownBlock material name of the skin's main block (the 2nd block), used by SELF when [cost] names no block.
     * @param amount raw YAML value (Number or String) or null.
     * @param warn receives a human readable problem; the caller adds the skin/pack context.
     */
    fun parse(
        costType: String?,
        cost: String?,
        amount: Any?,
        ownBlock: String,
        warn: (String) -> Unit = {}
    ): SkinCost {
        val type = costType?.trim()?.uppercase().orEmpty()
        if (type.isEmpty() || type == "SELF") {
            // SELF costs the skin's main block (the 2nd block), unless `cost` names another block (`OAK_LOG` / `minecraft:oak_log`)
            val named = cost?.trim()?.removePrefix("minecraft:")?.uppercase().orEmpty()
            return SkinCost.self(named.ifEmpty { ownBlock })
        }
        if (type == "FREE") return SkinCost.FREE

        val known = setOf("ITEM", "XP", "MONEY")
        if (type !in known) {
            warn("unknown cost_type '$costType', treating as FREE")
            return SkinCost.FREE
        }

        val raw = when (amount) {
            is Number -> amount.toDouble()
            is String -> amount.trim().toDoubleOrNull()
            else -> null
        }
        if (raw == null || raw.isNaN() || raw.isInfinite() || raw <= 0.0) return SkinCost.FREE

        return when (type) {
            "ITEM" -> {
                val id = normalizeItemId(cost)
                if (id == null) {
                    warn("cost_type ITEM needs a 'cost' item id, treating as FREE")
                    SkinCost.FREE
                } else SkinCost(SkinCostType.ITEM, id, wholeAmount(raw, warn))
            }
            "XP" -> {
                val unit = cost?.trim()?.lowercase().orEmpty()
                val xpType = when (unit) {
                    "", "level", "levels" -> SkinCostType.XP_LEVELS
                    "experience" -> SkinCostType.XP_POINTS
                    else -> {
                        warn("cost_type XP: cost must be 'level' or 'experience' (got '$cost'), treating as FREE")
                        return SkinCost.FREE
                    }
                }
                SkinCost(xpType, null, wholeAmount(raw, warn))
            }
            else -> SkinCost(SkinCostType.MONEY, null, raw)
        }
    }

    /**
     * The one price of `skins_global_price`, or null when the option is off or its values are unusable. Unusable values
     * keep the packs' own prices on (a typo must never make every skin free); `warn` says why. SELF is not allowed
     * (there is no own block to take); FREE is, and makes every skin free.
     * @param isItem whether a material name is a real item the server knows.
     */
    fun parseAllPrice(
        enabled: Boolean,
        costType: String?,
        cost: String?,
        amount: Any?,
        isItem: (String) -> Boolean = { true },
        warn: (String) -> Unit = {}
    ): SkinCost? {
        if (!enabled) return null
        val type = costType?.trim()?.uppercase().orEmpty()
        if (type == "FREE") return SkinCost.FREE
        if (type !in setOf("ITEM", "XP", "MONEY")) {
            warn("skins_global_price.cost_type '${costType.orEmpty()}' is not one of FREE, ITEM, XP or MONEY, so the skin packs' own prices are used")
            return null
        }
        val parsed = parse(type, cost, amount, "")
        if (parsed.isFree) {
            warn("skins_global_price needs an amount above 0 (and a cost item for ITEM, level or experience for XP), so the skin packs' own prices are used")
            return null
        }
        if (parsed.type == SkinCostType.ITEM) {
            val material = materialOf(parsed.item)
            if (material == null || !isItem(material)) {
                warn("skins_global_price.cost '${parsed.item}' is not an item the server knows, so the skin packs' own prices are used")
                return null
            }
        }
        return parsed
    }

    /** Material name for a normalised item id (`minecraft:oak_log` -> `OAK_LOG`); null for other namespaces or blank. */
    fun materialOf(itemId: String?): String? {
        val id = itemId?.trim()?.lowercase().orEmpty()
        if (!id.startsWith("minecraft:")) return null
        return id.removePrefix("minecraft:").uppercase().ifEmpty { null }
    }

    /** `Oak_Log` / `minecraft:oak_log` -> `minecraft:oak_log`; null if blank or malformed. */
    fun normalizeItemId(raw: String?): String? {
        val s = raw?.trim()?.lowercase().orEmpty()
        if (s.isEmpty()) return null
        val id = if (':' in s) s else "minecraft:$s"
        return if (Regex("[a-z0-9_.-]+:[a-z0-9_./-]+").matches(id)) id else null
    }

    private fun wholeAmount(raw: Double, warn: (String) -> Unit): Double {
        val rounded = Math.round(raw).coerceAtLeast(1L).toDouble()
        if (rounded != raw) warn("amount $raw is not a whole number, using ${rounded.toLong()}")
        return rounded
    }
}
