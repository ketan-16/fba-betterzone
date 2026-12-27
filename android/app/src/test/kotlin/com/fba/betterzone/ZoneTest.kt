package com.fba.betterzone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same checks as ios/Tests/main.swift, so both apps announce the same zones at the same moment. */
class ZoneTest {
    private val limits = ZoneLimits.of(114, 135, 160)!!

    /** Feeds one reading per second and lists "second:zone" for every announcement. */
    private fun run(bpms: List<Int>, hold: Int = 5): List<String> {
        val tracker = ZoneTracker()
        tracker.hold = hold * 1000L
        return bpms.mapIndexedNotNull { i, bpm -> tracker.reading(bpm, limits, i * 1000L)?.let { "$i:$it" } }
    }

    private fun rep(bpm: Int, times: Int) = List(times) { bpm }

    // Google's own example: age 45, resting 74 -> 114-134, 135-159, 160+
    @Test fun matchesGooglesPublishedExample() = assertEquals(limits, ZoneLimits.estimate(45, 74))
    @Test fun zoneEdges() = assertEquals(listOf(1, 2, 2, 3, 3, 4), listOf(113, 114, 134, 135, 159, 160).map(limits::zone))
    @Test fun rangeText() =
        assertEquals(listOf("under 114 bpm", "114–134 bpm", "135–159 bpm", "160+ bpm"), (1..4).map(limits::range))
    @Test fun saveAndLoad() = assertEquals(limits, ZoneLimits.parse(limits.stored))
    @Test fun rejectsLimitsOutOfOrder() = assertNull(ZoneLimits.of(135, 114, 160))
    @Test fun rejectsEqualLimits() = assertNull(ZoneLimits.of(114, 114, 160))
    @Test fun rejectsDamagedSettings() = assertNull(ZoneLimits.parse("114,x,160"))
    @Test fun rejectsNonsenseAge() = assertNull(ZoneLimits.estimate(200, 74))

    @Test fun announcesTheFirstSteadyZone() = assertEquals(listOf("5:1"), run(rep(100, 10)))
    @Test fun announcesAHeldChange() = assertEquals(listOf("5:1", "15:2"), run(rep(100, 10) + rep(120, 10)))
    @Test fun ignoresAThreeSecondBlip() = assertEquals(listOf("5:1"), run(rep(100, 10) + rep(120, 3) + rep(100, 10)))
    @Test fun ignoresBouncingOnTheLine() =
        assertEquals(listOf("5:1"), run(rep(100, 10) + List(40) { if (it % 2 == 0) 113 else 114 }))
    @Test fun saysOnlyTheFinalZoneOnAFastClimb() =
        assertEquals(listOf("5:1", "15:3"), run(rep(100, 10) + rep(120, 3) + rep(140, 8)))
    @Test fun speaksWhenRestingExactlyOnALimit() = assertEquals(listOf("5:1", "15:2"), run(rep(100, 10) + rep(114, 10)))
    @Test fun hoveringJustBelowTheLineWaits15Seconds() =
        assertEquals(listOf("5:1", "15:2", "35:1"), run(rep(100, 10) + rep(115, 10) + rep(113, 20)))
    @Test fun aClearDropIsAnnouncedAtNormalSpeed() =
        assertEquals(listOf("5:1", "15:2", "25:1"), run(rep(100, 10) + rep(120, 10) + rep(105, 10)))
    @Test fun holdTimeIsAdjustable() = assertEquals(listOf("3:1", "8:2"), run(rep(100, 5) + rep(120, 6), hold = 3))

    @Test fun resetForgetsTheZone() {
        val tracker = ZoneTracker()
        for (i in 0..5) tracker.reading(120, limits, i * 1000L)
        assertEquals(2, tracker.current)
        tracker.reset()
        assertNull(tracker.current)
    }
}
