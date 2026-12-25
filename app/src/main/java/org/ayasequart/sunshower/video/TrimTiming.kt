package org.ayasequart.sunshower.video

import kotlin.math.abs

// Start at the preceding keyframe. Bound the work even for a long GOP or a source
// that cannot seek. A few samples beyond the target allow for reordered B-frames.
internal inline fun nearestSampleUs(targetUs: Long, nextSample: () -> Long): Long {
    var closest = -1L
    var pastTarget = 0
    repeat(240) {
        val time = nextSample()
        if (time < 0) return if (closest >= 0) closest else targetUs
        if (time == targetUs) return time
        if (closest < 0 || abs(time - targetUs) < abs(closest - targetUs)) closest = time
        if (time > targetUs && ++pastTarget >= 4) return closest
    }
    return if (pastTarget > 0) closest else targetUs
}
