package com.eratw.port.core.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*

class WebpWorkload {
    private fun container(tag: String, payload: ByteArray): ByteArray {
        val size = 20 + payload.size + (payload.size and 1)
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".encodeToByteArray()).putInt(size - 8).put("WEBP".encodeToByteArray())
            .put(tag.encodeToByteArray()).putInt(payload.size).put(payload).array()
    }

    fun lossless(alternate: Boolean, subtractGreen: Boolean = false): ByteArray {
        val bytes = ByteArray(600)
        var bit = 0
        fun put(v: Int, n: Int) {
            repeat(n) {
                val p = bit ushr 3
                bytes[p] = (bytes[p].toInt() or (((v ushr it) and 1) shl (bit and 7))).toByte()
                bit++
            }
        }
        put(0x2f, 8)
        put(63, 14)
        put(63, 14)
        put(1, 4)
        if (subtractGreen) put(5, 3)
        put(0, 3)
        for (value in intArrayOf(16, 32, 48, 128, 0)) {
            val pair = alternate && value == 16
            put(if (pair) 7 else 5, 3)
            put(value, 8)
            if (pair) put(17, 8)
        }
        if (alternate) repeat(4096) { put(it and 1, 1) }
        return container("VP8L", bytes.copyOf((bit + 7) / 8))
    }

    // VP8 key frame header with a 16x16 canvas, rejected at the chunk boundary.
    val lossy = container("VP8 ", byteArrayOf(16, 2, 0, -99, 1, 42, 16, 0, 16, 0) + ByteArray(32))
    private val sample = lossless(true, true)
    fun decode() = WebpDecoder.decode(sample).pixels.last().toLong()
    fun reject(): Long = try {
        WebpDecoder.decode(lossy)
        error("expected unsupported VP8")
    } catch (e: WebpDecodeException) {
        check(e.message!!.startsWith("WEBP-UNSUPPORTED-LOSSY"))
        e.message!!.length.toLong()
    }
}

class WebpBitsTest {
    @Test fun everyPixelAndInvalidChunks() = with(WebpWorkload()) {
        for (pair in listOf(false, true)) for (transform in listOf(false, true)) {
            val bytes = lossless(pair, transform)
            val image = WebpDecoder.decode(bytes)
            assertTrue(image.hasAlpha)
            assertEquals(64, image.width)
            assertEquals(64, image.height)
            assertContentEquals(IntArray(4096) {
                val green = if (pair && it % 2 != 0) 17 else 16
                val delta = if (transform) green else 0
                (128 shl 24) or ((32 + delta) shl 16) or (green shl 8) or (48 + delta)
            }, image.pixels)
            assertFailsWith<WebpDecodeException> { WebpDecoder.decode(bytes.copyOf(bytes.size - 1)) }
        }
        assertTrue(reject() > 0)
    }
}
