package com.eratw.port.core.vars

import kotlin.test.*

class StoreFrameTest {
    @Test fun dimensionsAndProbeOwnership() {
        val store = VariableStore()
        val seen = mutableListOf<LongArray>()
        store.writeProbe = object : VarWriteProbe {
            override fun watches(name: String) = true
            override fun onWriteInt(name: String, indices: LongArray, value: Long) { seen.add(indices) }
        }
        for (n in 1..3) {
            val name = "VAR_$n"
            store.declareUserVar(DimSpec(name, false, IntArray(n) { 4 }))
            val idx = LongArray(n) { 1 }
            store.setValues(name.lowercase(), idx, longArrayOf(4, 5, 6))
            assertEquals(1L, idx.last())
            assertEquals(listOf(1L, 2L, 3L), seen.takeLast(3).map { it.last() })
            idx[n - 1] = 3
            assertEquals(6L, store.readInt(name, idx))
        }
        store.declareUserVar(DimSpec("VAR_A", true, intArrayOf(2), isCharaData = true))
        store.addPseudoCharacter()
        store.writeStr("var_a", longArrayOf(0, 1), "sample")
        assertEquals("sample", store.readStr("VAR_A", longArrayOf(0, 1)))
    }

    @Test fun recursionAndFailedEntryPreserveCaller() {
        val store = VariableStore()
        val idx = longArrayOf(0)
        val dims = intArrayOf(2)
        store.declareUserVar(DimSpec("VAR_A", false, intArrayOf(2), isPrivate = true, isStatic = false), "FUNC_1")
        store.declareUserVar(DimSpec("VAR_B", true, dims, isPrivate = true, isStatic = false), "FUNC_1")
        store.enterFunction("func_1")
        store.writeInt("var_a", idx, 42)
        store.writeStr("VAR_B", idx, "sample")
        dims[0] = -1
        assertFailsWith<NegativeArraySizeException> { store.enterFunction("FUNC_1") }
        assertEquals(1, store.callDepth())
        dims[0] = 2
        store.enterFunction("FUNC_1")
        assertEquals(0L, store.readInt("VAR_A", idx))
        assertEquals("", store.readStr("VAR_B", idx))
        store.leaveFunction()
        assertEquals(42L, store.readInt("VAR_A", idx))
        assertEquals("sample", store.readStr("var_b", idx))
        store.leaveFunction()
    }
}
