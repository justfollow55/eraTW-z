package com.eratw.port.core.code

import kotlin.test.Test
import kotlin.test.assertEquals

fun arithmeticVm(): VirtualMachine {
    val pool = ConstantPool()
    pool.addLong(128)
    pool.addLong(1)
    val code = intArrayOf(
        Opcode._SET_INT, 0, 0, 0,
        Opcode._SET_INT, 1, 1, 0,
        Opcode._ADD, 2, 2, 0,
        Opcode._SUB, 0, 0, 1,
        Opcode._LT, 3, 4, 0,
        Opcode._JUMP_IF_TRUE, 3, -4, 0,
        Opcode._CALL, 1, 3, 5,
        Opcode._RET, 5, 0, 0,
        Opcode._ADD, 2, 2, 1,
        Opcode._RET, 2, 0, 0,
    )
    val program = Program(
        code = code, lines = IntArray(code.size / 4), pool = pool,
        functions = listOf(FunctionInfo("FUNC_1", 0, 0, 6), FunctionInfo("FUNC_2", 8, 3, 32)),
        entryFunction = 0, globalSlots = 0,
    )
    return VirtualMachine(program, StringHost())
}

class DispatchTest {
    @Test fun arithmeticBranchAndCall() {
        val vm = arithmeticVm()
        repeat(100) {
            assertEquals(8257L, vm.run())
            assertEquals(518L, vm.executedSteps)
        }
    }
}
