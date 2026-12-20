package com.eratw.port.core.code

import com.eratw.port.bench.PhaseBench
import com.eratw.port.core.host.LineBufferConsoleSink
import java.nio.ByteBuffer
import kotlin.test.*

class ReadWindowTest {
    // One-page lookahead model. A wrong prediction adds an entire page read.
    private fun wasted(trace: IntArray): Int {
        var wrong = 0
        for (i in 1 until trace.size) if (trace[i] != trace[i - 1] + 1) wrong++
        return wrong
    }

    @Test fun lookaheadAndInvalidation() {
        assertEquals(0, wasted(IntArray(512) { it }))
        assertEquals(511, wasted(IntArray(512) { it * 73 % 512 }))
        val sink = LineBufferConsoleSink(maxLines = 12)
        repeat(120) { i ->
            sink.printLine("sample$i")
            assertEquals("sample$i", sink.tailText(1 + i % 5).last())
            assertEquals(sink.snapshot().size, sink.displayLineCount)
        }
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            val sink = LineBufferConsoleSink(maxLines = 256)
            repeat(256) { sink.printLine("sample$it") }
            sink.snapshot()
            PhaseBench.measure("T21.tail", 20000) { sink.tailText(8 + (it and 1)).size.toLong() + sink.displayLineCount }
            val src = MappedCodeSource(ByteBuffer.allocateDirect(2048 * 4 * 64), 2048 * 64)
            val dst = IntArray(2048)
            PhaseBench.measure("T21.page", 30000) { src.fillPage(it and 63, dst).toLong() + dst[0] }
        }
    }
}
