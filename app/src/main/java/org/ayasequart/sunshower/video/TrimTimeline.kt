package org.ayasequart.sunshower.video

import kotlin.math.roundToLong

internal enum class TrimMode { COARSE, FINE }

/** Selection and preview times always refer to the original media, even when zoomed. */
internal class TrimTimeline(val durationUs: Long, frameRate: Int) {
    var startUs = 0L
        private set
    var endUs = durationUs
        private set
    var mode = TrimMode.COARSE
        private set
    // Store only timestamps for earlier zoom levels, never their thumbnails.
    private val zooms = ArrayDeque<LongRange>()
    private var fineStartUs = 0L
    private var fineEndUs = durationUs
    val leftUs get() = if (mode == TrimMode.FINE) fineStartUs else zooms.lastOrNull()?.first ?: 0L
    val rightUs get() = if (mode == TrimMode.FINE) fineEndUs else zooms.lastOrNull()?.last ?: durationUs
    val spanUs get() = rightUs - leftUs
    val canSelect get() = mode == TrimMode.COARSE && (startUs > leftUs || endUs < rightUs)
    val canZoomOut get() = zooms.isNotEmpty()
    private val minLengthUs = minOf(durationUs, 1_000_000L / (if (frameRate > 0) frameRate else 30))

    fun focus(mode: TrimMode) {
        this.mode = mode
    }

    fun select() {
        if (!canSelect) return
        zooms.addLast(startUs..endUs)
        fineStartUs = startUs
        fineEndUs = endUs
    }

    fun zoomOut() {
        if (mode == TrimMode.COARSE && canZoomOut) zooms.removeLast()
    }

    fun reset() {
        mode = TrimMode.COARSE
        zooms.clear()
        startUs = 0L
        endUs = durationUs
        fineStartUs = startUs
        fineEndUs = endUs
    }

    fun timeAt(fraction: Double): Long =
        leftUs + (fraction.coerceIn(0.0, 1.0) * spanUs).roundToLong()

    fun fractionAt(timeUs: Long): Float =
        if (spanUs == 0L) 0f else (timeUs.coerceIn(leftUs, rightUs) - leftUs).toFloat() / spanUs

    fun move(start: Boolean, timeUs: Long) {
        if (start) {
            val next = timeUs.coerceIn(leftUs, endUs - minLengthUs)
            if (next == startUs) return
            startUs = next
        } else {
            val next = timeUs.coerceIn(startUs + minLengthUs, rightUs)
            if (next == endUs) return
            endUs = next
        }
        if (mode == TrimMode.COARSE) {
            fineStartUs = startUs
            fineEndUs = endUs
        }
    }
}
