package dev.mizarc.waystonewarps.domain.skins

/**
 * A sound and a particle a skin plays at one moment of a teleport. Either may be missing.
 * @param sound a sound key such as `block.amethyst_block.chime` (a resource pack key like `mypack:teleport` also works).
 * @param particle the (uppercase) name of a particle that needs no extra data, such as `END_ROD`.
 */
data class SkinEffect(val sound: String? = null, val particle: String? = null) {
    val isNone: Boolean get() = sound == null && particle == null

    companion object {
        val NONE = SkinEffect()
    }
}

/**
 * What a skin plays when a player is teleported to a waystone that wears it: [departure] where the player stood and
 * [arrival] where they land. Both are played on top of the normal teleport effects, never instead of them.
 */
data class SkinEffects(val departure: SkinEffect = SkinEffect.NONE, val arrival: SkinEffect = SkinEffect.NONE) {
    val isNone: Boolean get() = departure.isNone && arrival.isNone

    companion object {
        val NONE = SkinEffects()

        /**
         * Cleans up a sound key from a pack file. Returns null when it cannot be a real sound key. Vanilla keys
         * always contain a dot (`entity.player.levelup`), so `ENTITY_PLAYER_LEVELUP` is refused instead of silently
         * playing nothing; a key with a namespace other than `minecraft` (a resource pack) is allowed without a dot.
         */
        fun normalizeSound(raw: Any?): String? {
            val text = raw?.toString()?.trim()?.lowercase().orEmpty()
            if (text.isEmpty() || !SOUND_KEY.matches(text)) return null
            val namespace = if (text.contains(':')) text.substringBefore(':') else "minecraft"
            val path = text.substringAfter(':')
            if (namespace == "minecraft") return if (path.contains('.')) text else null
            return text
        }

        /** `minecraft:End Rod` -> `END_ROD`; null if blank. */
        fun normalizeParticle(raw: Any?): String? {
            val text = raw?.toString()?.trim()?.lowercase()?.removePrefix("minecraft:")?.replace(' ', '_').orEmpty()
            return text.uppercase().ifEmpty { null }
        }

        private val SOUND_KEY = Regex("^([a-z0-9_.-]+:)?[a-z0-9_./-]+$")
    }
}
