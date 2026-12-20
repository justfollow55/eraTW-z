package com.eratw.port.core.code

import com.eratw.port.bench.PhaseBench
import kotlin.test.*

class FusionTest {
    private fun sample(branch: Int, condition: Int): Program = CodeBuilder().apply {
        declareFunction("FUNC_1", 0, 0, 3)
        emit(Opcode._SET_INT, 0, constant(1))
        emit(Opcode._LT, 2, 1, 0)
        emit(branch, condition, 1)
        emit(Opcode._MOV_INT, 2, 1)
        emit(Opcode._RET, 2)
    }.build(0)

    @Test fun optInAndNestedObservers() {
        val parent = arithmeticVm()
        assertFalse(parent.fusionEnabled)
        parent.fusionEnabled = true
        val nested = parent.deriveNestedVm(StringHost(), VmConfig())
        assertTrue(nested.fusionEnabled)
        val profiler = VmProfiler()
        assertEquals(8257L, profiler.capture { nested.run() })
        assertEquals(518L, profiler.report().instructions.sumOf { it.count })
        assertEquals(8257L, parent.run())
        assertEquals(518L, parent.executedSteps)
    }

    @Test fun compareEveryBudgetBoundary() {
        for (branch in listOf(Opcode._JUMP_IF_TRUE, Opcode._JUMP_IF_FALSE)) for (condition in 0..3) {
            val program = sample(branch, condition)
            val original = program.code.clone()
            for (limit in 1L..6L) {
                fun observe(fuse: Boolean): List<Any?> {
                    val vm = VirtualMachine(program, config = VmConfig(maxStepsPerRun = limit))
                    vm.fusionEnabled = fuse
                    val result = runCatching { vm.run() }
                    return listOf(result.getOrNull(), result.exceptionOrNull()?.javaClass, result.exceptionOrNull()?.message,
                        vm.executedSteps, vm.lastPc, vm.getInt(2))
                }
                assertEquals(observe(false), observe(true))
            }
            assertContentEquals(original, program.code)
        }
        val vm = arithmeticVm()
        vm.fusionEnabled = true
        val hist = IntArray(512)
        vm.opHistogram = hist
        assertEquals(8257L, vm.run())
        assertEquals(128, hist[Opcode._JUMP_IF_TRUE])
        assertEquals(518, hist.sum())
        assertTrue(CodeSource.DEFAULT_PAGE_WORDS <= 2048)
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            val vm = arithmeticVm()
            for (enabled in listOf(false, true, true, false)) {
                vm.fusionEnabled = enabled
                PhaseBench.measure("T19.$enabled", 4000) { vm.run() }
            }
        }
    }
}
