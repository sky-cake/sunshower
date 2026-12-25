package org.ayasequart.sunshower.gif

import java.io.ByteArrayOutputStream
import java.util.Random
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode
import javax.imageio.stream.MemoryCacheImageInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndexedGifEncoderTest {
    private val palette = IntArray(256) { (it shl 16) or ((255 - it) shl 8) or it }

    @Test
    fun animationSurvivesDictionaryResetsAndFrameBoundaries() {
        val random = Random(42)
        checkFrames(
            360, 360, 0,
            IntArray(360 * 360) { random.nextInt(256) },
            IntArray(360 * 360) { 123 },
            IntArray(360 * 360) { it % 256 }
        )
    }

    @Test
    fun singleFrameAndCodeSizeBoundary() {
        checkFrames(1, 1, -1, intArrayOf(0))
        checkFrames(255, 1, 7, IntArray(255) { it })
    }

    private fun checkFrames(width: Int, height: Int, loops: Int, vararg frames: IntArray) {
        val out = ByteArrayOutputStream()
        val encoder = IndexedGifEncoder(out, width, height, palette, loops)
        frames.forEachIndexed { index, pixels -> encoder.addFrame(pixels, 5 + index) }
        encoder.finish()

        // Use the JDK's independent GIF reader to check the entire pixel stream and timing.
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            MemoryCacheImageInputStream(out.toByteArray().inputStream()).use { input ->
                reader.input = input
                assertEquals(frames.size, reader.getNumImages(true))
                frames.forEachIndexed { index, pixels ->
                    val image = reader.read(index)
                    assertEquals(width, image.width)
                    assertEquals(height, image.height)
                    val expected = IntArray(pixels.size) { palette[pixels[it]] or (0xff shl 24) }
                    assertArrayEquals(expected, image.getRGB(0, 0, width, height, null, 0, width))
                    val meta = reader.getImageMetadata(index)
                    val root = meta.getAsTree(meta.nativeMetadataFormatName) as IIOMetadataNode
                    val control = root.getElementsByTagName("GraphicControlExtension").item(0)
                    assertEquals((5 + index).toString(), control.attributes.getNamedItem("delayTime").nodeValue)
                    val loop = root.getElementsByTagName("ApplicationExtension").item(0)
                    if (index == 0 && loops >= 0) {
                        assertArrayEquals(
                            byteArrayOf(1, loops.toByte(), (loops ushr 8).toByte()),
                            (loop as IIOMetadataNode).userObject as ByteArray
                        )
                    } else {
                        assertNull(loop)
                    }
                }
            }
        } finally {
            reader.dispose()
        }
    }
}
