package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import org.junit.Assert.*
import org.junit.Test

class EditorBraceCompletionTest {
    private val javascript = CommentSyntaxRegistry.forLanguage("javascript")

    @Test fun anUnclosedTypedBraceNeedsOneClosingBrace() {
        val source = "if (ready) {"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndex, javascript))
        assertTrue(editorShouldCompleteTypedBrace("{", 0))
    }

    @Test fun anExistingClosingBraceOnThisOrAnotherLinePreventsDuplication() {
        for (source in listOf("{}", "if (ready) {\n}", "if (ready) {\n    work();\n}")) {
            assertFalse(editorShouldCompleteTypedBrace(source, source.indexOf('{'), javascript))
        }
    }

    @Test fun nestedInputKeepsTheExistingOuterClosingBrace() {
        val source = "function outer() {\n    if (ready) {\n}"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndexOf('{'), javascript))
        val paired = "function outer() {\n    if (ready) {\n    }\n}"
        assertFalse(editorShouldCompleteTypedBrace(paired, paired.lastIndexOf('{'), javascript))
    }

    @Test fun quotedAndEscapedBracesDoNotBecomeCode() {
        for (source in listOf("const value = \"{", "const value = '{", "const value = `line\n{", "const value = \"escaped \\\" {")) {
            assertFalse(editorShouldCompleteTypedBrace(source, source.lastIndexOf('{'), javascript))
        }
        val source = "const value = \"}\\\"{\";\nif (ready) {"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndexOf('{'), javascript))
    }

    @Test fun registeredLineCommentsAreExcludedAndResetOnNewlines() {
        assertFalse(editorShouldCompleteTypedBrace("// {", 3, javascript))
        assertFalse(editorShouldCompleteTypedBrace("# {", 2, CommentSyntaxRegistry.forLanguage("python")))
        val source = "// } {\nif (ready) {"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndexOf('{'), javascript))
    }

    @Test fun registeredBlockCommentsAreExcludedAcrossLines() {
        val comment = "/* start\n{"
        assertFalse(editorShouldCompleteTypedBrace(comment, comment.lastIndex, javascript))
        val source = "/* } { */\nif (ready) {"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndexOf('{'), javascript))
        val lua = "--[[ comment\n{"
        assertFalse(editorShouldCompleteTypedBrace(lua, lua.lastIndex, CommentSyntaxRegistry.forLanguage("lua")))
    }

    @Test fun invalidOffsetsAndPreexistingUnmatchedClosersDoNotRequestAnEdit() {
        assertFalse(editorShouldCompleteTypedBrace("{", -1))
        assertFalse(editorShouldCompleteTypedBrace("{", 1))
        assertFalse(editorShouldCompleteTypedBrace("plain", 0))
        assertFalse(editorShouldCompleteTypedBrace("}\n{", 2, javascript))
    }

    @Test fun unicodeOffsetsAndLiteralClosingBracesStaySeparate() {
        val source = "const emoji = \"😀}\";\nif (ready) {"
        assertTrue(editorShouldCompleteTypedBrace(source, source.lastIndex, javascript))
        val closing = source + "\nconst value = '}';\n}"
        assertFalse(editorShouldCompleteTypedBrace(closing, source.lastIndex, javascript))
    }
}