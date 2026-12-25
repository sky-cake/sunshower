package org.ayasequart.sunshower.video

import org.junit.Assert.assertEquals
import org.junit.Test

class TrimTimingTest {
    @Test
    fun findsNearestPresentationTimeWithReorderedSamples() {
        val times = longArrayOf(0, 100_000, 33_333, 66_667, 200_000, 133_333, 166_667)
        var i = 0
        assertEquals(66_667L, nearestSampleUs(70_000L) { times[i++] })
    }

    @Test
    fun stopsAtExactMatchAndHandlesEndOfStream() {
        assertEquals(42L, nearestSampleUs(42L) { 42L })
        assertEquals(42L, nearestSampleUs(42L) { -1L })
        val times = longArrayOf(0, 40_000, 80_000, -1)
        var i = 0
        assertEquals(80_000L, nearestSampleUs(95_000L) { times[i++] })
    }

    @Test
    fun boundedLookupFallsBackToRequestedTimeForLongKeyframeGaps() {
        var reads = 0
        val target = 120_000_000L
        assertEquals(target, nearestSampleUs(target) { reads++ * 33_333L })
        assertEquals(240, reads)
    }
}
