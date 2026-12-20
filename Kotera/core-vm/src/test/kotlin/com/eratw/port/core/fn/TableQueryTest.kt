package com.eratw.port.core.fn

import com.eratw.port.core.err.CodeEE
import com.eratw.port.core.expr.Value
import kotlin.test.*

class TableWorkload {
    val ctx = sampleContext()
    val table = Value.StrV("TBL_1")
    val col = Value.StrV("COL_A")
    private val query = listOf(table, Value.StrV("COL_A >= 1024"), Value.StrV("COL_A DESC, id ASC"))

    fun call(name: String, vararg args: Value) = ctx.callFunction(name, args.toList())
    fun select() = (ctx.callFunction("DT_SELECT", query) as Value.IntV).v

    init {
        call("DT_CREATE", table)
        call("DT_COLUMN_ADD", table, col, Value.StrV("int64"))
        call("DT_COLUMN_ADD", table, Value.StrV("COL_B"))
        repeat(2048) {
            call("DT_ROW_ADD", table, col, Value.IntV(it.toLong()), Value.StrV("COL_B"), Value.StrV("sample<&>"))
        }
    }
}

class TableQueryTest {
    @Test fun orderedSelectionRoundTripAndMutation() = with(TableWorkload()) {
        repeat(4) { assertEquals(1024L, select()) }
        val first = Value.IntV(ctx.store.readInt("RESULT", longArrayOf(1)))
        assertEquals(Value.IntV(2047), call("DT_CELL_GET", table, first, col, Value.IntV(1)))
        val data = call("DT_TOXML", table) as Value.StrV
        val schema = Value.StrV(ctx.store.readStr("RESULTS", longArrayOf(1)))
        assertTrue(data.v.contains("sample&lt;&amp;&gt;"))
        assertEquals(Value.IntV(1), call("DT_FROMXML", table, schema, data))
        assertEquals(data, call("DT_TOXML", table))
        assertEquals(Value.IntV(1), call("DT_ROW_REMOVE", table, first))
        assertEquals(1023L, select())
        call("DT_COLUMN_REMOVE", table, col)
        assertFailsWith<CodeEE> { select() }
        call("DT_COLUMN_ADD", table, col)
        assertFailsWith<CodeEE> { select() }
        call("DT_NOCASE", table, Value.IntV(1))
        call("DT_SELECT", table, Value.StrV("col_a = 'sample'"))
        call("DT_NOCASE", table, Value.IntV(0))
        assertFailsWith<CodeEE> { call("DT_SELECT", table, Value.StrV("col_a = 'sample'")) }
        Unit
    }

    @Test fun mapEmbeddedDelimiters() {
        val ctx = sampleContext()
        fun invoke(name: String, vararg args: String) =
            ctx.callFunction(name, listOf(Value.StrV("TBL_1")) + args.map { Value.StrV(it) })
        invoke("MAP_CREATE")
        invoke("MAP_SET", "VAR_A,VAR_B", "sample")
        invoke("MAP_SET", "VAR_C", "sample")
        assertEquals(Value.StrV("VAR_A,VAR_B,VAR_C"), invoke("MAP_FINDKEY", "sample", "val_eq"))
        assertEquals(3L, ctx.store.readInt("RESULT", longArrayOf(0)))
        assertEquals(Value.IntV(2), invoke("MAP_REMOVEIF", "sample", "VAL_EQ"))
        assertEquals(Value.IntV(0), invoke("MAP_SIZE"))
    }
}
