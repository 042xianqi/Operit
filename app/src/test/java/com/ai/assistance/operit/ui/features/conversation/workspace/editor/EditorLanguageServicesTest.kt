package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionTextEdit
import org.junit.Assert.*
import org.junit.Test

class EditorLanguageServicesTest {
    @Test fun formattingPreservesLargeNumbersDuplicateKeysAndEscapedStrings() {
        val raw = "{\"large\":9007199254740993123456789,\"same\":1,\"same\":2,\"n\":-0.00e+50,\"text\":\"a  b\\n\\u4E2D\\\"\"}"
        val formatted = formatEditorJson(raw, "  ")
        assertTrue(formatted.contains("9007199254740993123456789"))
        assertTrue(formatted.contains("-0.00e+50"))
        assertEquals(2, Regex("\"same\":").findAll(formatted).count())
        assertTrue(formatted.contains("\"a  b\\n\\u4E2D\\\"\""))
        assertEquals(formatted, formatEditorJson(formatted, "  "))
    }

    @Test fun formattingRespectsIndentAndEmptyContainersAtEveryNestingLevel() {
        val raw = " { \"items\" : [ {}, [], { \"ok\" : true } ] } "
        val result = formatEditorJson(raw, "\t")
        assertEquals("{\n\t\"items\": [\n\t\t{},\n\t\t[],\n\t\t{\n\t\t\t\"ok\": true\n\t\t}\n\t]\n}", result)
        assertEquals("{}", formatEditorJson(" { } ", "  "))
        assertEquals("\"空 格😀\"", formatEditorJson("  \"空 格😀\" ", "  "))
    }

    @Test fun malformedJsonIsRejectedBeforeAnyFormattingResultIsReturned() {
        for (raw in listOf("{\"a\":1,}", "[1,", "{bad}", "{\"x\":\"unfinished", "[NaN]", "[01]", "[1e]", "{\"x\":undefined,\"x\":1}")) {
            try { formatEditorJson(raw, "  "); fail("必须拒绝无效 JSON：$raw") }
            catch (_: kotlinx.serialization.SerializationException) { }
        }
    }

    @Test fun diagnosticsUseExclusiveEndsAndKeepEofInsertionPoints() {
        assertTrue(EditorDiagnostic(2, 4, "错误").contains(2))
        assertFalse(EditorDiagnostic(2, 4, "错误").contains(4))
        val eof = EditorDiagnostic(5, 5, "缺少括号")
        assertTrue(eof.contains(5))
        assertEquals(5..5, diagnosticRowRange(eof, EditorVisualRow(3, 5, 1, true), "12345"))
    }

    @Test fun underlineRangesFollowWrappedRowsWithoutSplittingSupplementaryCharacters() {
        val source = "a😀bcdef"
        val layout = EditorVisualLayout(source, 4, 1)
        val diagnostic = EditorDiagnostic(2, 7, "错误")
        val ranges = layout.rows.mapNotNull { diagnosticRowRange(diagnostic, it, source) }
        assertEquals(1, ranges.first().first)
        assertEquals(7, ranges.last().last)
        ranges.forEach { range ->
            assertFalse(range.first == 2)
            assertFalse(range.last == 2)
        }
    }

    @Test fun errorsAtANewlineKeepAVisibleMarkerAtTheEndOfTheLine() {
        val source = "abc\ndef"
        val row = EditorVisualRow(0, 3, 0, true)
        assertEquals(3..3, diagnosticRowRange(EditorDiagnostic(3, 4, "缺少逗号"), row, source))
    }

    @Test fun completionEditsRejectChangedDraftsAndInvalidOffsets() {
        val source = "{\"😀\":0,\"fi\"}"
        val start = source.indexOf("\"fi\"")
        assertTrue(CompletionTextEdit(source, start, start + 4, start, start).matches(source))
        assertFalse(CompletionTextEdit(source, start, start + 4, start, start).matches(source + " "))
        assertFalse(CompletionTextEdit(source, start, source.length + 1, start, start).matches(source))
    }

    @Test fun popupsStayInsideTheWindowAndAboveTheKeyboard() {
        val position = editorPopupPosition(IntOffset(350, 500), bottomLimit = 550, aboveOffset = 40)
            .calculatePosition(IntRect.Zero, IntSize(400, 800), LayoutDirection.Ltr, IntSize(260, 200))
        assertEquals(140, position.x)
        assertTrue(position.y >= 0)
        assertTrue(position.y + 200 <= 460)
        val resized = editorPopupPosition(IntOffset(350, 500), bottomLimit = 550, aboveOffset = 40)
            .calculatePosition(IntRect.Zero, IntSize(400, 550), LayoutDirection.Ltr, IntSize(260, 200))
        assertEquals(position, resized)
    }
}