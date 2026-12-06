package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.EditorAutoPair
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorInputContext
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorReindentPaste
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorShouldAutoPair
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorUnclosedBraceBeforePair
import org.junit.Assert.*
import org.junit.Test

class EditorInputPolicyTest {
    private val syntax = CommentSyntaxRegistry.forLanguage("javascript")
    private fun paste(source: String, target: String = "    ", language: String = "javascript", width: Int = 4) =
        editorReindentPaste(source, target, target.length, width, language, syntax)

    private fun unclosedBraceBeforePair(sourceWithCaret: String): Int? {
        val caret = sourceWithCaret.indexOf('|')
        return editorUnclosedBraceBeforePair(sourceWithCaret.removeRange(caret, caret + 1), caret, syntax)
    }

    @Test fun generatedCloserCanCompleteTheNearestUnclosedBrace() {
        assertEquals(0, unclosedBraceBeforePair("{\n{|}"))
        assertEquals(6, unclosedBraceBeforePair("build({\n  {|})"))
        assertEquals(1, unclosedBraceBeforePair("{{\n{|}\nif (ok) { run(); }"))
    }

    @Test fun existingClosersAndOtherOpenBracketTypesPreventReuse() {
        for (source in listOf(
            "{|}", "{}\n{|}", "{\n{|}\n}", "{{\n{|}\n}",
            "{\n{|}\nif (ok) { run(); }\n}", "{\n[\n{|}", "{\n(]\n{|}",
        )) {
            assertNull(source, unclosedBraceBeforePair(source))
        }
    }

    @Test fun literalAndCommentBracesDoNotCountAsStructuralBraces() {
        assertNull(unclosedBraceBeforePair("/* { */ // {\nconst text = \"{\";\n{|}"))
        assertEquals(0, unclosedBraceBeforePair("{\n{|}\nconst text = `}`;\n/* } */ // }\n"))
        assertNull(unclosedBraceBeforePair("{\n/* {|} */"))
    }

    @Test fun markersMoveWithInteriorEditsAndExpireWhenTheirCharactersAreReplaced() {
        val pair = EditorAutoPair(1, 2, '(', ')')
        assertEquals(EditorAutoPair(1, 5, '(', ')'), pair.afterEdit(2, 2, 3))
        assertEquals(EditorAutoPair(3, 4, '(', ')'), pair.afterEdit(0, 0, 2))
        assertNull(pair.afterEdit(2, 3, 1))
        assertNull(pair.afterEdit(1, 2, 0))
    }

    @Test fun quotesRespectWordsEscapesStringsAndCommentsWithoutWaitingForHighlighting() {
        for (prefix in listOf("word", "\\", "// comment ", "/* comment\n", "const s = \"x", "const s = `x\n")) {
            assertFalse(prefix, editorShouldAutoPair(prefix, prefix.length, '\'', syntax))
        }
        assertFalse(editorShouldAutoPair("name", 0, '"', syntax))
        assertTrue(editorShouldAutoPair("const s = ", 10, '"', syntax))
        assertTrue(editorShouldAutoPair("fn", 2, '(', syntax))
        assertFalse(editorShouldAutoPair("// ", 3, '(', syntax))
    }

    @Test fun multilinePastePreservesRelativeIndentBlankLinesAndFinalNewline() {
        val source = "        if (ok) {\n            work();\n  \n        }\n"
        assertEquals("if (ok) {\n        work();\n  \n    }\n", paste(source))
        assertEquals("first\n      second", paste("first\n  second"))
        assertEquals("one\n\ttwo", paste("\t\tone\n\t\ttwo", "\t", width = 2))
    }

    @Test fun pasteKeepsCommentDestinationWhitespaceAndDoesNotReadCommentQuotesAsLiterals() {
        val source = "    first\n        second"
        for (target in listOf("/* comment\n    ", "// comment\n/*\n    ")) {
            assertEquals(source, paste(source, target))
            assertTrue(editorInputContext(target, target.length, syntax).comment)
        }
        val commented = "    /* \" ` comment\n        body */\n    next();"
        assertFalse(editorInputContext(commented, commented.length, syntax).multilineLiteral)
        assertEquals("/* \" ` comment\n        body */\n    next();", paste(commented))
        val afterComment = "/* \" ` comment */\n    "
        assertFalse(editorInputContext(afterComment, afterComment.length, syntax).comment)
        assertEquals("first\n        second", paste(source, afterComment))
    }
    @Test fun literalContentInlinePasteAndUnknownLanguagesKeepTheirWhitespace() {
        val source = "    one\n        two"
        assertEquals(source, paste(source, "const value = `\n    "))
        assertEquals(source, paste(source, "run("))
        assertEquals(source, paste(source, language = "plaintext"))
        for (literal in listOf("const x = `a\n    b`;\n    next();", "val x = \"\"\"a\n    b\"\"\"\n    next()", "const x = \"a\\\n    b\";\n    next();")) {
            assertEquals(literal, paste(literal))
            assertTrue(editorInputContext(literal, literal.length, syntax).multilineLiteral)
        }
    }
}
