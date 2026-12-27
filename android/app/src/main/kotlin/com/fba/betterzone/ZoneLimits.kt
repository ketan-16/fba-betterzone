package com.fba.betterzone

import kotlin.math.roundToInt

/** The names of the four zones Google Health uses for the Fitbit Air. */
val ZONE_NAMES = listOf("Light", "Moderate", "Vigorous", "Peak")

/** The heart rate (bpm) at which zones 2, 3 and 4 start. Everything below zone 2 is zone 1. */
@ConsistentCopyVisibility
data class ZoneLimits private constructor(val zone2: Int, val zone3: Int, val zone4: Int) {

    /** Saved in settings as "114,135,160". */
    val stored: String get() = "$zone2,$zone3,$zone4"

    fun zone(bpm: Int): Int = when {
        bpm >= zone4 -> 4
        bpm >= zone3 -> 3
        bpm >= zone2 -> 2
        else -> 1
    }

    /** First bpm of a zone. Zone 1 has no lower limit. */
    fun start(zone: Int): Int = when (zone) {
        2 -> zone2
        3 -> zone3
        4 -> zone4
        else -> 0
    }

    fun range(zone: Int): String = when (zone) {
        1 -> "under $zone2 bpm"
        2 -> "$zone2–${zone3 - 1} bpm"
        3 -> "$zone3–${zone4 - 1} bpm"
        4 -> "$zone4+ bpm"
        else -> ""
    }

    companion object {
        private val allowed = 40..230

        /** Null unless the limits go up and sit in a sensible range. */
        fun of(zone2: Int, zone3: Int, zone4: Int): ZoneLimits? =
            if (zone2 in allowed && zone4 in allowed && zone2 < zone3 && zone3 < zone4) ZoneLimits(zone2, zone3, zone4) else null

        /** Google's published method: 40%, 60% and 85% of heart rate reserve, with max = 220 - age. */
        fun estimate(age: Int, resting: Int): ZoneLimits? {
            val reserve = 220 - age - resting
            fun start(share: Double) = (share * reserve).roundToInt() + resting
            return of(start(0.40), start(0.60), start(0.85))
        }

        fun parse(stored: String?): ZoneLimits? {
            val parts = stored.orEmpty().split(",").mapNotNull(String::toIntOrNull)
            return if (parts.size == 3) of(parts[0], parts[1], parts[2]) else null
        }
    }
}
