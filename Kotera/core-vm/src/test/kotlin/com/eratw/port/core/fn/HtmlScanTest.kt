package com.eratw.port.core.fn

import com.eratw.port.core.err.CodeEE
import com.eratw.port.core.expr.Value
import kotlin.test.*

class HtmlWorkload {
    private val ctx = sampleContext()
    private val args = listOf(Value.StrV("<b>sample&amp;&lt;&gt;</b>Ω".repeat(32)))
    private val plain = "sampleΩ".repeat(64)
    fun run() = (ctx.callFunction("HTML_TOPLAINTEXT", args) as Value.StrV).v.length.toLong() + htmlEscape(plain).length
}

class HtmlScanTest {
    @Test fun entitiesAndGreedyTags() {
        val ctx = sampleContext()
        fun plain(s: String) = (ctx.callFunction("HTML_TOPLAINTEXT", listOf(Value.StrV(s))) as Value.StrV).v
        for (s in listOf("", "sampleΩ😀", "sample<", "a<b", "a&<>\"'")) {
            assertEquals(s, plain(htmlEscape(s)))
        }
        assertEquals("a<bc", plain("a<b<>c"))
        assertEquals("ac", plain("a<b>sample>c"))
        assertEquals("&<> A", plain("&am<b></b>p;&LT;&Gt;&nbsp;&#x41;"))
        for (s in listOf("&", "&;", "&#65536;", "&sample;")) assertFailsWith<CodeEE> { plain(s) }
    }

    @Test fun strictAttributesAndNesting() {
        val doc = htmlPrintDocument("<p align='left'><font color=\"#123456\" face='sample'><b><i>Ω&amp;</i></b></font></p>")
        assertEquals("Ω&", doc.rows.joinToString("") { it.plainText })
        htmlPrintDocument("<shape type='rect' param=\"1, 2, 3,4\">")
        for (s in listOf("<b", "<b>sample", "<font face='sample>", "<shape type='rect' param='1,'>"))
            assertFailsWith<CodeEE>(s) { htmlPrintDocument(s) }
    }
}
