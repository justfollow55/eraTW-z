package com.eratw.port.core.code

import kotlin.test.*

class ImageWorkload {
    val bytes = ErbcWriter.encode(CodeBuilder().apply {
        repeat(128) { f ->
            declareFunction("FUNC_$f", here(), 0)
            string("sample$f")
            constant(1000L + f)
            repeat(64) {
                val pc = emit(Opcode._NOP, line = if (it == 63) 70000 + f else here())
                if (pc % 4 == 0 || it == 31)
                    declareCallArgs(pc, listOf(CallArg(0, 0, false, "VAR_A", true)))
            }
        }
    }.build(0))
    val program by lazy { ErbcReader.decode(bytes) }
    fun load() = ErbcReader.decode(bytes)
    fun lookup(i: Int): Long {
        val pc = (i * 7919) and 8191
        return program.lineOf(pc).toLong() + (program.callArgsAt(pc)?.size ?: 0) + program.constant(pc ushr 6)
    }
}

class ProgramIndexParityTest {
    @Test fun roundTripAndAppend() = with(ImageWorkload()) {
        assertContentEquals(bytes, ErbcWriter.encode(program))
        assertSame(program.callArgsAt(0), program.callArgsAt(4))
        for (pc in 0 until 8192) {
            assertEquals(if (pc % 64 == 63) 70000 + pc / 64 else pc, program.lineOf(pc))
            assertEquals(pc % 4 == 0 || pc % 64 == 31, program.callArgsAt(pc) != null)
        }
        val patch = CodeBuilder(codeBase = program.code.size, longBase = program.constantCount,
            stringBase = program.stringCount, functionBase = program.functions.size).apply {
            declareFunction("FUNC_128", here(), 0)
            declareCallArgs(emit(Opcode._NOP, line = 90000), listOf(CallArg(0, 0, true, "VAR_B", true)))
        }.build(128)
        val combined = ProgramOverlay.overlay(program, patch)
        assertEquals("VAR_B", combined.callArgsAt(8192)?.single()?.name)
        assertNull(program.callArgsAt(8192))
        assertEquals(90000, combined.lineOf(8192))
        assertEquals(program.lineOf(8191), combined.lineOf(8191))
        assertEquals(-1, combined.lineOf(8193))
        assertFailsWith<IllegalArgumentException> { ProgramOverlay.overlay(program, program) }
        Unit
    }

    @Test fun invalidImage() = with(ImageWorkload()) {
        for (size in listOf(0, 12, bytes.size / 2, bytes.size - 1))
            assertFailsWith<ErbcDecodeException> { ErbcReader.decode(bytes.copyOf(size)) }
        assertFailsWith<ErbcDecodeException> { ErbcReader.decode(bytes.clone().also { it[0] = 0 }) }
        Unit
    }
}
