package com.eratw.port.core.host

import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class ConsoleSnapshotTest {
    @Test fun redrawAndClear() {
        val sink = LineBufferConsoleSink(maxLines = 8, reflowEnabled = true)
        sink.printLine("sample")
        val first = sink.snapshot()
        assertSame(first, sink.snapshot())
        val revision = sink.revision
        sink.setRedraw(0)
        sink.printLine("hello")
        assertSame(first, sink.frameSnapshot())
        assertEquals(revision, sink.revision)
        assertEquals(listOf("hello"), sink.tailText(1))
        assertSame(sink.tailText(1), sink.tailText(1))
        sink.deleteLine(1)
        assertEquals(listOf("sample"), sink.tailText(1))
        sink.setRedraw(1)
        assertTrue(sink.revision > revision)
        sink.print("sample\n".repeat(80))
        assertEquals(8, sink.lines().size)
        assertEquals(1, first.size)
    }

    @Test fun concurrentTailReads() {
        val sink = LineBufferConsoleSink(maxLines = 64)
        val barrier = CyclicBarrier(4)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val jobs = List(4) { id ->
                pool.submit {
                    barrier.await()
                    var previous = 0L
                    repeat(6000) { i ->
                        if (id == 0) {
                            sink.printLine(i.toString())
                        } else {
                            val lines = sink.lines()
                            assertTrue(lines.size <= 64)
                            for (j in 1 until lines.size) assertTrue(lines[j].serial > lines[j - 1].serial)
                            val last = lines.lastOrNull()?.serial ?: 0L
                            assertTrue(last >= previous)
                            previous = last
                            val tail = sink.tailText(8)
                            for (j in 1 until tail.size) assertEquals(tail[j - 1].toInt() + 1, tail[j].toInt())
                        }
                    }
                }
            }
            jobs.forEach { it.get(30, TimeUnit.SECONDS) }
            assertEquals(listOf("5999"), sink.tailText(1))
        } finally { pool.shutdownNow() }
    }
}
