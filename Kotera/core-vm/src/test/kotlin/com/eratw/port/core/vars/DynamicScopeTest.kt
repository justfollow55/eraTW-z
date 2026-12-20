package com.eratw.port.core.vars

import kotlin.test.*

class DynamicScopeTest {
    private val pool = StringTable()
    private val spec = DimSpec("VAR_A", false, intArrayOf(4), defaultsInt = longArrayOf(7))
    private val ints = DynamicIntUserVar(spec, spec.toVarDef(0, false, 0))
    private val text = DimSpec("VAR_B", true, intArrayOf(3), defaultsStr = listOf("sample"))
    private val strings = DynamicStrUserVar(text, text.toVarDef(1, false, 1), pool)

    @Test fun recursiveDefaultsAndUnwind() {
        fun visit(n: Int) {
            ints.scopeIn()
            strings.scopeIn()
            try {
                assertEquals(7L, ints.readInt(0, 0))
                assertEquals(0L, ints.readInt(0, 3))
                assertEquals("sample", strings.readStr(0, 0))
                assertEquals("", strings.readStr(0, 2))
                ints.writeInt(0, 3, n.toLong())
                strings.writeStr(0, 2, n.toString())
                if (n == 0) error("sample")
                visit(n - 1)
            } finally {
                assertEquals(n.toLong(), ints.readInt(0, 3))
                assertEquals(n.toString(), strings.readStr(0, 2))
                strings.scopeOut()
                ints.scopeOut()
            }
        }
        repeat(2) { assertFailsWith<IllegalStateException> { visit(64) } }
        assertNull(ints.rawArray())
        assertEquals(129L, ints.createdArrays)
        assertEquals(2L, strings.recycledArrays)
    }

    @Test fun escapedTargetsSurviveRecursionAndReuse() {
        val ref = RefUserVar(spec, ints.def, pool)
        ints.scopeIn()
        ref.bindInt(ints.rawArray() as LongArray)
        ref.writeInt(0, 1, 9)
        assertEquals(9L, ints.readInt(0, 1))
        ints.scopeIn()
        ints.scopeOut()
        ints.scopeOut()
        ints.scopeIn()
        ref.writeInt(0, 1, 10)
        assertEquals(0L, ints.readInt(0, 1))
        assertEquals(10L, ref.readInt(0, 1))
        assertEquals(2L, ints.createdArrays)

        strings.scopeIn()
        val outer = strings.rawArray()
        strings.scopeIn()
        val seen = mutableListOf<IntArray>()
        strings.visitStrIds { seen.add(it) }
        strings.scopeOut()
        strings.scopeOut()
        strings.scopeIn()
        assertSame(outer, seen.last())
        assertFalse(seen.any { it === strings.rawArray() })
        assertEquals(0L, strings.recycledArrays)
    }

    @Test fun largeArraysNeverRetained() {
        val large = DimSpec("VAR_C", false, intArrayOf(8192))
        val v = DynamicIntUserVar(large, large.toVarDef(2, false, 2))
        repeat(5) { v.scopeIn(); v.scopeOut() }
        assertEquals(5L, v.createdArrays)
        assertEquals(0L, v.recycledArrays)
    }
}
