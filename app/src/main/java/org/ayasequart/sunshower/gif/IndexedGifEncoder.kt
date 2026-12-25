package org.ayasequart.sunshower.gif

import java.io.OutputStream

/** GIF89a writer for full, opaque frames sharing one 256-color palette. */
internal class IndexedGifEncoder(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    palette: IntArray,
    loopCount: Int
) {
    private val keys = IntArray(8192)
    private val codes = IntArray(keys.size)
    private val block = ByteArray(255)
    private var blockSize = 0
    private var bits = 0
    private var bitCount = 0

    init {
        require(width in 1..65535 && height in 1..65535 && palette.size == 256)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        out.write(0xf7) // Global color table, 8 bits per channel, 256 entries.
        out.write(0)
        out.write(0)
        for (rgb in palette) {
            out.write(rgb ushr 16)
            out.write(rgb ushr 8)
            out.write(rgb)
        }
        // No looping extension means play once. Zero means repeat indefinitely.
        if (loopCount >= 0) {
            out.write(0x21)
            out.write(0xff)
            out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)
            out.write(1)
            writeShort(loopCount)
            out.write(0)
        }
    }

    fun addFrame(indices: IntArray, delayCentis: Int) {
        require(indices.size == width * height)
        out.write(0x21) // Graphic control extension
        out.write(0xf9)
        out.write(4)
        out.write(0)
        writeShort(delayCentis.coerceIn(1, 65535))
        out.write(0)
        out.write(0)
        out.write(0x2c) // Image descriptor
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        out.write(0)
        out.write(8) // LZW minimum code size
        compress(indices)
        out.write(0) // End of image data
    }

    fun finish() = out.write(0x3b)

    private fun writeShort(value: Int) {
        out.write(value)
        out.write(value ushr 8)
    }

    private fun compress(indices: IntArray) {
        keys.fill(-1)
        var nextCode = END + 1
        var size = 9
        writeCode(CLEAR, size)
        var prefix = indices[0]
        for (i in 1 until indices.size) {
            val pixel = indices[i]
            // A dictionary entry is uniquely identified by its prefix code and next byte.
            val key = (prefix shl 8) or pixel
            var slot = (key * 0x9e3779b9.toInt()) ushr 19
            while (keys[slot] != -1 && keys[slot] != key) {
                slot = (slot + 1) and (keys.size - 1)
            }
            if (keys[slot] == key) {
                prefix = codes[slot]
                continue
            }
            writeCode(prefix, size)
            if (nextCode == 4096) {
                writeCode(CLEAR, size)
                keys.fill(-1)
                nextCode = END + 1
                size = 9
            } else {
                // The decoder learns this entry one code later.
                if (nextCode == (1 shl size)) size++
                keys[slot] = key
                codes[slot] = nextCode++
            }
            prefix = pixel
        }
        writeCode(prefix, size)
        if (size < 12 && nextCode == (1 shl size)) size++
        writeCode(END, size)
        if (bitCount > 0) writeByte(bits)
        bits = 0
        bitCount = 0
        flushBlock()
    }

    private fun writeCode(code: Int, size: Int) {
        bits = bits or (code shl bitCount)
        bitCount += size
        while (bitCount >= 8) {
            writeByte(bits)
            bits = bits ushr 8
            bitCount -= 8
        }
    }

    private fun writeByte(value: Int) {
        block[blockSize++] = value.toByte()
        if (blockSize == block.size) flushBlock()
    }

    private fun flushBlock() {
        if (blockSize == 0) return
        out.write(blockSize)
        out.write(block, 0, blockSize)
        blockSize = 0
    }

    private companion object {
        const val CLEAR = 256
        const val END = 257
    }
}
