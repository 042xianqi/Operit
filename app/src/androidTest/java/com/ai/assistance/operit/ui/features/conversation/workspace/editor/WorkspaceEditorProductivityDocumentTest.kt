package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorProductivityDocumentTest {
    @Test fun movingAnExclusiveMultilineSelectionUpPreservesDirectionAndOneUndoStep() {
        for (reversed in listOf(false, true)) {
            val document = EditorDocument("A\nbb\nccc\nD")
            document.setSelection(if (reversed) 9 else 2, if (reversed) 2 else 9)
            assertTrue(document.moveSelectedLines(-1))
            assertEquals("bb\nccc\nA\nD", document.textString())
            assertEquals(if (reversed) 7 else 0, document.selectionStart)
            assertEquals(if (reversed) 0 else 7, document.selectionEnd)
            assertTrue(document.undo())
            assertEquals("A\nbb\nccc\nD", document.textString())
            assertEquals(if (reversed) 9 else 2, document.selectionStart)
            assertEquals(if (reversed) 2 else 9, document.selectionEnd)
            assertFalse(document.canUndo())
            assertTrue(document.redo())
            assertEquals("bb\nccc\nA\nD", document.textString())
        }
    }

    @Test fun movingABlockToTheLastLineDoesNotAddANewlineOrSelectAnUnrelatedLine() {
        val document = EditorDocument("A\nbb\nccc\nD")
        document.setSelection(9, 2)
        assertTrue(document.moveSelectedLines(1))
        assertEquals("A\nD\nbb\nccc", document.textString())
        assertEquals(10, document.selectionStart)
        assertEquals(4, document.selectionEnd)
        assertTrue(document.undo())
        assertEquals("A\nbb\nccc\nD", document.textString())
        assertEquals(9, document.selectionStart)
        assertEquals(2, document.selectionEnd)
    }

    @Test fun aCaretFollowsItsLineIncludingTheLastLineWithoutATerminator() {
        val document = EditorDocument("first\nlast")
        document.collapseSelection(7)
        assertTrue(document.moveSelectedLines(-1))
        assertEquals("last\nfirst", document.textString())
        assertEquals(1, document.selectionEnd)
        assertFalse(document.hasSelection())
        assertTrue(document.undo())
        assertEquals(7, document.selectionEnd)
        document.collapseSelection(2)
        assertTrue(document.moveSelectedLines(1))
        assertEquals("last\nfirst", document.textString())
        assertEquals(7, document.selectionEnd)
    }

    @Test fun documentEdgesAndIdenticalLineMovesDoNotCreateTextHistory() {
        val document = EditorDocument("same\nsame")
        assertFalse(document.canMoveSelectedLines(-1))
        assertFalse(document.moveSelectedLines(-1))
        document.collapseSelection(6)
        assertFalse(document.canMoveSelectedLines(1))
        assertFalse(document.moveSelectedLines(1))
        val version = document.version
        assertFalse(document.moveSelectedLines(-1))
        assertEquals(1, document.selectionEnd)
        assertEquals(version, document.version)
        assertEquals("same\nsame", document.textString())
        assertFalse(document.canUndo())
    }

    @Test fun emptyLinesMoveAsRealLinesWithoutDuplicatingSeparators() {
        val document = EditorDocument("a\n\nb")
        document.collapseSelection(2)
        assertTrue(document.moveSelectedLines(-1))
        assertEquals("\na\nb", document.textString())
        assertEquals(0, document.selectionEnd)
        assertTrue(document.undo())
        assertEquals("a\n\nb", document.textString())
        val finalEmpty = EditorDocument("a\n")
        finalEmpty.collapseSelection(2)
        assertTrue(finalEmpty.moveSelectedLines(-1))
        assertEquals("\na", finalEmpty.textString())
    }

    @Test fun trimmingKeepsNonAsciiWhitespaceAndMapsReversedSelectionAndSearchScope() {
        val original = "a \t\n  b\t \n\nx\u00A0 \t"
        val document = EditorDocument(original)
        document.setSelection(original.length, 6)
        document.searchScope = EditorSearchScope(6, 9)
        assertTrue(document.trimTrailingWhitespace())
        assertEquals("a\n  b\n\nx\u00A0", document.textString())
        assertEquals(9, document.selectionStart)
        assertEquals(4, document.selectionEnd)
        assertEquals(EditorSearchScope(4, 5), document.searchScope)
        val version = document.version
        assertFalse(document.trimTrailingWhitespace())
        assertEquals(version, document.version)
        assertTrue(document.undo())
        assertEquals(original, document.textString())
        assertEquals(original.length, document.selectionStart)
        assertEquals(6, document.selectionEnd)
        assertEquals(EditorSearchScope(6, 9), document.searchScope)
        assertFalse(document.canUndo())
        assertTrue(document.redo())
        assertEquals("a\n  b\n\nx\u00A0", document.textString())
    }

    @Test fun trimmingPreservesFinalNewlinesAndAutomaticPairProvenance() {
        for (original in listOf("a  \n", "a  ", "  \n\t\n")) {
            val document = EditorDocument(original)
            val newlineCount = original.count { it == '\n' }
            assertTrue(document.trimTrailingWhitespace())
            assertEquals(newlineCount, document.textString().count { it == '\n' })
            assertEquals(original.endsWith('\n'), document.textString().endsWith('\n'))
        }
        val document = EditorDocument("a  \n")
        document.collapseSelection(4)
        document.insertTypedText("(")
        assertTrue(document.trimTrailingWhitespace())
        assertEquals("a\n()", document.textString())
        assertFalse(document.insertTypedText(")"))
        assertEquals("a\n()", document.textString())
        assertEquals(4, document.selectionEnd)
    }

    @Test fun wordDeletionUsesTheNavigationBoundariesAndOnlyDeletesAnExistingSelection() {
        for (backward in listOf(false, true)) {
            val document = EditorDocument("foo  bar")
            document.collapseSelection(if (backward) 5 else 0)
            assertTrue(document.deleteWord(backward))
            assertEquals("bar", document.textString())
            assertEquals(0, document.selectionEnd)
            assertTrue(document.undo())
            assertEquals("foo  bar", document.textString())
            assertFalse(document.canUndo())
        }
        val document = EditorDocument("foo  bar")
        document.setSelection(7, 1)
        assertTrue(document.deleteWord(true))
        assertEquals("fr", document.textString())
        assertTrue(document.undo())
        assertEquals(7, document.selectionStart)
        assertEquals(1, document.selectionEnd)
    }

    @Test fun wordDeletionAndCleanupAtAnEmptyDocumentAreNoOps() {
        val document = EditorDocument("")
        assertFalse(document.deleteWord(true))
        assertFalse(document.deleteWord(false))
        assertFalse(document.trimTrailingWhitespace())
        assertFalse(document.moveSelectedLines(-1))
        assertFalse(document.moveSelectedLines(1))
        assertFalse(document.canUndo())
    }
}
