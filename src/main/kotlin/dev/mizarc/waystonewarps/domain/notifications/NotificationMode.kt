package dev.mizarc.waystonewarps.domain.notifications

/**
 * How a player wants to be told that someone discovered one of their waystones.
 * [NONE] mutes every waystone for that player without touching their per-waystone settings.
 */
enum class NotificationMode {
    BOTH,
    ACTION_BAR,
    CHAT,
    NONE;

    val sendsChat: Boolean get() = this == BOTH || this == CHAT
    val sendsActionBar: Boolean get() = this == BOTH || this == ACTION_BAR

    /** The mode that follows this one when the player presses the cycle button. */
    fun next(): NotificationMode = entries[(ordinal + 1) % entries.size]

    companion object {
        /** Used for players who have never changed the setting. */
        val DEFAULT = ACTION_BAR
    }
}
