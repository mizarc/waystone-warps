package dev.mizarc.waystonewarps.domain.inactive

import dev.mizarc.waystonewarps.domain.warps.Warp
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Which waystones count as abandoned. A waystone is inactive only when ALL of these hold:
 * - its owner and every co-owner were last seen more than N days ago,
 * - nobody has visited, discovered or created it within N days.
 *
 * A player whose last visit is unknown (the server has no play data for them) is never taken as gone: a waystone
 * with such a person is left alone, because deleting or opening someone's waystone on a guess is worse than keeping it.
 */
object InactiveWarps {
    /**
     * One waystone as the check sees it. [people] are the owner and the co-owners; [lastWaystoneActivity] is the
     * latest of its creation and every visit or discovery of it.
     */
    class Entry(val warp: Warp, val people: Set<UUID>, val lastWaystoneActivity: Instant)

    /** A waystone found inactive; [lastActivity] is the most recent sign of life from anyone or anything. */
    class Inactive(val warp: Warp, val lastActivity: Instant)

    /** The entries whose waystone itself has been quiet for [days] days. Only their people need looking up. */
    fun candidates(entries: List<Entry>, now: Instant, days: Int): List<Entry> {
        if (days <= 0) return emptyList()
        val cutoff = cutoff(now, days)
        return entries.filter { it.lastWaystoneActivity.isBefore(cutoff) }
    }

    /**
     * The inactive waystones among [entries], the quietest first (then by id, so the order never changes between
     * runs). [lastSeen] says when a player was last seen, or null when unknown. [days] of 0 or less finds nothing.
     */
    fun find(entries: List<Entry>, now: Instant, days: Int, lastSeen: (UUID) -> Instant?): List<Inactive> {
        val cutoff = cutoff(now, days)
        val found = ArrayList<Inactive>()
        for (entry in candidates(entries, now, days)) {
            var latest = entry.lastWaystoneActivity
            var allGone = true
            for (person in entry.people) {
                val seen = lastSeen(person)
                if (seen == null || !seen.isBefore(cutoff)) {
                    allGone = false
                    break
                }
                if (seen.isAfter(latest)) latest = seen
            }
            if (allGone) found += Inactive(entry.warp, latest)
        }
        return found.sortedWith(compareBy<Inactive> { it.lastActivity }.thenBy { it.warp.id })
    }

    /** Whole days between [since] and [now] (never negative). */
    fun daysAgo(since: Instant, now: Instant): Long = Duration.between(since, now).toDays().coerceAtLeast(0)

    private fun cutoff(now: Instant, days: Int): Instant = now.minus(Duration.ofDays(days.toLong().coerceAtLeast(0)))
}
