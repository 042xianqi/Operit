package com.ai.assistance.operit.core.tools.javascript

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsToolPkgExecutionContextTest {
    private val context = JsToolPkgExecutionContext()

    @Test
    fun findsTheFirstDeclarationAndKeepsSixLinesOnEitherSide() {
        val declarations = listOf(
            "function wake() {}",
            "wake: function () {}",
            "wake = async () => {}",
            "wake = async function () {}",
            "exports.wake = handler",
            "module.exports.wake = handler",
        )
        for (declaration in declarations) {
            val script = (1..25).joinToString("\r\n") { line ->
                if (line == 12 || line == 24) declaration else "// line $line"
            }
            val lines = context.capture(script, "wake", emptyMap()).codeSnippet.lines()
            assertEquals("anchorLine=12", lines.first())
            assertEquals("   6 | // line 6", lines[1])
            assertEquals("  12 | $declaration", lines[7])
            assertEquals("  18 | // line 18", lines.last())
            assertEquals(14, lines.size)
        }
    }

    @Test
    fun missingOrSplitDeclarationKeepsOnlyTheStartOfTheScript() {
        val script = "function\rwake() {}\r" + (3..20).joinToString("\r") { "// line $it" }
        val snippet = context.capture(script, "wake", emptyMap()).codeSnippet
        assertFalse(snippet.contains("anchorLine="))
        assertTrue(snippet.startsWith("   1 | function\n   2 | wake() {}"))
        assertTrue(snippet.endsWith("   7 | // line 7"))
    }

    @Test
    fun minifiedScriptExcerptStaysWithinTheCharacterLimit() {
        val script = "function wake(){" + "x".repeat(512 * 1024) + "}"
        val snippet = context.capture(script, "wake", emptyMap()).codeSnippet
        assertTrue(snippet.startsWith("anchorLine=1\n   1 | function wake(){"))
        assertEquals(2200, snippet.length)
    }

    @Test
    fun blankScriptHasNoExcerpt() {
        val snippet = context.capture(" \r\n\t", "wake", emptyMap()).codeSnippet
        assertEquals("", snippet)
    }
}
