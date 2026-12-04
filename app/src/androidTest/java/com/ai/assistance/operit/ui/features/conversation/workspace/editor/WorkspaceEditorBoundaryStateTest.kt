package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorBoundaryStateTest {
    @Test fun samePairsToggleAllFourAdjacentSelectionShapesInEitherDirection() {
        for (pair in listOf("()", "[]", "{}", "''", "\"\"")) {
            val original = "x${pair[0]}你好${pair[1]}!"
            for ((start, end) in listOf(1 to 5, 2 to 4, 1 to 4, 2 to 5)) {
                for (reverse in listOf(false, true)) {
                    for (input in listOf(pair.take(1), pair)) {
                        val document = EditorDocument(original)
                        document.setSelection(if (reverse) end else start, if (reverse) start else end)
                        document.insertTypedText(input)
                        assertEquals("x你好!", document.textString())
                        assertEquals(if (reverse) 3 else 1, document.selectionStart)
                        assertEquals(if (reverse) 1 else 3, document.selectionEnd)
                        assertTrue(document.undo())
                        assertEquals(original, document.textString())
                        assertEquals(if (reverse) end else start, document.selectionStart)
                        assertEquals(if (reverse) start else end, document.selectionEnd)
                        assertFalse(document.canUndo())
                        assertTrue(document.redo())
                        assertEquals("x你好!", document.textString())
                    }
                }
            }
        }
    }

    @Test fun differentSymbolsNestAtTheActualSelectionAndSameSymbolsRemoveOneLayer() {
        data class Case(val source: String, val start: Int, val end: Int, val expected: String)
        val cases = listOf(
            Case("\"你好\"", 0, 4, "(\"你好\")"),
            Case("\"你好\"", 1, 3, "\"(你好)\""),
            Case("(\"你好\")", 1, 5, "\"你好\""),
            Case("(\"你好\")", 2, 4, "(\"(你好)\")"),
            Case("((你好))", 0, 6, "(你好)"),
            Case("((你好))", 2, 4, "(你好)"),
        )
        for (case in cases) {
            val document = EditorDocument(case.source)
            document.setSelection(case.start, case.end)
            document.insertTypedText("()")
            assertEquals(case.expected, document.textString())
            assertTrue(document.undo())
            assertEquals(case.source, document.textString())
        }
    }

    @Test fun wrappingAndUnwrappingKeepInnerAutoPairsAndSearchScopePositions() {
        val document = EditorDocument("")
        document.insertTypedText("(")
        document.insertTypedText("[")
        assertEquals("([])", document.textString())
        document.searchScope = EditorSearchScope(1, 3)
        document.selectAll()
        document.insertTypedText("\"\"")
        assertEquals("\"([])\"", document.textString())
        assertEquals(EditorSearchScope(2, 4), document.searchScope)
        document.insertTypedText("\"\"")
        assertEquals("([])", document.textString())
        assertEquals(EditorSearchScope(1, 3), document.searchScope)
        document.collapseSelection(2)
        assertFalse(document.insertTypedText("]"))
        assertFalse(document.insertTypedText(")"))
        assertEquals(4, document.selectionEnd)
        assertTrue(document.undo())
        assertEquals("\"([])\"", document.textString())
        assertEquals(EditorSearchScope(2, 4), document.searchScope)
        assertTrue(document.redo())
        assertEquals("([])", document.textString())
    }

    @Test fun returningToOriginalContentClearsChangesDespiteNewVersionsOrClearedHistory() {
        val document = EditorDocument("原文\nsecond")
        assertFalse(document.hasUnsavedChanges)
        document.selectAll()
        document.insertTypedText("改动\nsecond")
        assertTrue(document.hasUnsavedChanges)
        assertTrue(document.undo())
        assertTrue(document.version > 0)
        assertFalse(document.hasUnsavedChanges)
        assertTrue(document.redo())
        assertTrue(document.hasUnsavedChanges)
        document.selectAll()
        document.insertTypedText("原文\nsecond")
        assertFalse(document.hasUnsavedChanges)
        document.selectAll()
        document.insertTypedText("新稿")
        document.clearHistory()
        assertTrue(document.hasUnsavedChanges)
    }

    @Test fun successfulSaveUsesCapturedContentWhileLaterEditsAndUndoRemainAccurate() {
        val document = EditorDocument("original")
        document.insertTypedText("x")
        val saved = document.snapshot()
        document.insertTypedText("y")
        document.markSaved(saved)
        assertTrue(document.hasUnsavedChanges)
        assertTrue(document.undo())
        assertFalse(document.hasUnsavedChanges)
        assertTrue(document.undo())
        assertTrue(document.hasUnsavedChanges)
        assertTrue(document.redo())
        assertFalse(document.hasUnsavedChanges)
        assertTrue(document.redo())
        assertTrue(document.hasUnsavedChanges)
        assertEquals("originalx", saved.toString())
    }

    @Test fun aSuccessfulSaveAfterUndoAndAReplacementSessionUseTheWrittenSnapshot() {
        val document = EditorDocument("original")
        document.insertTypedText("x")
        val written = document.snapshot()
        document.insertTypedText("y")
        document.undo()
        document.markSaved(written)
        assertFalse(document.hasUnsavedChanges)
        val reloaded = EditorDocument("reloaded")
        reloaded.markSaved(written)
        assertTrue(reloaded.hasUnsavedChanges)
        reloaded.selectAll()
        reloaded.insertTypedText(written.toString())
        assertFalse(reloaded.hasUnsavedChanges)
    }

    @Test fun keepingEditsComparesAgainstExternalContentAndMissingFilesStayUnsaved() {
        val document = EditorDocument("same")
        document.updateSavedContent("same", true)
        assertFalse(document.hasUnsavedChanges)
        document.updateSavedContent("other", true)
        assertTrue(document.hasUnsavedChanges)
        document.selectAll()
        document.insertTypedText("other")
        assertFalse(document.hasUnsavedChanges)
        document.updateSavedContent("", false)
        assertTrue(document.hasUnsavedChanges)
        document.selectAll()
        document.insertTypedText("")
        assertTrue(document.hasUnsavedChanges)
        document.markSaved(document.snapshot())
        assertFalse(document.hasUnsavedChanges)
    }
}
