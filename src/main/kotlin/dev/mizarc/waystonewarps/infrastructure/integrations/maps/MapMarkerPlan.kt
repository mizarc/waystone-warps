package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID

/**
 * What a waystone event does to the markers of a web map, as plain data: [WebMapIntegration] only carries the change
 * out with the map's own API. One rule for every map ([MapMarkerPolicy]), so a private waystone never reaches one.
 */
object MapMarkerPlan {
    /** Take the marker [remove] off the map (if not null), then put [add] on it (if not null). */
    class Change(val remove: UUID?, val add: Warp?)

    /** The waystones a (re)load puts on the map, and how many the policy kept off. */
    class ReloadPlan(val show: List<Warp>, val hidden: Int)

    fun created(warp: Warp, settings: MapSettings): Change =
        Change(null, warp.takeIf { MapMarkerPolicy.shouldShow(it, settings) })

    /** Always removes first, so a move to another world or a lock that hides the waystone leaves no stale marker. */
    fun updated(newWarp: Warp, settings: MapSettings): Change =
        Change(newWarp.id, newWarp.takeIf { MapMarkerPolicy.shouldShow(it, settings) })

    fun deleted(warp: Warp): Change = Change(warp.id, null)

    fun reload(warps: Collection<Warp>, settings: MapSettings): ReloadPlan {
        val show = warps.filter { MapMarkerPolicy.shouldShow(it, settings) }
        return ReloadPlan(show, warps.size - show.size)
    }

    /** The waystones of one world that the policy allows, for a map that rebuilds a layer per world. */
    fun forWorld(warps: Collection<Warp>, worldId: UUID, settings: MapSettings): List<Warp> =
        warps.filter { it.worldId == worldId && MapMarkerPolicy.shouldShow(it, settings) }
}
