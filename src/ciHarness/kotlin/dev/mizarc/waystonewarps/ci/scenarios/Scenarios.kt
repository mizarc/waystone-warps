package dev.mizarc.waystonewarps.ci.scenarios

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.application.actions.world.MoveWarp
import dev.mizarc.waystonewarps.application.results.MoveWarpResult
import dev.mizarc.waystonewarps.domain.positioning.DisplayPlacement
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpRepository

/** One scenario: [id] is the name on the CI-HARNESS lines, [spot] its own far-away chunk. */
class Scenario(val id: String, val spot: Spot, val run: (Ctx, Spot) -> Unit)

/** What a healthy waystone shows: three block displays and the hologram. */
private val HEALTHY = Shown(3, 1)
private val GONE = Shown(0, 0)

object Scenarios {
    val all: List<Scenario> = listOf(
        Scenario("create", Spot(400, 400), ::create),
        Scenario("displays", Spot(402, 400), ::displays),
        Scenario("chunk-cycle", Spot(404, 400), ::chunkCycle),
        Scenario("reload", Spot(406, 400), ::reload),
        Scenario("move", Spot(408, 400), ::move),
        Scenario("delete-unloaded", Spot(410, 400), ::deleteUnloaded),
        Scenario("delete-restore", Spot(412, 400), ::deleteRestore),
        Scenario("orphan-sweep", Spot(414, 400), ::orphanSweep)
    )
}

private fun create(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-create")
    c.check(c.get<WarpRepository>().getById(warp.id) != null, "the repository does not find the new waystone")
    c.check(WaystoneWarps.api.getWarpById(warp.id) != null, "WaystoneWarps.api does not find the new waystone")
    c.check(warp.position == Position3D(s.x, s.y, s.z), "the waystone is at ${warp.position}, not where it was created")
    c.waitStructure("after create", s, s.x)
}

private fun displays(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-displays")
    c.settled("after create", s, warp.id, HEALTHY)
}

private fun chunkCycle(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-cycle")
    c.settled("after create", s, warp.id, HEALTHY)
    for (round in 1..3) {
        c.unload(s)
        c.load(s)
        c.settled("after unload/load $round", s, warp.id, HEALTHY)
        c.waitStructure("after unload/load $round", s, s.x)
    }
}

private fun reload(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-reload")
    c.settled("after create", s, warp.id, HEALTHY)
    c.unload(s)
    c.command("ww reload")   // while the chunk is unloaded
    c.sleep(2000)
    c.load(s)
    c.settled("after reload with the chunk unloaded", s, warp.id, HEALTHY)
    c.command("ww reload")   // and with it loaded
    c.sleep(2000)
    c.settled("after reload with the chunk loaded", s, warp.id, HEALTHY)
    c.check(c.get<WarpRepository>().getById(warp.id) != null, "the waystone is gone after reloading")
}

private fun move(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-move")
    c.settled("after create", s, warp.id, HEALTHY)
    val result = c.at(c.loc(s)) {
        c.get<MoveWarp>().execute(c.owner, warp.id, c.world.uid, Position3D(s.movedX, s.y, s.z), false, false)
    }
    c.check(result == MoveWarpResult.SUCCESS, "MoveWarp returned $result")
    c.waitAir("old spot after move", s, s.x)
    c.waitStructure("new spot after move", s, s.movedX)
    c.settled("after move", s, warp.id, HEALTHY)
    val far = c.seen(s, warp.id).filter { !DisplayPlacement.isNearWaystone(s.movedX, s.y, s.z, it.x, it.y, it.z) }
    c.check(far.isEmpty(), "displays did not follow the move: $far")
    c.check(c.get<WarpRepository>().getById(warp.id)?.position == Position3D(s.movedX, s.y, s.z), "the stored position is not the new one")
}

private fun deleteUnloaded(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-delete-unloaded")
    c.settled("after create", s, warp.id, HEALTHY)
    c.unload(s)
    c.command("ww waystones delete ${c.idPrefix(warp)}")   // the chunk is unloaded: the plugin has to load it
    c.check(c.get<WarpRepository>().getById(warp.id) == null, "the waystone is still in the repository after delete")
    c.load(s)
    c.waitFor("displays to be gone after delete", 15, { c.shown(s, warp.id) }, { it == GONE })
    c.waitReverted("after delete", s, s.x)
    c.unload(s)
    c.load(s)
    c.settled("after the next load", s, warp.id, GONE)
    c.waitReverted("after the next load", s, s.x)
}

private fun deleteRestore(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-restore")
    c.settled("after create", s, warp.id, HEALTHY)
    c.command("ww waystones delete ${c.idPrefix(warp)}")
    c.waitFor("displays to be gone after delete", 15, { c.shown(s, warp.id) }, { it == GONE })
    c.waitReverted("after delete", s, s.x)
    val trash = c.trashEntries(warp.id)
    c.check(trash == 1, "expected exactly one trash entry for the deleted waystone, found $trash")
    c.command("ww waystones restore ${c.idPrefix(warp)}")
    c.waitUntil("the restored waystone in the repository", 15) { c.get<WarpRepository>().getById(warp.id) != null }
    c.waitStructure("after restore", s, s.x)
    c.settled("after restore", s, warp.id, HEALTHY)
}

private fun orphanSweep(c: Ctx, s: Spot) {
    c.load(s)
    val warp = c.create(s, "ci-orphan")
    c.settled("after create", s, warp.id, HEALTHY)
    c.unload(s)
    c.global { c.get<WarpRepository>().remove(warp.id) }   // the waystone vanishes while its chunk is unloaded
    c.load(s)
    c.waitFor("orphan displays to be swept after the load", 20, { c.shown(s, warp.id) }, { it == GONE })
    c.settled("after the sweep", s, warp.id, GONE)
}
