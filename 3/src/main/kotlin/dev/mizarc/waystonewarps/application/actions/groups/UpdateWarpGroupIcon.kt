package dev.mizarc.waystonewarps.application.actions.groups

import IconMeta
import dev.mizarc.waystonewarps.domain.warps.WarpGroupRepository
import java.util.UUID

class UpdateWarpGroupIcon(private val warpGroupRepository: WarpGroupRepository) {
    /** Sets the icon of a group. A null [icon] goes back to the default group icon. Returns false if the group no longer exists. */
    fun execute(groupId: UUID, icon: String?, iconMeta: IconMeta = IconMeta()): Boolean {
        val group = warpGroupRepository.getById(groupId) ?: return false
        group.icon = icon
        group.iconMeta = iconMeta
        warpGroupRepository.update(group)
        return true
    }
}
