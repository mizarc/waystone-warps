package dev.mizarc.waystonewarps.ci.scenarios

import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.ChunkUnloadEvent
import org.bukkit.event.world.EntitiesUnloadEvent
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import org.bukkit.util.BoundingBox
import org.koin.core.context.GlobalContext
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A scenario failed: the message goes on the CI-HARNESS FAIL line. */
class Fail(message: String) : RuntimeException(message)

/** Where a scenario builds its waystone: a block in chunk ([cx], [cz]), far from spawn. [movedX] is the move target (same chunk). */
class Spot(val cx: Int, val cz: Int, val y: Int = 100) {
    val x = cx * 16 + 4
    val z = cz * 16 + 8
    val movedX = x + 5
}

/** One display of a waystone: block display or not (the hologram), and where it is. */
data class Seen(val block: Boolean, val x: Double, val y: Double, val z: Double)

/** How many displays a waystone has: block displays (3 expected) and text displays (the hologram, 1 expected). */
data class Shown(val blocks: Int, val texts: Int)

/**
 * Everything a scenario needs. Scenarios run on ONE worker thread and block while a step runs on the region thread that
 * owns the location it touches (the same call on Paper and Folia). Koin objects are fetched fresh on every call.
 */
class Ctx(val plugin: Plugin) : Listener {
    val world: World = Bukkit.getWorlds()[0]
    val owner: UUID = UUID.fromString("00000000-0000-4000-8000-00000000c1c1")
    private val tagKey: NamespacedKey = NamespacedKey.fromString("waystones:warp_id")!!
    private val chunkUnloads = ConcurrentHashMap<Long, AtomicInteger>()
    private val entityUnloads = ConcurrentHashMap<Long, AtomicInteger>()

    init {
        Bukkit.getPluginManager().registerEvents(this, plugin)
    }

    inline fun <reified T : Any> get(): T = GlobalContext.get().get<T>()

    private fun key(cx: Int, cz: Int): Long = (cx.toLong() shl 32) xor (cz.toLong() and 0xffffffffL)

    @EventHandler
    fun onChunkUnload(event: ChunkUnloadEvent) {
        chunkUnloads.computeIfAbsent(key(event.chunk.x, event.chunk.z)) { AtomicInteger() }.incrementAndGet()
    }

    @EventHandler
    fun onEntitiesUnload(event: EntitiesUnloadEvent) {
        entityUnloads.computeIfAbsent(key(event.chunk.x, event.chunk.z)) { AtomicInteger() }.incrementAndGet()
    }

    // ---------- checks and waiting ----------

    fun check(ok: Boolean, message: String) {
        if (!ok) throw Fail(message)
    }

    fun sleep(millis: Long) = Thread.sleep(millis)

    /** Probes every 250 ms until [ok] accepts the value; fails after [capSec] seconds and names the last value seen. */
    fun <T> waitFor(what: String, capSec: Long, probe: () -> T, ok: (T) -> Boolean): T {
        val deadline = System.nanoTime() + capSec * 1_000_000_000L
        while (true) {
            val value = probe()
            if (ok(value)) return value
            if (System.nanoTime() > deadline) throw Fail("timeout after ${capSec}s waiting for $what (last seen: $value)")
            Thread.sleep(250)
        }
    }

    fun waitUntil(what: String, capSec: Long, cond: () -> Boolean) {
        waitFor(what, capSec, cond) { it }
    }

    // ---------- running on the right thread ----------

    private fun <T> await(future: CompletableFuture<T>): T {
        try {
            return future.get(30, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    /** Runs [f] on the region thread that owns [location] (its chunk must be loaded) and returns what it returned. */
    fun <T> at(location: Location, f: () -> T): T {
        val future = CompletableFuture<T>()
        Bukkit.getRegionScheduler().execute(plugin, location, Runnable {
            try { future.complete(f()) } catch (t: Throwable) { future.completeExceptionally(t) }
        })
        return await(future)
    }

    /** Like [at] but does not wait and ignores any failure (used for unload requests, which may find the chunk gone). */
    fun fire(location: Location, f: () -> Unit) {
        try {
            Bukkit.getRegionScheduler().execute(plugin, location, Runnable { runCatching(f) })
        } catch (_: Throwable) {
            // nothing to do: the chunk or the scheduler is already gone
        }
    }

    /** Runs [f] on the global thread (console commands run there on Folia, on the main thread on Paper). */
    fun <T> global(f: () -> T): T {
        val future = CompletableFuture<T>()
        Bukkit.getGlobalRegionScheduler().execute(plugin, Runnable {
            try { future.complete(f()) } catch (t: Throwable) { future.completeExceptionally(t) }
        })
        return await(future)
    }

    fun command(text: String) {
        val ran = global { Bukkit.dispatchCommand(Bukkit.getConsoleSender(), text) }
        check(ran, "the console command '$text' was not run")
    }

    // ---------- chunks ----------

    fun loc(spot: Spot): Location = Location(world, spot.x + 0.5, spot.y.toDouble(), spot.z + 0.5)

    /** Loads the chunk (generating it) and keeps it loaded with a plugin ticket until [unload]. */
    fun load(spot: Spot) {
        await(world.getChunkAtAsync(spot.cx, spot.cz, true))
        at(loc(spot)) { world.addPluginChunkTicket(spot.cx, spot.cz, plugin) }
    }

    /** Releases the ticket, asks for the unload and waits (cap 30 s) for the unload events. Fails if the chunk stays loaded. */
    fun unload(spot: Spot) {
        val k = key(spot.cx, spot.cz)
        val chunksBefore = chunkUnloads[k]?.get() ?: 0
        val entitiesBefore = entityUnloads[k]?.get() ?: 0
        val request = {
            world.removePluginChunkTicket(spot.cx, spot.cz, plugin)
            world.unloadChunkRequest(spot.cx, spot.cz)
            Unit
        }
        fire(loc(spot), request)
        val deadline = System.nanoTime() + 30_000_000_000L
        var polls = 0
        while ((chunkUnloads[k]?.get() ?: 0) <= chunksBefore) {
            if (System.nanoTime() > deadline) throw Fail("chunk ${spot.cx},${spot.cz} did not unload within 30 s (no ChunkUnloadEvent)")
            Thread.sleep(500)
            polls++
            if (polls % 4 == 0) fire(loc(spot), request)   // a temporary ticket may have blocked the first request
        }
        // The entities of the chunk are saved a little later; wait for that too, but do not fail on it
        val entityDeadline = System.nanoTime() + 10_000_000_000L
        while ((entityUnloads[k]?.get() ?: 0) <= entitiesBefore && System.nanoTime() < entityDeadline) Thread.sleep(250)
        Thread.sleep(500)
    }

    // ---------- the waystone ----------

    fun skinBlocks(): List<String> =
        get<SkinCatalogSource>().catalog.get(SKIN)?.blocks ?: throw Fail("skin $SKIN is not in the catalog")

    fun create(spot: Spot, name: String): Warp {
        val result = at(loc(spot)) {
            get<CreateWarp>().execute(owner, name, Position3D(spot.x, spot.y, spot.z), world.uid, SKIN)
        }
        return (result as? CreateWarpResult.Success)?.warp ?: throw Fail("CreateWarp returned $result")
    }

    fun idPrefix(warp: Warp): String = warp.id.toString().take(8)

    fun blockAt(spot: Spot, x: Int, y: Int): Material = at(loc(spot)) { world.getBlockAt(x, y, spot.z).type }

    /** The skin's top block at the waystone and its slab one block below. */
    fun waitStructure(what: String, spot: Spot, x: Int) {
        val blocks = skinBlocks()
        val top = Material.valueOf(blocks[1])
        val bottom = Material.valueOf(blocks[4])
        waitFor("$what: $top at the waystone and $bottom below it", 10,
            { blockAt(spot, x, spot.y) to blockAt(spot, x, spot.y - 1) }, { it.first == top && it.second == bottom })
    }

    /** What deleting a waystone leaves: a plain lodestone on its base block. */
    fun waitReverted(what: String, spot: Spot, x: Int) {
        val base = Material.valueOf(SKIN)
        waitFor("$what: LODESTONE with $base below it", 10,
            { blockAt(spot, x, spot.y) to blockAt(spot, x, spot.y - 1) }, { it.first == Material.LODESTONE && it.second == base })
    }

    fun waitAir(what: String, spot: Spot, x: Int) {
        waitFor("$what: air where the waystone was", 10,
            { blockAt(spot, x, spot.y) to blockAt(spot, x, spot.y - 1) }, { it.first == Material.AIR && it.second == Material.AIR })
    }

    // ---------- displays ----------

    /** Every display tagged with the waystone's id (PDC waystones:warp_id) around the spot. */
    fun seen(spot: Spot, id: UUID): List<Seen> = at(loc(spot)) {
        world.getNearbyEntities(BoundingBox.of(loc(spot), 8.0, 8.0, 8.0))
            .filterIsInstance<Display>()
            .filter { it.persistentDataContainer.get(tagKey, PersistentDataType.STRING) == id.toString() }
            .map { Seen(it is BlockDisplay, it.location.x, it.location.y, it.location.z) }
    }

    fun shown(spot: Spot, id: UUID): Shown {
        val all = seen(spot, id)
        return Shown(all.count { it.block }, all.count { !it.block })
    }

    /** Waits (cap 15 s) until the displays are exactly [expected], then watches 2.5 s more: nothing may be added or removed. */
    fun settled(what: String, spot: Spot, id: UUID, expected: Shown) {
        waitFor("$what: displays to be $expected", 15, { shown(spot, id) }, { it == expected })
        Thread.sleep(2500)
        val now = shown(spot, id)
        if (now != expected) throw Fail("$what: displays changed to $now after settling (expected $expected)")
    }

    fun trashEntries(id: UUID): Int = get<dev.mizarc.waystonewarps.application.actions.administration.FindDeletedWarps>()
        .byOwner(owner).count { it.warp.id == id }

    // ---------- cleanup ----------

    /** Deletes every waystone of the fake owner, wipes the blocks and any tagged display at the spots and frees their chunks. */
    fun cleanup(spots: List<Spot>) {
        try {
            for (warp in get<WarpRepository>().getByPlayer(owner)) {
                await(world.getChunkAtAsync(warp.position.x shr 4, warp.position.z shr 4, true))
                val where = Location(world, warp.position.x + 0.5, warp.position.y.toDouble(), warp.position.z + 0.5)
                at(where) { get<DeleteWarp>().execute(warp.id) }
            }
            for (spot in spots) {
                await(world.getChunkAtAsync(spot.cx, spot.cz, true))
                at(loc(spot)) {
                    for (x in listOf(spot.x, spot.movedX)) {
                        world.getBlockAt(x, spot.y, spot.z).type = Material.AIR
                        world.getBlockAt(x, spot.y - 1, spot.z).type = Material.AIR
                    }
                    world.getNearbyEntities(BoundingBox.of(loc(spot), 12.0, 12.0, 12.0)).filterIsInstance<Display>()
                        .filter { it.persistentDataContainer.has(tagKey, PersistentDataType.STRING) }.forEach { it.remove() }
                    world.removePluginChunkTicket(spot.cx, spot.cz, plugin)
                }
            }
        } catch (t: Throwable) {
            plugin.logger.info("CI-HARNESS NOTE cleanup failed: $t")
        }
    }

    companion object {
        /** A real skin of the default skin pack: an unknown name would make Waystones log a warning. */
        const val SKIN = "SMOOTH_STONE"
    }
}
