package com.eratw.port.core.save

import com.eratw.port.core.data.save.*
import com.eratw.port.core.fn.SaveFileKind
import com.eratw.port.core.vars.*
import java.util.Locale
import kotlin.test.*

class TextWorkload {
    val registry = VariableRegistry()
    private val data = SaveData(SaveFileKind.NORMAL, 1, 2, "sampleΩ", List(200) { i ->
        List(100) { j -> SaveEntry.IntValue("var_$j", i * 100L + j + 1) }
    })

    init {
        // Fixture-only registration keeps the production layout unchanged.
        val add = VariableRegistry::class.java.getDeclaredMethod("add", VarDef::class.java)
        add.isAccessible = true
        repeat(100) { j ->
            val code = VariableCode.SAVE_EXTENDED or VariableCode.INTEGER or VariableCode.CHARACTER_DATA or (1000 + j)
            add.invoke(registry, VarDef("var_$j", code, VarType.INT, Storage.C_INT0, 1000 + j,
                intArrayOf(), false, true, false))
        }
    }

    fun encode(input: SaveData = data, newline: String = "\n") =
        SaveTextFormat.write(input, registry, newline, locale = Locale.ROOT)

    fun decode(bytes: ByteArray) = SaveTextFormat.read(bytes, registry, SaveFileKind.NORMAL, Locale.ROOT)
    fun run(): Long {
        val bytes = encode()
        return bytes.size.toLong() + decode(bytes).characters.last().size
    }
}

class TextPlanTest {
    @Test fun allSlotsAndLineEndings() = with(TextWorkload()) {
        for (newline in listOf("\n", "\r\n")) {
            val original = encode(newline = newline)
            val read = decode(original)
            assertEquals(200, read.characters.size)
            read.characters.forEachIndexed { i, block ->
                val entries = block.filterIsInstance<SaveEntry.IntValue>().associateBy { it.key }
                repeat(100) { j -> assertEquals(i * 100L + j + 1, entries["var_$j"]?.value) }
            }
            assertContentEquals(original, encode(read, newline))
        }
        assertFailsWith<SaveFormatException> { decode("1\r\n2\r\nsample\n1\n".encodeToByteArray()) }
        Unit
    }
}
