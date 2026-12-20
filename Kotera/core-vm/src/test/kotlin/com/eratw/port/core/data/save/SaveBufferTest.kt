package com.eratw.port.core.data.save

import com.eratw.port.core.fn.SaveFileKind
import java.io.IOException
import java.io.OutputStream
import kotlin.test.*

class SaveBufferTest {
    @Test fun roundTripAndTrailerChecks() {
        for (compressed in listOf(false, true)) {
            val data = SaveData(SaveFileKind.NORMAL, 1, 2, "sample".repeat(1000), compressed = compressed)
            val bytes = SaveFormat.write(data)
            val decoded = SaveFormat.read(bytes)
            assertEquals(data.text, decoded.text)
            assertContentEquals(bytes, SaveFormat.write(decoded))
            if (compressed) {
                bytes[bytes.size - 8] = bytes[bytes.size - 8].inc()
                assertFailsWith<SaveFormatException> { SaveFormat.read(bytes) }
            }
        }
    }

    @Test fun interruptedGzipDoesNotCloseCallerStream() {
        for (limit in listOf(16, 26, 29)) {
            val sink = object : OutputStream() {
                var left = limit
                var closed = false
                override fun write(b: Int) { if (left-- == 0) throw IOException("sample") }
                override fun close() { closed = true }
            }
            assertFailsWith<IOException> { SaveFormat.writeStreaming(true, sink) {} }
            assertFalse(sink.closed)
        }
    }
}
