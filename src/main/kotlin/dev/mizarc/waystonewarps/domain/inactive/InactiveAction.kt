package dev.mizarc.waystonewarps.domain.inactive

/** What the inactive-owner cleanup does to a waystone it finds (`inactive_owner_action` in config.yml). */
enum class InactiveAction {
    /** Only notes it: one audit entry per waystone, a line in the console, `/ww waystones inactive` lists them. */
    FLAG,

    /** Makes the waystone global (listed for everyone) and keeps it. */
    GLOBAL,

    /** Deletes it like an admin delete: into the trash when soft-delete is on, and the owner's refund is queued. */
    REMOVE;

    companion object {
        /** The action named by [text] (any case); anything else, including nothing, is the harmless [FLAG]. */
        fun parse(text: String?): InactiveAction =
            entries.firstOrNull { it.name.equals(text?.trim(), ignoreCase = true) } ?: FLAG
    }
}
