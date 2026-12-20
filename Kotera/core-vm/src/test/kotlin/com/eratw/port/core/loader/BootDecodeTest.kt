package com.eratw.port.core.loader

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.BufferUnderflowException
import java.nio.charset.CharacterCodingException
import kotlin.test.*

fun sampleMetadata(): String {
    val keys = List(128) { "FUNC_$it" }
    return BootMetadata(
        labels = keys.associateWith { mapOf("LABEL_1" to 42) },
        fileByKey = keys.associateWith { "sample" },
    ).encodeText()
}

class BootDecodeTest {
    @Test fun metadataRoundTripAndDamage() {
        val text = sampleMetadata()
        val meta = BootMetadata.parse(text)
        assertEquals(text, meta.encodeText())
        assertSame(meta.labels.keys.first(), meta.fileByKey.keys.first())
        assertSame(meta.fileByKey.values.first(), meta.fileByKey.values.last())
        assertFailsWith<BootMetaFormatException> { BootMetadata.parse(text.replace("labels 128", "labels 2147483647")) }
        assertFailsWith<BootMetaFormatException> { BootMetadata.parse(text.take(text.length / 2)) }
        assertFailsWith<CharacterCodingException> { StrictUtf8.decode(byteArrayOf(0xC0.toByte(), 0x80.toByte()), 0, 2) }
    }

    @Test fun bulkWordsAndShortWindows() {
        val source = IntArray(4097) { (it * 1234567).inv() }
        val b = ByteBuffer.allocateDirect(3 + source.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.position(3)
        source.forEach { b.putInt(it) }
        val dst = IntArray(source.size)
        readLittleEndianInts(b.asReadOnlyBuffer(), 3, dst, dst.size)
        assertContentEquals(source, dst)
        assertFailsWith<BufferUnderflowException> { readLittleEndianInts(b.duplicate(), 4, dst, dst.size) }
    }
}
