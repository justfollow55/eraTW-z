package com.eratw.port.core.code

import com.eratw.port.core.err.CodeEE
import com.eratw.port.core.fn.sampleContext
import com.eratw.port.core.vars.DimSpec
import com.eratw.port.core.vars.VarWriteProbe
import kotlin.test.*

class StackWorkload {
    private val ctx = sampleContext()
    val store = ctx.store
    private val pool = ConstantPool()
    private val code = mutableListOf<Int>()
    private val functions = mutableListOf<FunctionInfo>()
    private val vm: VirtualMachine

    private fun emit(op: Int, a: Int = 0, b: Int = 0, c: Int = 0) {
        code.addAll(listOf(op, a, b, c))
    }

    init {
        for (i in 1..3) {
            val name = "VAR_$i"
            store.declareUserVar(DimSpec(name, false, IntArray(i) { 4 }))
            store.registerKeywordTable(name, i - 1, mapOf("sample" to i))
        }
        for (depth in 0..5) {
            functions.add(FunctionInfo("FUNC_${depth + 1}", code.size / 4, 0, 2))
            val n = depth % 3 + 1
            val key = pool.addString("VAR_$n")
            fun indices() {
                repeat(n) { emit(Opcode._STK_PUSH_IMM, pool.addLong((it + 1).toLong())) }
            }
            indices()
            emit(Opcode._STK_PUSH_IMM, pool.addLong(depth.toLong()))
            emit(Opcode._STK_STORE_VAR_I, key, n)
            if (depth < 5) emit(Opcode._CALL, depth + 1, 0, 1)
            indices()
            emit(Opcode._STK_PUSH_VAR_I, key, n)
            emit(Opcode._STK_POP_SLOT_I, 0)
            emit(Opcode._ADD, 0, 0, 1)
            emit(Opcode._RET, 0)
        }
        vm = VirtualMachine(Program(code = code.toIntArray(), lines = IntArray(code.size / 4),
            pool = pool, functions = functions, entryFunction = 0, globalSlots = 0), StringHost(ctx))
    }

    fun run(): Long = vm.run() + store.keywordToInteger("var_1", 0, "sample") +
        store.keywordToInteger("var_2", 1, "sample") + store.keywordToInteger("var_3", 2, "sample")
}

class StackIndexTest {
    @Test fun nestedSlotsAndProbes() {
        val work = StackWorkload()
        repeat(1000) { assertEquals(30L, work.run()) }
        val seen = mutableListOf<LongArray>()
        work.store.writeProbe = object : VarWriteProbe {
            override fun watches(name: String) = true
            override fun onWriteInt(name: String, indices: LongArray, value: Long) { seen.add(indices) }
        }
        work.run()
        assertNotSame(seen.first(), seen[3])
        assertContentEquals(longArrayOf(1, 2, 3), seen[2])
        assertFailsWith<CodeEE> { work.store.keywordToInteger("VAR_2", 0, "sample") }
        work.store.registerKeywordTable("var_2", 1, mapOf("sample" to 8))
        assertEquals(36L, work.run())
    }

    @Test fun failureDoesNotLeaveStaleIndices() {
        val work = StackWorkload()
        val dims = work.store.userVar("VAR_3")!!.def.dims
        dims[2] = 2
        assertFailsWith<CodeEE> { work.run() }
        dims[2] = 4
        assertEquals(30L, work.run())
    }
}
