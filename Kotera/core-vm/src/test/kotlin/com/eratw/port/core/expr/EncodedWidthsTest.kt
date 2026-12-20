package com.eratw.port.core.expr

import com.eratw.port.core.host.CellWidth
import java.nio.charset.Charset
import kotlin.test.*

class EncodedWidthsTest {
    @Test fun allCodeUnits() {
        val charsets = listOf("UTF-8", "Shift_JIS", "windows-31J", "GBK",
            LangCodec.KOREAN.charsetName, LangCodec.CHINESE_HANT.charsetName)
        for (name in charsets) {
            val charset = Charset.forName(name)
            val widths = EncodedWidths(charset)
            for (c in Char.MIN_VALUE..Char.MAX_VALUE) {
                val expected = c.toString().toByteArray(charset).size
                if (expected != widths.of(c)) fail("$name U+${c.code.toString(16)}")
            }
        }
    }

    @Test fun displayAndByteOffsets() {
        val codec = LangCodec.JAPANESE
        val s = "sample\t\u0000\uFF76\u3042\u4E00\u0301\uD83D\uDE00"
        val widths = s.map { it.toString().toByteArray(codec.charset).size }
        assertEquals(0, codec.strlen(""))
        assertEquals(widths.sum(), codec.strlen(s))
        for (start in 0..widths.sum()) {
            val pos = codec.uftIndex(s, start)
            assertEquals(s.substring(pos), codec.subString(s, start, -1))
        }
        assertEquals(15, CellWidth.displayCells("a\t\u0301\uD83D\uDE00"))
        assertEquals(6, CellWidth.of("a\t\u0301\uD83D\uDE00"))
    }
}
