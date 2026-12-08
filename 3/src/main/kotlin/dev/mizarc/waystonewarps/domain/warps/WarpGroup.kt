package dev.mizarc.waystonewarps.domain.warps

import IconMeta
import java.util.UUID

/**
 * A named collection of warps. [icon] is the material name shown for the group, or null to use the default icon.
 */
class WarpGroup(
    val id: UUID,
    val createdBy: UUID,
    var name: String,
    var icon: String? = null,
    var iconMeta: IconMeta = IconMeta()
)
