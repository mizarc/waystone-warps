package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess

/** Which waystones get a marker. One rule for every map, so a private waystone cannot leak onto one of them. */
object MapMarkerPolicy {
    fun shouldShow(accessLevel: WarpAccess, settings: MapSettings): Boolean = accessLevel in settings.visibleAccessLevels

    fun shouldShow(warp: Warp, settings: MapSettings): Boolean = shouldShow(warp.accessLevel, settings)
}