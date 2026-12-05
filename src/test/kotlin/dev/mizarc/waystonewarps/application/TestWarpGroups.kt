package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.warps.WarpGroupRepository
import java.util.UUID

/** In-memory warp groups. Names match exactly, like the group actions expect after trimming. */
class TestWarpGroups : WarpGroupRepository {
    val groups = LinkedHashMap<UUID, WarpGroup>()
    override fun getAll(): List<WarpGroup> = groups.values.toList()
    override fun getById(id: UUID) = groups[id]
    override fun getByName(name: String) = groups.values.firstOrNull { it.name == name }
    override fun add(group: WarpGroup) { groups[group.id] = group }
    override fun update(group: WarpGroup) { groups[group.id] = group }
    override fun remove(id: UUID) { groups.remove(id) }
}
