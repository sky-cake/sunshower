package org.ayasequart.sunshower.video

import org.ayasequart.sunshower.util.trimTimestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrimTimelineTest {
    private val hour = 3_600_000_000L

    @Test
    fun refineBothEndsOfHourVideoAndReturnToOverview() {
        val timeline = TrimTimeline(hour, 30)
        timeline.move(true, timeline.timeAt(0.25))
        timeline.move(false, 910_000_000L)
        timeline.focus(TrimMode.FINE)
        assertEquals(900_000_000L, timeline.leftUs)
        assertEquals(910_000_000L, timeline.rightUs)
        timeline.move(true, timeline.timeAt(0.0123))
        assertEquals(900_123_000L, timeline.startUs)
        assertEquals(910_000_000L, timeline.endUs)
        timeline.move(false, timeline.timeAt(0.9578))
        timeline.focus(TrimMode.COARSE)
        assertEquals(0L, timeline.leftUs)
        assertEquals(hour, timeline.rightUs)
        assertEquals(900_123_000L, timeline.startUs)
        assertEquals(909_578_000L, timeline.endUs)
        timeline.focus(TrimMode.FINE)
        assertEquals(900_000_000L, timeline.leftUs)
        assertEquals(910_000_000L, timeline.rightUs)
        assertEquals(905_000_000L, timeline.timeAt(0.5))
    }

    @Test
    fun draggingAndSnappingBeyondBothEdgesNeverExpandFineRange() {
        val timeline = TrimTimeline(hour, 60)
        val left = hour - 50_123_456L
        val right = hour - 4_567_890L
        timeline.move(true, left)
        timeline.move(false, right)
        timeline.focus(TrimMode.FINE)
        repeat(3) {
            timeline.move(true, timeline.timeAt(0.2))
            timeline.move(false, timeline.timeAt(0.8))
            timeline.move(true, timeline.timeAt(-0.1))
            timeline.move(false, timeline.timeAt(1.1))
            timeline.move(true, left - 1000)
            timeline.move(false, right + 1000)
            assertEquals(left, timeline.startUs)
            assertEquals(right, timeline.endUs)
            assertEquals(left, timeline.timeAt(0.0))
            assertEquals(right, timeline.timeAt(1.0))
        }
    }

    @Test
    fun changingCoarseSelectionUpdatesFineLimits() {
        val timeline = TrimTimeline(hour, 30)
        timeline.move(true, 100_000_000L)
        timeline.focus(TrimMode.FINE)
        timeline.move(false, 150_000_000L)
        timeline.focus(TrimMode.COARSE)
        timeline.move(true, 90_000_000L)
        timeline.focus(TrimMode.FINE)
        assertEquals(90_000_000L, timeline.leftUs)
        assertEquals(150_000_000L, timeline.rightUs)
    }

    @Test
    fun repeatedCoarseSelectionsKeepOriginalTimesAndFixedFineLimits() {
        val timeline = TrimTimeline(hour, 30)
        assertFalse(timeline.canSelect)
        timeline.select()
        assertFalse(timeline.canZoomOut)
        timeline.move(true, 2_400_000_000L)
        timeline.move(false, 3_000_000_000L)
        assertTrue(timeline.canSelect)
        timeline.select()
        assertFalse(timeline.canSelect)
        assertEquals(600_000_000L, timeline.spanUs)

        timeline.move(true, timeline.timeAt(0.25))
        timeline.move(false, timeline.timeAt(0.35))
        timeline.select()
        assertEquals(2_550_000_000L, timeline.leftUs)
        assertEquals(2_610_000_000L, timeline.rightUs)
        timeline.move(true, timeline.timeAt(0.5))
        timeline.move(false, timeline.timeAt(0.6))
        timeline.focus(TrimMode.FINE)
        assertEquals(6_000_000L, timeline.spanUs)
        timeline.move(true, 0L)
        timeline.move(false, hour)
        assertEquals(2_580_000_000L, timeline.startUs)
        assertEquals(2_586_000_000L, timeline.endUs)
        timeline.move(true, timeline.timeAt(0.125))
        assertFalse(timeline.canSelect)

        timeline.focus(TrimMode.COARSE)
        assertEquals(60_000_000L, timeline.spanUs)
        timeline.zoomOut()
        assertEquals(600_000_000L, timeline.spanUs)
        timeline.zoomOut()
        assertFalse(timeline.canZoomOut)
        assertEquals(hour, timeline.spanUs)
        assertEquals(2_580_750_000L, timeline.startUs)
        assertEquals(2_586_000_000L, timeline.endUs)
    }

    @Test
    fun selectingAfterAFineEditMakesItTheNewCoarseWindow() {
        val timeline = TrimTimeline(hour, 30)
        timeline.move(true, 1_000_000L)
        timeline.move(false, 8_000_000L)
        timeline.select()
        timeline.focus(TrimMode.FINE)
        timeline.move(true, 3_000_000L)
        timeline.focus(TrimMode.COARSE)
        timeline.select()
        timeline.focus(TrimMode.FINE)
        timeline.move(true, 0L)
        assertEquals(3_000_000L, timeline.startUs)
        assertEquals(5_000_000L, timeline.spanUs)
    }

    @Test
    fun tinySelectionsCannotCrossOrExtendOutsideTheSource() {
        val timeline = TrimTimeline(hour, 25)
        timeline.move(false, 100_000L)
        timeline.focus(TrimMode.FINE)
        assertEquals(100_000L, timeline.rightUs)
        timeline.move(true, timeline.timeAt(1.0))
        assertEquals(60_000L, timeline.startUs)
        timeline.move(false, timeline.timeAt(-1.0))
        assertEquals(100_000L, timeline.endUs)
        timeline.move(false, hour + 1)
        assertEquals(100_000L, timeline.endUs)
    }

    @Test
    fun resetFromFineClearsEveryZoomLevelAndRestoresTheEntireVideo() {
        val timeline = TrimTimeline(hour, 30)
        repeat(3) {
            timeline.move(true, timeline.timeAt(0.25))
            timeline.move(false, timeline.timeAt(0.75))
            timeline.select()
        }
        timeline.focus(TrimMode.FINE)
        timeline.move(true, timeline.timeAt(0.1))
        timeline.reset()
        assertEquals(TrimMode.COARSE, timeline.mode)
        assertFalse(timeline.canZoomOut)
        assertFalse(timeline.canSelect)
        assertEquals(0L, timeline.startUs)
        assertEquals(hour, timeline.endUs)
        timeline.focus(TrimMode.FINE)
        assertEquals(0L, timeline.leftUs)
        assertEquals(hour, timeline.rightUs)
    }

    @Test
    fun shortClipsAndHourTimestamps() {
        val timeline = TrimTimeline(3_000_000L, 0)
        timeline.focus(TrimMode.FINE)
        assertEquals(3_000_000L, timeline.spanUs)
        assertEquals("0:00.000", trimTimestamp(0L))
        assertEquals("59:59.999", trimTimestamp(hour - 1))
        assertEquals("1:00:00.123", trimTimestamp(hour + 123_456L))
    }
}
