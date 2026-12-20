package com.eratw.port.core.compile

import com.eratw.port.core.code.*
import com.eratw.port.core.loader.BootMetadata
import com.eratw.port.core.stmt.SymbolTable
import com.eratw.port.core.expr.OperandType
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.*

class CompilerWorkload {
    private val base = CodeBuilder().apply {
        declareFunction("FUNC_0", 0, 0)
        emit(Opcode._HALT, line = 1)
    }.build(0)
    private val sources = listOf(PatchCompiler.SourceFile("sample.erb", buildString {
        for (n in 1..32) {
            appendLine("@func_$n")
            appendLine("var_a:0 = $n")
            appendLine("VAR_A:1 = VAR_A:0 + $n")
            appendLine("PRINT sample$n")
            if (n < 32) appendLine("CALL FUNC_${n + 1}")
            appendLine("return VAR_A:1")
        }
    }))
    private val compiler = PatchCompiler(
        BootMetadata(), PatchCompiler.BaseCounts(1, 1, 0, 0, 0, 0),
        SymbolTable().declareVariable("VAR_A", OperandType.INT, 1),
    )

    fun compile() = compiler.compile(sources, "FUNC_1").program
    fun overlay(patch: Program) = ProgramOverlay.overlay(base, patch)

    companion object {
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

        @JvmStatic fun main(args: Array<String>) {
            with(CompilerWorkload()) {
                val patch = compile()
                for (p in listOf(patch, overlay(patch))) {
                    val bytes = ErbcWriter.encode(p)
                    println(digest(bytes) + " " + Base64.getEncoder().encodeToString(bytes))
                }
            }
        }
    }
}

class CompilerParityTest {
    @Test fun patchAndCombinedImage() = with(CompilerWorkload()) {
        val patch = compile()
        assertEquals(32, patch.functions.size)
        val combined = overlay(patch)
        assertEquals(33, combined.functions.size)
        assertContentEquals(patch.code, combined.code.copyOfRange(Instruction.WORDS, combined.code.size))
        for (pc in patch.instructionBase until patch.instructionCount) assertEquals(patch.lineOf(pc), combined.lineOf(pc))
        repeat(patch.constantCount) { assertEquals(patch.constant(it), combined.constant(it)) }
        repeat(patch.stringCount) { assertEquals(patch.string(it), combined.string(it)) }
        // Pre-optimization ERBC fixtures include code, line tables, pools and call metadata.
        assertEquals("b442f72e54ea0a9cf0e5486eeab838dbe483c39f3590249f5b67d04af95600e9", CompilerWorkload.digest(ErbcWriter.encode(patch)))
        assertEquals("58b3a815a8b3862b393956820854774d7ee180c626afe32e5fe070a71930d636", CompilerWorkload.digest(ErbcWriter.encode(combined)))
        assertContentEquals(ErbcWriter.encode(patch), ErbcWriter.encode(compile()))
    }
}
