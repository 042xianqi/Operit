package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import org.junit.Assert.*
import org.junit.Test

class WorkspaceEditorInputEditingTest {
    @Test fun asciiOpeningBracketsImmediatelyInsertTheirCloserAndCenterTheCaret() {
        for ((opening, closing) in listOf("(" to ")", "[" to "]", "{" to "}")) {
            for (language in listOf(null, "javascript")) {
                val document = EditorDocument("before ")
                assertTrue(document.insertTypedText(opening, language))
                assertEquals("before " + opening + closing, document.textString())
                assertEquals(8, document.selectionStart)
                assertEquals(8, document.selectionEnd)
                assertTrue(document.undo())
                assertEquals("before ", document.textString())
                assertTrue(document.redo())
                assertEquals("before " + opening + closing, document.textString())
                assertEquals(8, document.selectionStart)
                assertEquals(8, document.selectionEnd)
                assertFalse(document.insertTypedText(closing, language))
                assertEquals("before " + opening + closing, document.textString())
                assertEquals(9, document.selectionEnd)
            }
        }
    }
    @Test fun replacingACloserExpiresItsSourceAndUndoRestoresOnlyTheOriginalSource() {
        for ((opening, closing) in listOf("(" to ")", "[" to "]", "{" to "}")) {
            val document = EditorDocument()
            document.insertTypedText(opening, "javascript")
            document.replaceRange(1, 2, closing)
            assertTrue(document.undo())
            assertFalse(document.insertTypedText(closing, "javascript"))
            assertTrue(document.redo())
            document.collapseSelection(1)
            assertTrue(document.insertTypedText(closing, "javascript"))
            assertEquals(opening + closing + closing, document.textString())
        }
    }
    @Test fun emptyAsciiBracketsDeleteTogetherAcrossAllBackspaceEntrypointsAndUndo() {
        val deletes: List<(EditorDocument) -> Unit> = listOf(
            { it.deleteBackward() }, { it.deleteSurroundingText(1, 0) },
            { it.deleteSurroundingCodePoints(1, 0) },
        )
        for (pair in listOf("()", "[]", "{}")) for (delete in deletes) {
            val document = EditorDocument(pair)
            document.collapseSelection(1)
            delete(document)
            assertEquals("", document.textString())
            assertTrue(document.undo())
            assertEquals(pair, document.textString())
            assertEquals(1, document.selectionEnd)
            assertTrue(document.redo())
            assertEquals("", document.textString())
        }
    }

    @Test fun backspaceKeepsTheGeneratedCloserForAnUnclosedOuterBraceAndUndoRestoresBothBraces() {
        val deletes: List<(EditorDocument) -> Unit> = listOf(
            { it.deleteBackward() }, { it.deleteSurroundingText(1, 0) },
            { it.deleteSurroundingCodePoints(1, 0) },
        )
        for (delete in deletes) {
            val document = EditorDocument("{\n")
            assertTrue(document.insertTypedText("{", "javascript"))
            assertEquals("{\n{}", document.textString())
            assertEquals(3, document.selectionEnd)

            delete(document)
            assertEquals("{\n}", document.textString())
            assertEquals(2, document.selectionStart)
            assertEquals(2, document.selectionEnd)
            assertTrue(document.undo())
            assertEquals("{\n{}", document.textString())
            assertEquals(3, document.selectionEnd)
            assertTrue(document.redo())
            assertEquals("{\n}", document.textString())
            assertEquals(2, document.selectionEnd)
            val version = document.version
            assertFalse(document.insertTypedText("}", "javascript"))
            assertEquals(version, document.version)
            assertEquals("{\n}", document.textString())
            assertEquals(3, document.selectionEnd)
        }
    }

    @Test fun backspaceDeletesManualBracesAndOrdinaryGeneratedBracesAsPairs() {
        for ((prefix, suffix) in listOf("" to "", "{\n    " to "\n}")) {
            val document = EditorDocument(prefix + suffix)
            document.collapseSelection(prefix.length)
            assertTrue(document.insertTypedText("{", "javascript"))
            document.deleteBackward()
            assertEquals(prefix + suffix, document.textString())
            assertEquals(prefix.length, document.selectionEnd)
        }

        val manual = EditorDocument("{\n{}")
        manual.collapseSelection(3)
        manual.deleteBackward()
        assertEquals("{\n", manual.textString())
        assertEquals(2, manual.selectionEnd)
    }

    @Test fun backspaceNeverPairsAfterTheCloserInsideNonemptyPairsOrForFullWidthCharacters() {
        for ((source, cursor, expected) in listOf(
            Triple("()", 2, "("), Triple("( )", 1, " )"), Triple("（ ）", 1, " ）"),
            Triple("（）", 1, "）"), Triple("［］", 1, "］"), Triple("｛｝", 1, "｝"),
        )) {
            val document = EditorDocument(source)
            document.collapseSelection(cursor)
            document.deleteBackward()
            assertEquals(expected, document.textString())
        }
        val selected = EditorDocument("()")
        selected.setSelection(0, 1)
        selected.deleteBackward()
        assertEquals(")", selected.textString())
        val forward = EditorDocument("()")
        forward.collapseSelection(1)
        forward.deleteForward()
        assertEquals("(", forward.textString())
    }

    @Test fun autoGeneratedClosersSkipButManualAndPastedClosersAreInserted() {
        for ((opening, closing) in listOf("(" to ")", "[" to "]", "{" to "}", "\"" to "\"", "'" to "'")) {
            val document = EditorDocument()
            assertTrue(document.insertTypedText(opening, "javascript"))
            assertEquals(opening + closing, document.textString())
            val version = document.version
            assertFalse(document.insertTypedText(closing, "javascript"))
            assertEquals(version, document.version)
            assertEquals(2, document.selectionEnd)
            assertTrue(document.undo())
            assertEquals("", document.textString())
        }
        for (bulk in listOf(false, true)) {
            val document = if (bulk) EditorDocument() else EditorDocument("()")
            if (bulk) document.pasteText("()")
            document.collapseSelection(1)
            assertTrue(document.insertTypedText(")", "javascript"))
            assertEquals("())", document.textString())
        }
    }

    @Test fun nestedSourcesSurviveInteriorEditsAndUndoRedoWithoutClaimingReplacedClosers() {
        val document = EditorDocument()
        document.insertTypedText("(", "javascript")
        document.insertTypedText("[", "javascript")
        document.insertTypedText("x", "javascript")
        document.undo()
        document.redo()
        assertFalse(document.insertTypedText("]", "javascript"))
        assertFalse(document.insertTypedText(")", "javascript"))
        assertEquals("([x])", document.textString())
        val replaced = EditorDocument()
        replaced.insertTypedText("(", "javascript")
        replaced.replaceRange(1, 2, ")")
        replaced.collapseSelection(1)
        assertTrue(replaced.insertTypedText(")", "javascript"))
        assertEquals("())", replaced.textString())
    }

    @Test fun autoQuotesDeleteTogetherButManualQuotesAndEscapedClosersDoNot() {
        val document = EditorDocument()
        document.insertTypedText("\"", "javascript")
        document.deleteBackward()
        assertEquals("", document.textString())
        document.undo()
        document.insertTypedText("\\", "javascript")
        assertTrue(document.insertTypedText("\"", "javascript"))
        assertEquals("\"\\\"\"", document.textString())
        val manual = EditorDocument("\"\"")
        manual.collapseSelection(1)
        manual.deleteBackward()
        assertEquals("\"", manual.textString())
    }

    @Test fun selectionWrappingPreservesDirectionAndRestoresContentInOneUndoStep() {
        for (opening in listOf("(", "[", "{", "\"", "'")) {
            val document = EditorDocument("first\nsecond")
            document.setSelection(document.length(), 0)
            document.insertTypedText(opening, "javascript")
            assertEquals(1, document.selectionEnd)
            assertEquals(13, document.selectionStart)
            document.undo()
            assertEquals("first\nsecond", document.textString())
            assertEquals(12, document.selectionStart)
            assertEquals(0, document.selectionEnd)
        }
    }

    @Test fun composingCommitAndBulkInputDoNotCreateAutomaticPairsAndUndoAsOneComposition() {
        val document = EditorDocument()
        document.setComposingText("拼")
        document.setComposingText("拼音")
        document.insertTypedText("中文", "javascript")
        assertEquals("中文", document.textString())
        assertTrue(document.undo())
        assertEquals("", document.textString())
        document.setComposingText("(")
        document.insertTypedText("(", "javascript")
        assertEquals("(", document.textString())
        document.undo()
        document.insertTypedText("{}", "javascript")
        document.collapseSelection(1)
        assertTrue(document.insertTypedText("}", "javascript"))
        assertEquals("{}}", document.textString())
    }

    @Test fun pasteAlignsCodeAndNormalizesNewlinesInOneUndoStepWithoutChangingStrings() {
        val document = EditorDocument("    ")
        document.pasteText("        if (ok) {\r\n            run();\r\n        }\r\n", language = "javascript")
        assertEquals("    if (ok) {\n        run();\n    }\n", document.textString())
        document.undo()
        assertEquals("    ", document.textString())
        document.redo()
        assertEquals("    if (ok) {\n        run();\n    }\n", document.textString())
        val literal = EditorDocument("const value = `\n    ")
        literal.pasteText("    first\n        second", language = "javascript")
        assertEquals("const value = `\n        first\n        second", literal.textString())
    }
}
