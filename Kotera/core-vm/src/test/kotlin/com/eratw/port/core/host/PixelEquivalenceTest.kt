package com.eratw.port.core.host

import kotlin.random.Random
import kotlin.test.*

class PixelEquivalenceTest {
    private fun over(s: Int, d: Int): Int {
        val a = s ushr 24
        if (a == 0) return d
        val w = (d ushr 24) * (255 - a)
        val alpha = a + w / 255
        fun channel(n: Int) = (((s ushr n and 255) * a * 255 + (d ushr n and 255) * w) / (alpha * 255)) shl n
        return (alpha shl 24) or channel(16) or channel(8) or channel(0)
    }

    @Test fun clippedOverlapAndScaling() {
        val random = Random(2)
        val dst = GraphicsBuffer(1)
        val src = GraphicsBuffer(2)
        repeat(500) { k ->
            val expected = IntArray(120) { random.nextInt() }
            val original = if (k % 3 == 0) IntArray(120) { random.nextInt() } else expected.copyOf()
            dst.createFrom(12, 10, expected.copyOf())
            src.createFrom(12, 10, original.copyOf())
            val dx = random.nextInt(-5, 6)
            val dy = random.nextInt(-4, 5)
            val sx = random.nextInt(-4, 5)
            val sy = random.nextInt(-3, 4)
            val sw = if (k % 4 == 0) 6 else 12
            val sh = if (k % 4 == 0) 14 else 10
            dst.blitFrom(if (k % 3 == 0) src else dst, dx, dy, 12, 10, sx, sy, sw, sh)
            for (y in 0..9) for (x in 0..11) {
                val tx = dx + x
                val ty = dy + y
                val px = sx + x * sw / 12
                val py = sy + y * sh / 10
                if (tx in 0..11 && ty in 0..9 && px in 0..11 && py in 0..9) {
                    val i = ty * 12 + tx
                    expected[i] = over(original[py * 12 + px], expected[i])
                }
            }
            assertContentEquals(expected, dst.pixels)
            val color = when (k % 3) { 0 -> -1; 1 -> 42; else -> random.nextInt() }
            val replace = k % 2 == 0
            dst.fillRect(-2, 1, 8, Int.MAX_VALUE, color, replace)
            for (y in 1..9) for (x in 0..5) {
                val i = y * 12 + x
                expected[i] = if (replace) (if (color ushr 24 == 0) 0 else color) else over(color, expected[i])
            }
            assertContentEquals(expected, dst.pixels)
        }
    }
}
