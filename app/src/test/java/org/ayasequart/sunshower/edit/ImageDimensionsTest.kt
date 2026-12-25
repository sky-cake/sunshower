package org.ayasequart.sunshower.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageDimensionsTest {
    @Test
    fun roundsBothSidesAndKeepsAtLeastOnePixel() {
        val size = ImageDimensions(4033, 3025)
        assertEquals(size, size.reduced(0))
        assertEquals(ImageDimensions(2017, 1513), size.reduced(50))
        assertEquals(ImageDimensions(1, 5), ImageDimensions(1, 100).reduced(100))
    }

    @Test
    fun rotationSwapsOnlyQuarterTurns() {
        val size = ImageDimensions(4000, 3000)
        assertEquals(ImageDimensions(1500, 2000), size.reduced(50, 90f))
        assertEquals(ImageDimensions(1500, 2000), size.reduced(50, 270f))
        assertEquals(ImageDimensions(2000, 1500), size.reduced(50, 180f))
    }
}
