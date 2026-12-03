package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorSelectionPolishTest {
    @Test fun whitespaceSelectionStaysWithinTheTouchedRealLine() {
        val source = "left \t\n  \n\tright  "
        val document = EditorDocument(source)
        for ((offsets, expected) in listOf((4..6) to (4 to 6), (7..9) to (7 to 9), (10..10) to (10 to 11))) {
            for (offset in offsets) {
                document.selectWordAt(offset)
                assertEquals(expected.first, document.selectionStart)
                assertEquals(expected.second, document.selectionEnd)
            }
        }
        document.selectWordAt(source.length)
        assertEquals(source.length - 2, document.selectionStart)
        assertEquals(source.length, document.selectionEnd)
        assertEquals(source, document.textString())
        assertFalse(document.canUndo())
    }

    @Test fun whitespaceOnlyDocumentsAndEmptyDocumentsHaveExactSelectionBounds() {
        val document = EditorDocument(" \t\n\n ")
        for (offset in 0..document.length()) {
            document.selectWordAt(offset)
            val expected = when (offset) { in 0..2 -> 0 to 2; 3 -> 3 to 3; else -> 4 to 5 }
            assertEquals(expected.first, document.selectionStart)
            assertEquals(expected.second, document.selectionEnd)
        }
        document.setText("")
        document.selectWordAt(0)
        assertFalse(document.hasSelection())
        assertEquals(0, document.selectionEnd)
    }

    @Test fun punctuationAndSurrogatePairsDoNotSelectThePreviousWordOrHalfASymbol() {
        val document = EditorDocument("name,🙂 end")
        document.selectWordAt(4)
        assertEquals(4, document.selectionStart)
        assertEquals(5, document.selectionEnd)
        // 低代理项偏移仍须选中完整的 emoji。
        document.selectWordAt(6)
        assertEquals(5, document.selectionStart)
        assertEquals(7, document.selectionEnd)
        document.selectWordAt(2)
        assertEquals(0, document.selectionStart)
        assertEquals(4, document.selectionEnd)
    }

    @Test fun completePairsWrapEitherSelectionDirectionInOneUndoStep() {
        for (pair in listOf("()", "[]", "{}", "''", "\"\"")) {
            for (reversed in listOf(false, true)) {
                val document = EditorDocument("xhello!")
                val start = if (reversed) 6 else 1
                val end = if (reversed) 1 else 6
                document.setSelection(start, end)
                document.insertTypedText(pair)
                assertEquals("x${pair[0]}hello${pair[1]}!", document.textString())
                assertEquals(start + 1, document.selectionStart)
                assertEquals(end + 1, document.selectionEnd)
                assertTrue(document.undo())
                assertEquals("xhello!", document.textString())
                assertEquals(start, document.selectionStart)
                assertEquals(end, document.selectionEnd)
                assertFalse(document.canUndo())
                assertTrue(document.redo())
                assertEquals("x${pair[0]}hello${pair[1]}!", document.textString())
            }
        }
    }

    @Test fun ordinaryCommitsComposingAndPasteKeepTheirReplacementSemantics() {
        for (value in listOf("(text)", "\"text\"", "（）", "([", "abc")) {
            val document = EditorDocument("hello")
            document.selectAll()
            document.insertTypedText(value)
            assertEquals(value, document.textString())
        }
        val composing = EditorDocument("hello")
        composing.selectAll()
        composing.setComposingText("ni")
        composing.insertTypedText("()")
        composing.finishComposingText()
        assertEquals("()", composing.textString())
        val pasted = EditorDocument("hello")
        pasted.selectAll()
        pasted.pasteText("()", "    ", "text", null, true)
        assertEquals("()", pasted.textString())
    }

    @Test fun shiftVerticalMovementKeepsTheAnchorAndPreferredColumnAcrossShortLines() = withEditor("abcdef\nx\nabcdef") { _, _, input, session ->
        input.setSelection(5, 5)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN, shift = true)
        assertSelection(session, 5, 8)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN, shift = true)
        assertSelection(session, 5, 14)
        key(input, KeyEvent.KEYCODE_DPAD_UP, shift = true)
        assertSelection(session, 5, 8)
        key(input, KeyEvent.KEYCODE_DPAD_UP, shift = true)
        assertSelection(session, 5, 5)
        assertFalse(session.status.canUndo)
    }

    @Test fun independentShiftPressAndReleaseFromImeExtendThenStopSelecting() = withEditor("abcdef\nx\nabcdef") { _, _, input, session ->
        input.setSelection(5, 5)
        key(input, KeyEvent.KEYCODE_SHIFT_LEFT)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN)
        assertSelection(session, 5, 8)
        key(input, KeyEvent.KEYCODE_SHIFT_LEFT, action = KeyEvent.ACTION_UP)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN)
        assertSelection(session, 14, 14)
    }

    @Test fun physicalShiftReleaseAndHostDeactivationClearHeldModifiers() = withEditor("abcdef\nx\nabcdef") { editor, canvas, input, session ->
        input.setSelection(5, 5)
        assertTrue(canvas.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)))
        assertTrue(canvas.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)))
        assertSelection(session, 5, 8)
        assertTrue(canvas.onKeyUp(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)))
        key(input, KeyEvent.KEYCODE_DPAD_DOWN)
        assertSelection(session, 14, 14)
        key(input, KeyEvent.KEYCODE_SHIFT_RIGHT)
        editor.setHostActive(false)
        editor.setHostActive(true)
        input.setSelection(5, 5)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN)
        assertSelection(session, 8, 8)
    }

    @Test fun preImeShiftNavigationUsesTheEditorBeforeTheImeConsumesTheArrow() = withEditor("abc\ndef") { _, canvas, input, session ->
        input.setSelection(1, 1)
        val down = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0, KeyEvent.META_SHIFT_ON)
        assertTrue(canvas.onKeyPreIme(down.keyCode, down))
        assertSelection(session, 1, 5)
        val home = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_HOME, 0, KeyEvent.META_SHIFT_ON)
        assertTrue(canvas.onKeyPreIme(home.keyCode, home))
        assertSelection(session, 1, 4)
    }

    @Test fun plainHorizontalArrowsCollapseEitherDirectionWithoutSkippingAnotherSymbol() = withEditor("a🙂bc") { _, _, input, session ->
        for ((start, end) in listOf(1 to 4, 4 to 1)) {
            input.setSelection(start, end)
            key(input, KeyEvent.KEYCODE_DPAD_LEFT)
            assertSelection(session, 1, 1)
            key(input, KeyEvent.KEYCODE_DPAD_LEFT)
            assertSelection(session, 0, 0)
            input.setSelection(start, end)
            key(input, KeyEvent.KEYCODE_DPAD_RIGHT)
            assertSelection(session, 4, 4)
            key(input, KeyEvent.KEYCODE_DPAD_RIGHT)
            assertSelection(session, 5, 5)
        }
    }

    @Test fun shiftHorizontalArrowsExpandAndShrinkAcrossACompleteEmoji() = withEditor("a🙂bc") { _, _, input, session ->
        input.setSelection(4, 4)
        key(input, KeyEvent.KEYCODE_DPAD_LEFT, shift = true)
        assertSelection(session, 4, 3)
        key(input, KeyEvent.KEYCODE_DPAD_LEFT, shift = true)
        assertSelection(session, 4, 1)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, shift = true)
        assertSelection(session, 4, 3)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, shift = true)
        assertSelection(session, 4, 4)
    }

    @Test fun imeAndSymbolBarBothWrapACompletePair() = withEditor("hello") { editor, _, input, session ->
        input.setSelection(0, 5)
        input.commitText("()", 1)
        assertEquals("(hello)", editor.getText())
        assertSelection(session, 1, 6)
        editor.undo()
        input.setSelection(5, 0)
        editor.insertSymbol("\"\"")
        assertEquals("\"hello\"", editor.getText())
        assertSelection(session, 6, 1)
    }

    @Test fun imeAndSymbolBarToggleTheSameExistingPair() = withEditor("\"你好\"") { editor, _, input, session ->
        input.setSelection(0, 4)
        input.commitText("\"\"", 1)
        assertEquals("你好", editor.getText())
        assertSelection(session, 0, 2)
        editor.undo()
        input.setSelection(4, 1)
        editor.insertSymbol("\"\"")
        assertEquals("你好", editor.getText())
        assertSelection(session, 2, 0)
    }

    private fun key(input: InputConnection, code: Int, shift: Boolean = false, action: Int = KeyEvent.ACTION_DOWN) {
        assertTrue(input.sendKeyEvent(KeyEvent(0L, 0L, action, code, 0, if (shift) KeyEvent.META_SHIFT_ON else 0)))
    }

    private fun assertSelection(session: EditorSession, start: Int, end: Int) {
        assertEquals(start, session.status.selectionStart)
        assertEquals(end, session.status.selectionEnd)
    }

    private fun withEditor(source: String, action: (NativeCodeEditor, CanvasCodeEditorView, InputConnection, EditorSession) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val editor = NativeCodeEditor(instrumentation.targetContext)
            try {
                val session = EditorSession(source)
                editor.bindSession(session)
                editor.setCompletionEnabled(false)
                editor.setEditorSettings(EditorSettings(wordWrap = false))
                editor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
                editor.layout(0, 0, 800, 600)
                val canvas = editor.getChildAt(0) as CanvasCodeEditorView
                val input = canvas.onCreateInputConnection(EditorInfo())
                action(editor, canvas, input, session)
            } finally { editor.release() }
        }
    }
}
