package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.skins.SkinEffect
import dev.mizarc.waystonewarps.domain.skins.SkinEffects
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Registry
import org.bukkit.SoundCategory

/**
 * Plays the sounds and particles a skin defines in its pack file. Must be called on the thread that owns the
 * location. A skin without effects, an unknown skin key or a failing sound does nothing and never throws.
 */
class SkinEffectPlayer(private val skins: SkinCatalogSource) {
    /** Played where the player stood when the teleport started. [skinKey] is the skin of the waystone they travel to. */
    fun departure(location: Location, skinKey: String?) = play(location, skinKey) { it.departure }

    /** Played where the player landed. [skinKey] is the skin of the waystone they travelled to. */
    fun arrival(location: Location, skinKey: String?) = play(location, skinKey) { it.arrival }

    private fun play(location: Location, skinKey: String?, pick: (SkinEffects) -> SkinEffect) {
        val effect = pick(skins.catalog.get(skinKey)?.effects ?: return)
        if (effect.isNone) return
        val world = location.world ?: return
        runCatching {
            effect.sound?.let { world.playSound(location, it, SoundCategory.PLAYERS, 1.0f, 1.0f) }
            effect.particle?.let { name ->
                val particle = particleOf(name) ?: return@let
                world.spawnParticle(particle, location.clone().add(0.0, 1.0, 0.0), 30, 0.3, 0.5, 0.3, 0.02)
            }
        }
    }

    companion object {
        /** The particle with this (uppercase) name, or null if there is none or it needs extra data (dust, items, blocks). */
        fun particleOf(name: String): Particle? {
            val particle = runCatching { Registry.PARTICLE_TYPE.get(NamespacedKey.minecraft(name.lowercase())) }.getOrNull()
            return particle?.takeIf { it.dataType == Void::class.java }
        }
    }
}
