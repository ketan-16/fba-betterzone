package com.fba.betterzone

/**
 * Notices a band that was taken off. A Fitbit Air never says so: it keeps repeating its last heart rate every second.
 * A real heart rate doesn't hold still like that. On a real band the longest pause measured was about 9 seconds.
 */
class FrozenCheck {
    private var value: Int? = null
    private var since = 0L
    private var last = 0L
    private var frozen = false

    /** Give it every reading. Once frozen, it stays that way until the number changes, also when the link drops. */
    fun isFrozen(bpm: Int, now: Long): Boolean {
        if (bpm != value || !frozen && now - last > 10_000) {
            value = bpm
            since = now
        }
        last = now
        frozen = now - since >= LIMIT
        return frozen
    }

    fun reset() {
        value = null
        frozen = false
    }

    private companion object {
        const val LIMIT = 30_000L
    }
}
