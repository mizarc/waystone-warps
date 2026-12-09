package dev.mizarc.waystonewarps.infrastructure.services

/**
 * The pure rules behind the `waystonewarps.warp_limit.N`, `teleport_cost.N`, `teleport_cooldown.N` and
 * `teleport_timer.N` permission nodes. Bukkit only supplies two things: whether the player has the `.*` node
 * ([wildcard], answered by `hasPermission`) and the list of nodes with their value ([nodes], read only when there is
 * no wildcard). Null means "no node", so the config default applies. Negated (false) nodes never count.
 */
object PermissionNodes {
    private val limitNode = Regex("""^waystonewarps.warp_limit\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val costNode = Regex("""^waystonewarps.teleport_cost\.(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)
    private val cooldownNode = Regex("""^waystonewarps.teleport_cooldown\.(\d+)$""", RegexOption.IGNORE_CASE)
    private val timerNode = Regex("""^waystonewarps.teleport_timer\.(\d+)$""", RegexOption.IGNORE_CASE)

    const val LIMIT_WILDCARD = "waystonewarps.warp_limit.*"
    const val COST_WILDCARD = "waystonewarps.teleport_cost.*"
    const val COOLDOWN_WILDCARD = "waystonewarps.teleport_cooldown.*"
    const val TIMER_WILDCARD = "waystonewarps.teleport_timer.*"

    /** The highest limit; [Int.MAX_VALUE] with the wildcard. */
    fun limit(wildcard: Boolean, nodes: () -> Collection<Pair<String, Boolean>>): Int? =
        if (wildcard) Int.MAX_VALUE else maxInt(nodes(), limitNode)

    /** The lowest cost; 0.0 (free) with the wildcard. */
    fun cost(wildcard: Boolean, nodes: () -> Collection<Pair<String, Boolean>>): Double? =
        if (wildcard) 0.0 else minDecimal(nodes(), costNode)

    /** The lowest cooldown in seconds; 0 with the wildcard. */
    fun cooldown(wildcard: Boolean, nodes: () -> Collection<Pair<String, Boolean>>): Int? =
        if (wildcard) 0 else minInt(nodes(), cooldownNode)

    /** The lowest timer in seconds; 0 (instant) with the wildcard. */
    fun timer(wildcard: Boolean, nodes: () -> Collection<Pair<String, Boolean>>): Int? =
        if (wildcard) 0 else minInt(nodes(), timerNode)

    /** The highest whole number captured by [pattern] among the granted nodes. A number above Int.MAX_VALUE is skipped. */
    fun maxInt(nodes: Collection<Pair<String, Boolean>>, pattern: Regex): Int? = ints(nodes, pattern).maxOrNull()

    /** The lowest whole number captured by [pattern] among the granted nodes. A number above Int.MAX_VALUE is skipped. */
    fun minInt(nodes: Collection<Pair<String, Boolean>>, pattern: Regex): Int? = ints(nodes, pattern).minOrNull()

    /** The lowest decimal captured by [pattern] among the granted nodes. */
    fun minDecimal(nodes: Collection<Pair<String, Boolean>>, pattern: Regex): Double? =
        granted(nodes, pattern).mapNotNull { it.toDoubleOrNull() }.minOrNull()

    private fun ints(nodes: Collection<Pair<String, Boolean>>, pattern: Regex): Sequence<Int> =
        granted(nodes, pattern).mapNotNull { it.toIntOrNull() }

    private fun granted(nodes: Collection<Pair<String, Boolean>>, pattern: Regex): Sequence<String> =
        nodes.asSequence().filter { it.second }.mapNotNull { pattern.matchEntire(it.first)?.groupValues?.get(1) }
}
