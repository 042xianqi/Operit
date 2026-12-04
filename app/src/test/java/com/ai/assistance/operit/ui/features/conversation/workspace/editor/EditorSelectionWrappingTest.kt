package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorSelectionPair
import org.junit.Assert.*
import org.junit.Test

class EditorSelectionWrappingTest {
    @Test fun escapedQuotesAreContentWhileRealQuotesCanBeRemoved() {
        val escaped = "\\\"你好\\\""
        assertNull(editorSelectionPair(escaped, 2, 4, '"', '"', null))
        val quoted = "\"say \\\"hi\\\"\""
        assertEquals(0..quoted.lastIndex, editorSelectionPair(quoted, 0, quoted.length, '"', '"', null))
    }

    @Test fun adjacentPairsAndCrossedBracketsAreNotOneEnclosingLayer() {
        for ((text, open, close) in listOf(Triple("\"one\" \"two\"", '"', '"'), Triple("(one)(two)", '(', ')'), Triple("([)]", '(', ')'))) {
            assertNull(editorSelectionPair(text, 0, text.length, open, close, null))
        }
    }

    @Test fun nestedBracketsAndQuotedDelimitersHaveOneExactOuterPartner() {
        for (text in listOf("([{}])", "(\")\")", "(don't)", "(\"[\")", "(first\nsecond)")) {
            assertEquals(text, 0..text.lastIndex, editorSelectionPair(text, 0, text.length, '(', ')', null))
        }
    }

    @Test fun languageCommentsDoNotTurnTheirBracketsIntoStructuralPartners() {
        val syntax = CommentSyntaxRegistry.forLanguage("javascript")
        for (text in listOf("(/* ) */ value)", "(value // )\n)")) {
            assertEquals(0..text.lastIndex, editorSelectionPair(text, 1, text.lastIndex, '(', ')', syntax))
        }
        assertNull(editorSelectionPair("(value // )", 0, 11, '(', ')', syntax))
    }

    @Test fun selectionCannotRemoveDistantPairsOrSymbolsOfAnotherKind() {
        val text = "(\"你好\")"
        assertNull(editorSelectionPair(text, 2, 4, '(', ')', null))
        assertNull(editorSelectionPair(text, 1, 5, '[', ']', null))
        assertEquals(0..5, editorSelectionPair(text, 1, 5, '(', ')', null))
        assertEquals(1..4, editorSelectionPair(text, 2, 4, '"', '"', null))
    }
}
