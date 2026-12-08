package dev.mizarc.waystonewarps.domain.coowner

/**
 * One thing a co-owner may be allowed to do on a waystone. The bit values are stored in the database, so they must
 * never change or be reused. Deleting the waystone and appointing co-owners are not here on purpose: those stay with
 * the owner.
 */
enum class CoOwnerPermission(val bit: Int) {
    /** Switch between public and private. */
    ACCESS(1),
    /** Manage who is whitelisted. */
    PLAYERS(2),
    /** Rename the waystone. */
    RENAME(4),
    /** Change the icon. */
    ICON(8),
    /** Change the skin. */
    SKIN(16),
    /** Put the waystone in a group or take it out. */
    GROUP(32),
    /** Move the waystone. */
    MOVE(64)
}

/**
 * What a co-owner may do on one waystone: a set of [CoOwnerPermission]s kept as bits, which is also how it is stored.
 * Immutable; the `with`/`without` functions return a changed copy.
 */
data class CoOwnerPermissions(val mask: Int) {
    fun has(permission: CoOwnerPermission): Boolean = mask and permission.bit != 0

    fun with(permission: CoOwnerPermission): CoOwnerPermissions = CoOwnerPermissions(mask or permission.bit)

    fun without(permission: CoOwnerPermission): CoOwnerPermissions = CoOwnerPermissions(mask and permission.bit.inv())

    fun withState(permission: CoOwnerPermission, allowed: Boolean): CoOwnerPermissions =
        if (allowed) with(permission) else without(permission)

    fun toggled(permission: CoOwnerPermission): CoOwnerPermissions = withState(permission, !has(permission))

    /** The permissions that are on, in the order they are declared. */
    fun granted(): List<CoOwnerPermission> = CoOwnerPermission.entries.filter { has(it) }

    val isEmpty: Boolean get() = mask == 0

    companion object {
        val NONE = CoOwnerPermissions(0)

        /** Everything. This is what every co-owner had before permissions existed, and what a new co-owner starts with. */
        val ALL = CoOwnerPermissions(CoOwnerPermission.entries.fold(0) { bits, permission -> bits or permission.bit })

        /**
         * Reads permission names from the config (`coowner_default_permissions`). Names are matched without regard to
         * case, and `ALL` means everything. Names that match nothing are left out of the result and returned in
         * [NamedPermissions.unknown] so the config check can report them. An empty list gives [NONE].
         */
        fun fromNames(names: Collection<String>): NamedPermissions {
            var result = NONE
            val unknown = ArrayList<String>()
            for (raw in names) {
                val name = raw.trim()
                if (name.isEmpty()) continue
                val permission = CoOwnerPermission.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                when {
                    permission != null -> result = result.with(permission)
                    name.equals("ALL", ignoreCase = true) -> result = ALL
                    else -> unknown += name
                }
            }
            return NamedPermissions(result, unknown)
        }

        fun of(vararg permissions: CoOwnerPermission): CoOwnerPermissions =
            CoOwnerPermissions(permissions.fold(0) { bits, permission -> bits or permission.bit })

        /** Reads the stored number. A missing value means everything (rows from before the column existed); unknown bits are dropped. */
        fun fromStored(value: Int?): CoOwnerPermissions = if (value == null) ALL else CoOwnerPermissions(value and ALL.mask)
    }
}

/** What [CoOwnerPermissions.fromNames] found: the permissions that were named and the names that matched nothing. */
class NamedPermissions(val permissions: CoOwnerPermissions, val unknown: List<String>)
