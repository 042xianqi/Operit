package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class EditorBracketMatchingTest {
    @Test fun pairsEveryStructuralBracketInBothDirectionsAndAcrossLines() {
        for (source in listOf("(\nvalue\n)", "[\nvalue\n]", "{\nvalue\n}")) {
            assertEquals(EditorBracketMatch(0, source.lastIndex), findEditorBracketMatch(source, 0))
            assertEquals(EditorBracketMatch(source.lastIndex, 0), findEditorBracketMatch(source, source.length))
        }
    }

    @Test fun preservesMixedNestingInsteadOfChoosingTheNextSameType() {
        val source = "{a: [b(c), d]}"
        assertEquals(source.lastIndex, findEditorBracketMatch(source, 0)?.partner)
        assertEquals(source.indexOf(']'), findEditorBracketMatch(source, source.indexOf('['))?.partner)
        assertEquals(source.indexOf('('), findEditorBracketMatch(source, source.indexOf(')'))?.partner)
    }

    @Test fun rightHandBracketWinsAndNavigationCanReturnToTheOriginalBracket() {
        val source = "()[]"
        assertEquals(EditorBracketMatch(2, 3), findEditorBracketMatch(source, 2))
        val first = requireNotNull(findEditorBracketMatch(source, 0))
        assertEquals(0, findEditorBracketMatch(source, requireNotNull(first.partner))?.partner)
        assertNull(findEditorBracketMatch("plain text", 5))
        assertNull(findEditorBracketMatch(source, -1))
        assertNull(findEditorBracketMatch(source, source.length + 1))
    }

    @Test fun incompleteAndCrossedPairsNeverJumpPastTheMismatch() {
        for (source in listOf("(", ")", "([)]", "([value)")) {
            assertNull(requireNotNull(findEditorBracketMatch(source, 0)).partner)
        }
        assertEquals(EditorBracketMatch(3, null), findEditorBracketMatch("([)]", 3))
    }

    @Test fun ignoresLiteralBracketsUsingTheSharedLexicalRanges() {
        val source = """{"text": "} ] (", "items": []}"""
        val start = source.indexOf("} ] (")
        val ignored = { offset: Int -> offset in start until start + 5 }
        assertEquals(source.lastIndex, findEditorBracketMatch(source, 0, ignored)?.partner)
        assertNull(findEditorBracketMatch(source, start + 2, ignored))
    }

    @Test fun skipsCommentMarkersWithoutChangingPlainTextRules() {
        val source = "(call /* ) ] */ [value])"
        val comment = source.indexOf("/*") until source.indexOf("*/") + 2
        assertEquals(source.lastIndex, findEditorBracketMatch(source, 0, { it in comment })?.partner)
        assertEquals(source.indexOf(')'), findEditorBracketMatch(source, 0)?.partner)
        assertNull(findEditorBracketMatch("<value>", 0))
    }

    @Test fun usesUtf16OffsetsAroundEmojiAndSupplementaryCharacters() {
        val source = "😀(中[文])"
        val opening = source.indexOf('(')
        val closing = source.indexOf(')')
        assertEquals(2, opening)
        assertEquals(EditorBracketMatch(opening, closing), findEditorBracketMatch(source, opening))
        assertEquals(EditorBracketMatch(closing, opening), findEditorBracketMatch(source, source.length))
    }

    @Test fun longScansObserveCancellationBeforeReturningAnOldPair() {
        val source = "(" + "x".repeat(100_000) + ")"
        var checkpoints = 0
        try {
            findEditorBracketMatch(source, 0, checkCancelled = {
                checkpoints++
                if (checkpoints == 3) throw CancellationException("光标已移动")
            })
            fail("长扫描必须响应取消")
        } catch (_: CancellationException) {
            assertEquals(3, checkpoints)
        }
    }
}