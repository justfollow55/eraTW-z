package com.eratw.port.platform

import com.eratw.port.platform.jvm.JvmTextCodecPort
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory

object CodecWindowBench {
    @JvmStatic fun main(args: Array<String>) {
        val codec = JvmTextCodecPort()
        val bytes = byteArrayOf(1, 2) + codec.encode("sampleΩ".repeat(128), TextCharset.UTF8_BOM)
        val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val id = Thread.currentThread().id
        val times = LongArray(7)
        val allocated = LongArray(7)
        var sum = 0L
        for (round in -5..6) {
            val before = bean.getThreadAllocatedBytes(id)
            val start = System.nanoTime()
            repeat(3000) { sum += codec.decodeStrict(bytes, 2, TextCharset.UTF8_BOM)!!.length }
            if (round >= 0) {
                times[round] = System.nanoTime() - start
                allocated[round] = bean.getThreadAllocatedBytes(id) - before
            }
        }
        println("T22.codec ${times.sorted()[3] / 3000.0} ns/op ${allocated.sorted()[3] / 3000.0} B/op checksum=$sum")
    }
}
