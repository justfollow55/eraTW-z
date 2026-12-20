package com.eratw.port.core.code

import com.eratw.port.bench.PhaseBench
import com.eratw.port.core.expr.Value
import com.eratw.port.core.fn.sampleContext
import com.eratw.port.core.mod.HookPipeline
import com.eratw.port.core.patch.DeclaredHook
import com.eratw.port.core.patch.HookDeclaration
import com.eratw.port.core.patch.HookPhase
import com.eratw.port.modapi.HookResult
import java.nio.ByteBuffer
import kotlin.test.*

class VmProfilerTest {
    @Test fun profileAndUnwind() {
        val p = VmProfiler()
        val ctx = sampleContext()
        val src = MappedCodeSource(ByteBuffer.allocate(64), 16, 4)
        val hooks = HookPipeline.of(listOf(DeclaredHook("sample", HookDeclaration("FUNC_1", HookPhase.PREFIX))))
        var n = 0
        hooks.bind("FUNC_1", com.eratw.port.modapi.HookPhase.PREFIX, "sample") {
            if (++n == 1) hooks.dispatch("FUNC_1", emptyArray()) { null }
            HookResult.Continue
        }
        assertFailsWith<IllegalStateException> {
            p.capture {
                assertEquals(8257L, arithmeticVm().run())
                src.page(1)
                src.page(1)
                hooks.dispatch("FUNC_1", emptyArray()) { null }
                ctx.callFunction("HTML_ESCAPE", listOf(Value.StrV("sample&")))
                error("sample")
            }
        }
        assertNull(VmProfiler.current())
        val r = p.report()
        assertEquals(518L, r.instructions.sumOf { it.count })
        assertEquals(2, r.functions.size)
        assertTrue(r.functions.all { it.inclusiveNs >= it.selfNs })
        assertEquals("HTML_ESCAPE", r.builtins.single().name)
        assertEquals(0.5, r.hitRate)
        assertEquals(listOf(1 to 1L), r.hotMisses)
        assertEquals(2L, r.hooks)
        assertEquals(1L, r.nestedHooks)
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            val vm = arithmeticVm()
            PhaseBench.measure("T20.off", 4000) { vm.run() }
            val profiler = VmProfiler()
            profiler.capture {
                PhaseBench.measure("T20.on", 150) { vm.run() }
            }
            println(profiler.report())
        }
    }
}
