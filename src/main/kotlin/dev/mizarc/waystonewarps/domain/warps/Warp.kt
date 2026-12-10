package dev.mizarc.waystonewarps.domain.warps

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.time.Instant
import java.util.*

/**
 * Stores Warp information.
 * @property id The unique identifier.
 * @property playerId The player that owns the warp. It only changes when an admin gives the waystone to someone else.
 * @property name The name of the warp.
 * @property worldId The world the warp is in.
 * @property position The position in the world.
 * @property icon The name of the material to use as an icon.
 * @property paidCost What the player actually paid to place this waystone beyond their free limit, in the form written
 * by PaidCosts, or null if it was free. It is what a refund gives back.
 * @property skinPaidCost What was paid for the current skin, in the same form (plus the payer), or null if it was free or unpaid, or `NONE` if it was deliberately changed for free in creative mode.
 */
class Warp(val id: UUID, @Volatile var playerId: UUID, val creationTime: Instant, @Volatile var name: String,
           @Volatile var worldId: UUID, @Volatile var position: Position3D, @Volatile var icon: String,
           @Volatile var iconMeta: IconMeta, @Volatile var block: String, @Volatile var accessLevel: WarpAccess,
           @Volatile var groupId: UUID? = null, @Volatile var paidCost: String? = null,
           @Volatile var skinPaidCost: String? = null) {
    // The fields are @Volatile because Folia reads a waystone from other regions than the one that changes it (H10 audit)
    @Volatile var breakCount = 3

    private val defaultBreakCount = 3

    /** When the current run of hits began (epoch milliseconds), or -1 if there has not been one. */
    @Volatile var breakWindowStart = -1L

    /**
     * Compiles a new warp based on the minimum details required.
     *
     * @param worldId The unique identifier of the world the claim is to be made in.
     * @param playerId The id of the player who owns the warp.
     * @param position The position of the warp.
     * @param name The name of the claim.
     * @param block The base block being used for the physical appearance.
     */
    constructor(worldId: UUID, playerId: UUID, position: Position3D, name: String, block: String) : this(
        UUID.randomUUID(), playerId, Instant.now(), name, worldId, position, "LODESTONE", IconMeta(), block, WarpAccess.PUBLIC)

    /**
     * Counts one hit on the waystone and returns how many hits are still needed to break it. Hits only add up within
     * [breakWindowMillis] of the first one; after that the count starts again from the beginning. Nothing runs in the
     * background: the window is worked out from the time of the hit.
     */
    fun registerBreakHit(nowMillis: Long = System.currentTimeMillis()): Int {
        if (breakWindowStart < 0L || nowMillis - breakWindowStart >= breakWindowMillis) {
            breakCount = defaultBreakCount
            breakWindowStart = nowMillis
        }
        breakCount -= 1
        return breakCount
    }

    /**
     * Creates a deep copy of this Warp object.
     * @return A new Warp instance with the same property values as this one.
     */
    fun copy(): Warp {
        return Warp(
            id = UUID.fromString(id.toString()),
            playerId = UUID.fromString(playerId.toString()),
            creationTime = Instant.ofEpochMilli(creationTime.toEpochMilli()),
            name = name,
            worldId = UUID.fromString(worldId.toString()),
            position = position.copy(),
            icon = icon,
            iconMeta = IconMeta(
                schemaVersion = iconMeta.schemaVersion,
                strings = iconMeta.strings.toList(),
                floats = iconMeta.floats.toList(),
                flags = iconMeta.flags.toList(),
                colorsArgb = iconMeta.colorsArgb.toList(),
                potionTypeKey = iconMeta.potionTypeKey,
                leatherColorRgb = iconMeta.leatherColorRgb,
                trimPatternKey = iconMeta.trimPatternKey,
                trimMaterialKey = iconMeta.trimMaterialKey,
                bannerBaseColor = iconMeta.bannerBaseColor,
                bannerPatterns = iconMeta.bannerPatterns.toList(),
                skullTextureValue = iconMeta.skullTextureValue,
                skullTextureSignature = iconMeta.skullTextureSignature,
                fireworkStarColorRgb = iconMeta.fireworkStarColorRgb
            ),
            block = block,
            accessLevel = accessLevel,
            groupId = groupId,
            paidCost = paidCost,
            skinPaidCost = skinPaidCost
        ).also {
            it.breakCount = this.breakCount
            it.breakWindowStart = this.breakWindowStart
        }
    }

    private companion object {
        /** How long after the first hit the hits still count towards breaking the waystone. */
        const val breakWindowMillis = 10_000L
    }
}
