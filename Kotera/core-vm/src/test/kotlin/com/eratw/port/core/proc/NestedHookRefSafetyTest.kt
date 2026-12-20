package com.eratw.port.core.proc

import com.eratw.port.core.code.VmConfig
import com.eratw.port.core.compile.DimSpecLayout
import com.eratw.port.core.compile.ErbProgramCompiler
import com.eratw.port.core.compile.FuncSig
import com.eratw.port.core.compile.GlobalNameLayout
import com.eratw.port.core.compile.LocalDim
import com.eratw.port.core.expr.OperandType
import com.eratw.port.core.lexer.LineKind
import com.eratw.port.core.lexer.LogicalLine
import com.eratw.port.core.mod.FunctionHookWiring
import com.eratw.port.core.mod.HookPipeline
import com.eratw.port.core.stmt.LineParser
import com.eratw.port.core.stmt.Statement
import com.eratw.port.core.stmt.SymbolTable
import com.eratw.port.core.vars.DimSpec
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.modapi.HookPhase as ModHookPhase
import com.eratw.port.modapi.HookResult
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 回归锁：带 `#DIM REF` / `#DIMS REF` 形参的被调函数挂接嵌套 `PREFIX` hook 时，
 * `ProcessRuntime.resolveNestedHookTarget` 必须在实参投影前直接旁路，
 * 既避免丢失 REF 绑定导致 `CodeEE: 引用类型变量"TARGET_LIST"缺少引用对象`，
 * 也保证真实 REF 别名语义端到端正常生效。
 */
class NestedHookRefSafetyTest {

    private fun parse(vararg lines: String): List<Statement> {
        val parser = LineParser(
            SymbolTable()
                .declareVariable("SRC_ARR", OperandType.INT, 1)
                .declareVariable("TARGET_LIST", OperandType.INT, 1),
        )
        return lines.mapIndexedNotNull { i, text ->
            val kind = when {
                text.startsWith("@") -> LineKind.FUNCTION_LABEL
                text.startsWith("$") -> LineKind.GOTO_LABEL
                text.startsWith("#") -> LineKind.SHARP
                else -> LineKind.CODE
            }
            parser.parseLogicalLine(LogicalLine(kind, "nestedref.erb", i + 1, text))
        }
    }

    @Test
    fun `嵌套CALL命中含REF形参的hook目标时安全旁路且保留REF绑定`() {
        val dims = mapOf(
            "TARGET_WITH_REF" to listOf(LocalDim("TARGET_LIST", isStr = false, ref = true)),
        )
        val compiler = ErbProgramCompiler(DimSpecLayout(GlobalNameLayout(), dims))
        val names = setOf("CALLER", "TARGET_WITH_REF")
        compiler.compileFunction(
            FuncSig("CALLER", 0, paramNames = emptyList()),
            parse(
                "@CALLER",
                "#DIM SRC_ARR, 4",
                "SRC_ARR:0 = 7",
                "CALL TARGET_WITH_REF(SRC_ARR)",
                "RETURN SRC_ARR:0",
            ),
            names,
        )
        compiler.compileFunction(
            FuncSig("TARGET_WITH_REF", 1, paramNames = listOf("TARGET_LIST")),
            parse(
                "@TARGET_WITH_REF(TARGET_LIST)",
                "#DIM REF TARGET_LIST",
                "TARGET_LIST:0 = 99",
                "RETURN",
            ),
            names,
        )
        val program = compiler.build("CALLER")
        val metas = listOf("CALLER", "TARGET_WITH_REF").map { fnName ->
            val fnIdx = compiler.functions.first { it.sig.name == fnName }.index
            FuncMeta(
                index = fnIdx,
                key = fnName,
                argIntCount = program.functions[fnIdx].arity,
                defIndex = fnIdx,
            )
        }

        val store = VariableStore()
        store.declareUserVar(DimSpec("SRC_ARR", false, intArrayOf(4), isPrivate = true), "CALLER")
        store.declareUserVar(DimSpec("TARGET_LIST", false, intArrayOf(0), isRef = true, isPrivate = true), "TARGET_WITH_REF")

        val pipeline = HookPipeline.of(listOf(HookDecls.prefix("mod.test", targetKey = "TARGET_WITH_REF")))
        var hookHits = 0
        pipeline.bind("TARGET_WITH_REF", ModHookPhase.PREFIX, "mod.test") {
            hookHits++
            HookResult.Continue
        }
        FunctionHookWiring.install(store, pipeline)

        val runtime = ProcessRuntime(program, store, FunctionTable(metas), VmConfig())
        runtime.execute()

        assertEquals(0, runtime.nestedHookArgDecodes, "含 REF 形参的嵌套调用必须在实参投影前旁路")
        assertEquals(0, hookHits, "值语义嵌套 hook 不应吞掉 REF 绑定")
        assertEquals(0, store.callDepth(), "调用帧应全部正常退出")
        store.enterFunction("CALLER")
        assertEquals(99L, store.readInt("SRC_ARR", longArrayOf(0L)), "REF 别名写入必须对调用方可见")
        store.leaveFunction()
    }
}
