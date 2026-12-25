package org.ayasequart.sunshower.edit

internal const val MAX_REDUCE_PERCENT = 95

internal data class ImageDimensions(val width: Int, val height: Int) {
    fun reduced(percent: Int, rotationDegrees: Float = 0f): ImageDimensions {
        val remaining = 100 - percent.coerceIn(0, MAX_REDUCE_PERCENT)
        fun scale(side: Int) = ((side * remaining.toLong() + 50) / 100).toInt().coerceAtLeast(1)
        val w = scale(width)
        val h = scale(height)
        return if (rotationDegrees == 90f || rotationDegrees == 270f) {
            ImageDimensions(h, w)
        } else {
            ImageDimensions(w, h)
        }
    }
}
