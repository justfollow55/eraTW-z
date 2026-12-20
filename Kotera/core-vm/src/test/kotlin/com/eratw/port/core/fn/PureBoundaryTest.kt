package com.eratw.port.core.fn

import com.eratw.port.core.err.CodeEE
import com.eratw.port.core.expr.*
import com.eratw.port.core.vars.VariableStore
import kotlin.test.*

fun sampleContext(): BuiltinEvalContext {
    val store = VariableStore()
    val base = object : EvalContext {
        override val variables = store
        override fun callFunction(name: String, args: List<Value?>): Value = error(name)
    }
    return BuiltinEvalContext(base, store)
}

class PureBoundaryTest {
    private val ctx = sampleContext()

    @Test fun numbersAndValidationOrder() {
        fun call(name: String, vararg xs: Long) =
            (ctx.callFunction(name, xs.map { Value.IntV(it) }) as Value.IntV).v
        assertEquals(Long.MIN_VALUE, call("UNCHECKED_ADD", Long.MAX_VALUE, 1))
        assertEquals(-2L, call("UNCHECKED_MUL", Long.MAX_VALUE, 2))
        assertEquals(1L, call("GETBIT", Long.MIN_VALUE, 63))
        assertFailsWith<CodeEE> { call("GETBIT", 1, 64) }
        assertFailsWith<CodeEE> { call("ABS", Long.MIN_VALUE) }
        assertEquals(5L, call("LIMIT", -1, 5, 2))
        assertEquals(0L, call("NOSAMES", 1, 1))
        assertEquals(1L, call("NOSAMES", *LongArray(20) { it.toLong() }))
        val err = assertFailsWith<CodeEE> {
            ctx.callFunction("NOSAMES", listOf(Value.IntV(1), Value.IntV(1), Value.StrV("sample")))
        }
        assertTrue(err.message.orEmpty().contains("3"))
        assertEquals(Value.IntV(1), ctx.callFunctionRef("SIGN", listOf(IntLiteral(900))))
    }

    @Test fun countsAndInvalidPatterns() {
        fun count(regex: String) = ctx.callFunction("STRCOUNT", listOf(Value.StrV("sample"), Value.StrV(regex)))
        repeat(3) {
            assertEquals(Value.IntV(7), count(""))
            assertEquals(Value.IntV(2), count("[ae]"))
            assertFailsWith<CodeEE> { count("[") }
        }
    }
}
