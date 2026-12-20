package com.eratw.port.core.code

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.*

class PageTraceTest {
    private fun traceHits(trace: IntArray, ways: Int, clock: Boolean): Int {
        val keys = IntArray(512 * ways) { -1 }
        val bits = BooleanArray(keys.size)
        val hands = IntArray(512)
        var hits = 0
        for (p in trace) {
            val set = p % 512
            val base = set * ways
            val slot = (base until base + ways).firstOrNull { keys[it] == p }
            if (slot != null) {
                hits++
                bits[slot] = clock
            } else {
                while (bits[base + hands[set]]) {
                    bits[base + hands[set]] = false
                    hands[set] = (hands[set] + 1) % ways
                }
                keys[base + hands[set]] = p
                hands[set] = (hands[set] + 1) % ways
            }
        }
        return hits
    }

    @Test fun comparePolicies() {
        assertEquals(2048, CodeSource.DEFAULT_PAGE_WORDS)
        val random = Random(7)
        val cdf = DoubleArray(4096)
        var sum = 0.0
        for (i in cdf.indices) { sum += 1.0 / (i + 1); cdf[i] = sum }
        val zipf = IntArray(100_000) {
            val pos = cdf.binarySearch(random.nextDouble() * sum)
            if (pos < 0) pos.inv() else pos
        }
        val scan = IntArray(zipf.size) { it % 1800 }
        val words = 4096 * 2048
        val data = ByteBuffer.allocate(words * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4096) { data.putInt(it * 8192, it) }
        for (trace in listOf(zipf, scan)) {
            val two = traceHits(trace, 2, false)
            val four = traceHits(trace, 4, false)
            val clock = traceHits(trace, 4, true)
            val src = MappedCodeSource(data, words)
            for (p in trace) assertEquals(p, src.page(p)[0])
            println("hits / 100000 FIFO2=$two FIFO4=$four Clock4=$clock bounded=${src.cacheHits}")
            assertEquals(trace.size.toLong(), src.cacheHits + src.cacheMisses)
            assertTrue(src.cacheHits > two)
        }
    }

    @Test fun concurrentReadsWithOffsetAndShortTail() {
        val b = ByteBuffer.allocateDirect(1 + 10001 * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.put(0)
        repeat(10001) { b.putInt(it.inv()) }
        b.position(1)
        val src = MappedCodeSource(b, 10001, 4)
        val executor = Executors.newFixedThreadPool(4)
        try {
            List(4) { seed ->
                executor.submit {
                    val dst = IntArray(4)
                    repeat(10_000) {
                        val p = (it * 127 + seed) % src.pageCount
                        val n = src.fillPage(p, dst)
                        val page = src.page(p)
                        assertEquals(n, page.size)
                        for (i in page.indices) {
                            assertEquals((4 * p + i).inv(), page[i])
                            assertEquals(page[i], dst[i])
                        }
                    }
                }
            }.forEach { it.get() }
        } finally { executor.shutdownNow() }
        assertEquals(1, b.position())
    }
}
