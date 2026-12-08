package com.ai.assistance.operit.core.tools.javascript

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickJsUtf8JsonWriterTest {
    @Test
    fun `multi megabyte write reuses one bounded byte buffer`() {
        val size = 3 * 1024 * 1024 + 7
        val text = "a".repeat(size)
        var scratch: ByteArray? = null
        var delivered = 0
        var chunks = 0
        QuickJsUtf8JsonWriter { buffer, count ->
            if (scratch == null) scratch = buffer
            assertSame(scratch, buffer)
            assertEquals(QUICKJS_JSON_CHUNK_BYTES, buffer.size)
            assertTrue(count in 1..QUICKJS_JSON_CHUNK_BYTES)
            assertEquals('a'.code.toByte(), buffer[0])
            assertEquals('a'.code.toByte(), buffer[count - 1])
            delivered += count
            chunks++
        }.use { writer -> writer.write(text, 1, size - 2) }
        assertTrue(chunks > 1)
        assertEquals(size - 2, delivered)
    }

    @Test
    fun `utf8 writer preserves supplementary characters across writes and escapes lone surrogates`() {
        val prefix = "p".repeat(QUICKJS_JSON_CHUNK_BYTES - 2)
        val output = ByteArrayOutputStream()
        QuickJsUtf8JsonWriter { buffer, count -> output.write(buffer, 0, count) }.use { writer ->
            writer.write(prefix)
            writer.write('\uD83D'.code)
            writer.flush()
            writer.write(charArrayOf('\uDE00', '\uDC00', '\u007F', '\u0080', '\u07FF', '\u0800', '\uFFFF'), 0, 7)
            writer.write("\uDBFF\uDFFF\uD800")
        }
        val expected = prefix + "😀\\udc00\u007F\u0080\u07FF\u0800\uFFFF\uDBFF\uDFFF\\ud800"
        assertEquals(expected, output.toString("UTF-8"))
    }
}
