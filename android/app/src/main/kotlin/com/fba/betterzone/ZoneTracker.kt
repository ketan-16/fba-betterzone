package com.fba.betterzone

/**
 * Decides when a zone change is real enough to say out loud. All times are in milliseconds.
 *
 * A change counts once readings have stayed outside the current zone for [hold]. Hovering on a limit would
 * still flip back and forth, so returning to the zone you just left takes longer while you are within
 * [MARGIN] bpm of the line.
 */
class ZoneTracker {
    var hold = 5_000L

    var current: Int? = null
        private set
    private var previous: Int? = null
    private var changedAt = 0L
    private var outsideSince: Long? = null

    /** Returns the new zone when it should be announced, otherwise null. */
    fun reading(bpm: Int, limits: ZoneLimits, now: Long): Int? {
        val zone = limits.zone(bpm)
        if (zone == current) {
            outsideSince = null
            return null
        }
        val since = outsideSince ?: now.also { outsideSince = it }
        val needed = if (isHovering(bpm, zone, limits, now)) maxOf(hold, SLOW_HOLD) else hold
        if (now - since < needed) return null
        previous = current
        current = zone
        changedAt = now
        outsideSince = null
        return zone
    }

    /** Forget everything, so the next steady zone is announced again. */
    fun reset() {
        current = null
        previous = null
        outsideSince = null
    }

    private fun isHovering(bpm: Int, zone: Int, limits: ZoneLimits, now: Long): Boolean {
        val current = current ?: return false
        if (zone != previous || now - changedAt >= RECENT) return false
        return if (zone < current) bpm >= limits.start(current) - MARGIN else bpm < limits.start(current + 1) + MARGIN
    }

    private companion object {
        const val MARGIN = 2
        const val SLOW_HOLD = 15_000L
        const val RECENT = 60_000L
    }
}
