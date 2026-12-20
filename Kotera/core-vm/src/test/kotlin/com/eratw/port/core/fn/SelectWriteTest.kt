package com.eratw.port.core.fn

import com.eratw.port.bench.PhaseBench
import com.eratw.port.core.code.VmProfiler
import com.eratw.port.core.vars.VarWriteProbe
import kotlin.test.*

class SelectWriteTest {
    @Test fun retainedIndicesAndCountLast() = with(TableWorkload()) {
        val first = select()
        val writes = ArrayList<LongArray>()
        val values = ArrayList<Long>()
        ctx.store.writeProbe = object : VarWriteProbe {
            override fun watches(name: String) = name == "RESULT"
            override fun onWriteInt(name: String, indices: LongArray, value: Long) {
                writes.add(indices)
                values.add(value)
            }
        }
        assertEquals(first, select())
        ctx.store.writeProbe = null
        assertTrue(writes.size > 2)
        assertEquals(first, values.last())
        assertEquals(0L, writes.last().single())
        for (i in 0 until writes.lastIndex) {
            assertEquals(i + 1L, writes[i].single())
            assertNotSame(writes[i], writes[i + 1])
            assertEquals(values[i], ctx.store.readInt("RESULT", writes[i]))
        }
    }

    @Test fun scalarFallbackAndPartialFailure() {
        val store = sampleContext().store
        store.declareUserVar(com.eratw.port.core.vars.DimSpec("VAR_A", false, intArrayOf(3)))
        val data = longArrayOf(10, 20, 30)
        assertFailsWith<com.eratw.port.core.err.CodeEE> { store.writeIntWindow("VAR_A", 1, data, 3) }
        assertEquals(10L, store.readInt("VAR_A", longArrayOf(1)))
        assertEquals(20L, store.readInt("VAR_A", longArrayOf(2)))
        store.writeIntWindow("RESULT", 1, data, 3)
        for (i in data.indices) assertEquals(data[i], store.readInt("RESULT", longArrayOf(i + 1L)))
        val seen = mutableListOf<Long>()
        store.writeProbe = object : VarWriteProbe {
            override fun watches(name: String) = true
            override fun onWriteInt(name: String, indices: LongArray, value: Long) {
                seen.add(indices.single())
                store.writeProbe = null
            }
        }
        store.writeIntWindow("RESULT", 0, data, 3)
        assertEquals(listOf(0L), seen)
        for (i in data.indices) assertEquals(data[i], store.readInt("RESULT", longArrayOf(i.toLong())))
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            val table = TableWorkload()
            val profiler = VmProfiler()
            repeat(300) { table.select() }
            profiler.capture { repeat(50) { table.select() } }
            println(profiler.report().builtins)
            PhaseBench.measure("T24.select", 1000) { table.select() }
        }
    }
}
