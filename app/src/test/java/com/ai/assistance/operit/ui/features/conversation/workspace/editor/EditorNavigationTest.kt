package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorNextWordOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorPreviousWordOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorSmartHomeOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing.editorPageRowCount
import org.junit.Assert.*
import org.junit.Test

class EditorNavigationTest {
    @Test fun wordMovementUsesIdentifierPunctuationAndWhitespaceBoundaries() {
        val text = "foo_bar\$1  :: 中文"
        assertEquals(11, editorNextWordOffset(text, 0))
        assertEquals(11, editorNextWordOffset(text, 4))
        assertEquals(11, editorNextWordOffset(text, 9))
        assertEquals(14, editorNextWordOffset(text, 11))
        assertEquals(16, editorNextWordOffset(text, 14))
        assertEquals(14, editorPreviousWordOffset(text, 16))
        assertEquals(11, editorPreviousWordOffset(text, 14))
        assertEquals(0, editorPreviousWordOffset(text, 11))
        assertEquals(0, editorPreviousWordOffset(text, 5))
    }

    @Test fun wordMovementStopsAtEachLineBoundaryIncludingBlankLines() {
        val text = "first\n \t\nsecond"
        val stops = listOf(0, 5, 6, 8, 9, text.length)
        for ((from, to) in stops.zipWithNext()) {
            assertEquals(to, editorNextWordOffset(text, from))
            assertEquals(from, editorPreviousWordOffset(text, to))
        }
    }

    @Test fun crlfIsOneLineBoundaryAndConsecutiveEmptyLinesRemainReachable() {
        val text = "one\r\n\r\ntwo"
        val stops = listOf(0, 3, 5, 7, text.length)
        for ((from, to) in stops.zipWithNext()) {
            assertEquals(to, editorNextWordOffset(text, from))
            assertEquals(from, editorPreviousWordOffset(text, to))
        }
    }

    @Test fun emptyAndDocumentEdgesRemainWithinBounds() {
        assertEquals(0, editorNextWordOffset("", 0))
        assertEquals(0, editorPreviousWordOffset("", 0))
        assertEquals(0, editorPreviousWordOffset("word", 0))
        assertEquals(4, editorNextWordOffset("word", 4))
        assertEquals(2, editorPreviousWordOffset(" \t\n", 3))
        assertEquals(2, editorNextWordOffset(" \t\n", 0))
    }

    @Test fun backwardSymbolMovementKeepsCombiningMarksEmojiAndFlagsWhole() {
        for (symbol in listOf("a\u0301", "👍🏽", "👨‍👩‍👧‍👦", "🇨🇳", "1️⃣", "✈️", "👩" + "‍👩".repeat(20))) {
            assertEquals(symbol.length, editorNextSymbolOffset(symbol, 0))
            assertEquals(symbol, 0, editorPreviousSymbolOffset(symbol, symbol.length))
            val surrounded = "x $symbol y"
            assertEquals(2, editorPreviousWordOffset(surrounded, 2 + symbol.length))
            assertEquals(3 + symbol.length, editorNextWordOffset(surrounded, 2))
        }
        val flags = "🇨🇳🇺🇸"
        assertEquals(4, editorPreviousSymbolOffset(flags, 8))
        assertEquals(0, editorPreviousSymbolOffset(flags, 4))
    }

    @Test fun smartHomeTogglesIndentAndStartWithinTheCurrentVisualRow() {
        val text = "    body"
        assertEquals(4, editorSmartHomeOffset(text, 0, text.length, 7))
        assertEquals(0, editorSmartHomeOffset(text, 0, text.length, 4))
        assertEquals(4, editorSmartHomeOffset(text, 0, text.length, 0))
        assertEquals(0, editorSmartHomeOffset(" \t ", 0, 3, 2))
        assertEquals(10, editorSmartHomeOffset("abcdef    tail", 6, 14, 13))
        assertEquals(6, editorSmartHomeOffset("abcdef    tail", 6, 14, 10))
    }

    @Test fun pageRowsKeepAnOverlapAndWorkWithSmallOrKeyboardReducedViewports() {
        assertEquals(11, editorPageRowCount(250f, 20f))
        assertEquals(5, editorPageRowCount(120f, 20f))
        assertEquals(1, editorPageRowCount(20f, 20f))
        assertEquals(1, editorPageRowCount(0f, 20f))
    }
}
