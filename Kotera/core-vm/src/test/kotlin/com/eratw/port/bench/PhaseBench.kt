package com.eratw.port.bench

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory

object PhaseBench {
    @PublishedApi @Volatile internal var sink = 0L

    inline fun measure(name: String, count: Int, op: (Int) -> Long) {
        val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
        check(bean.isThreadAllocatedMemorySupported)
        if (!bean.isThreadAllocatedMemoryEnabled) bean.isThreadAllocatedMemoryEnabled = true
        val thread = Thread.currentThread().id
        val nanos = LongArray(7)
        val bytes = LongArray(7)
        for (i in -5..6) {
            var total = 0L
            val mem = bean.getThreadAllocatedBytes(thread)
            val start = System.nanoTime()
            repeat(count) { total += op(it) }
            val dt = System.nanoTime() - start
            val db = bean.getThreadAllocatedBytes(thread) - mem
            sink = total
            if (i >= 0) {
                nanos[i] = dt
                bytes[i] = db
            }
        }
        println("$name ${nanos.sorted()[3].toDouble() / count} ns/op ${bytes.sorted()[3].toDouble() / count} B/op checksum=$sink")
    }
}
