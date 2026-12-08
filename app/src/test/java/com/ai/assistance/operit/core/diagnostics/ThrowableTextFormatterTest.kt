package com.ai.assistance.operit.core.diagnostics

import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ThrowableTextFormatterTest {
    private fun failOnce(error: OutOfMemoryError): Throwable {
        val calls = AtomicInteger()
        return object : Throwable() {
            override val message: String
                get() {
                    if (calls.incrementAndGet() == 1) throw error
                    return "异常摘要"
                }
        }
    }

    @Test
    fun diagnosticFormatterKeepsItsExistingMinimalTextBehavior() {
        val rendered = ThrowableTextFormatter.format(failOnce(OutOfMemoryError("注入")))
        assertTrue(rendered.contains("异常摘要"))
        assertTrue(rendered.contains("<stack trace omitted>"))
    }

    @Test
    fun fileFormatterPropagatesOomToItsOwner() {
        val error = OutOfMemoryError("注入")
        val caught = assertThrows(OutOfMemoryError::class.java) {
            ThrowableTextFormatter.formatForFileLog(failOnce(error), 24_000)
        }
        assertSame(error, caught)
    }

    @Test
    fun ordinaryExceptionsUseTheSameBoundedFormat() {
        val failure = IllegalArgumentException("上层", IllegalStateException("下层"))
        assertEquals(
            ThrowableTextFormatter.format(failure, 24_000),
            ThrowableTextFormatter.formatForFileLog(failure, 24_000),
        )
        val hugeFailure = IllegalArgumentException("大".repeat(100_000))
        val rendered = ThrowableTextFormatter.formatForFileLog(hugeFailure, 512)
        assertEquals(512, rendered.length)
        assertTrue(rendered.endsWith("[truncated]"))
    }
}
