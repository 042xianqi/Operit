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
class WorkspaceEditorProductivityInputTest {
    @Test fun ctrlArrowsSelectionAndDeletionUseTheSameWordBoundaries() = withEditor("foo  bar") { editor, _, input, session ->
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON)
        selection(session, 5, 5)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        selection(session, 5, 8)
        key(input, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        selection(session, 5, 5)
        key(input, KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON)
        assertEquals("bar", editor.getText())
        editor.undo()
        assertEquals("foo  bar", editor.getText())
        input.setSelection(0, 0)
        key(input, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.META_CTRL_ON)
        assertEquals("bar", editor.getText())
    }

    @Test fun independentCtrlAndAltPressAndReleaseEventsAreNotLost() = withEditor("foo  bar\nlast") { editor, _, input, session ->
        key(input, KeyEvent.KEYCODE_CTRL_LEFT)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT)
        selection(session, 5, 5)
        key(input, KeyEvent.KEYCODE_CTRL_LEFT, action = KeyEvent.ACTION_UP)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT)
        selection(session, 6, 6)
        key(input, KeyEvent.KEYCODE_ALT_LEFT)
        key(input, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("last\nfoo  bar", editor.getText())
        selection(session, 11, 11)
        key(input, KeyEvent.KEYCODE_ALT_LEFT, action = KeyEvent.ACTION_UP)
        key(input, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("last\nfoo  bar", editor.getText())
    }

    @Test fun altArrowsAndMenuActionsMoveTheSameRealLineAndCanUndo() = withEditor("first\nlast") { editor, _, input, session ->
        input.setSelection(7, 7)
        key(input, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.META_ALT_ON)
        assertEquals("last\nfirst", editor.getText())
        selection(session, 1, 1)
        editor.undo()
        editor.performEditorAction(EditorAction.MOVE_LINES_UP)
        assertEquals("last\nfirst", editor.getText())
        selection(session, 1, 1)
        editor.performEditorAction(EditorAction.MOVE_LINES_DOWN)
        assertEquals("first\nlast", editor.getText())
    }

    @Test fun smartHomeAndDocumentHomeEndPreserveTheSelectionAnchor() = withEditor("    first\n  next") { editor, _, input, session ->
        input.setSelection(8, 8)
        key(input, KeyEvent.KEYCODE_MOVE_HOME)
        selection(session, 4, 4)
        key(input, KeyEvent.KEYCODE_MOVE_HOME)
        selection(session, 0, 0)
        key(input, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.META_SHIFT_ON)
        selection(session, 0, 4)
        key(input, KeyEvent.KEYCODE_MOVE_END, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        selection(session, 0, editor.getText().length)
        key(input, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.META_CTRL_ON)
        selection(session, 0, 0)
        key(input, KeyEvent.KEYCODE_MOVE_END, KeyEvent.META_CTRL_ON)
        selection(session, editor.getText().length, editor.getText().length)
        key(input, KeyEvent.KEYCODE_DPAD_UP)
        selection(session, 6, 6)
        assertFalse(session.status.canUndo)
    }

    @Test fun pageMovementUsesTheViewportAndPreservesColumnAndShiftAnchor() = withEditor(List(30) { "abcdef" }.joinToString("\n")) { editor, canvas, input, session ->
        sixRowViewport(editor, canvas)
        input.setSelection(2, 2)
        key(input, KeyEvent.KEYCODE_PAGE_DOWN)
        selection(session, 37, 37)
        key(input, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.META_SHIFT_ON)
        selection(session, 37, 72)
        key(input, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.META_SHIFT_ON)
        selection(session, 37, 37)
        key(input, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.META_SHIFT_ON)
        selection(session, 37, 2)
        assertFalse(session.status.canUndo)
    }

    @Test fun ctrlScrollingDoesNotMoveTheSelectionOrChangeTheDocument() = withEditor(List(60) { "abcdef" }.joinToString("\n")) { editor, canvas, input, session ->
        sixRowViewport(editor, canvas)
        input.setSelection(2, 4)
        val before = field(canvas, "scrollOffsetY") as Float
        key(input, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.META_CTRL_ON)
        selection(session, 2, 4)
        assertTrue((field(canvas, "scrollOffsetY") as Float) > before)
        val page = field(canvas, "scrollOffsetY") as Float
        key(input, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.META_CTRL_ON)
        assertTrue((field(canvas, "scrollOffsetY") as Float) < page)
        selection(session, 2, 4)
        assertFalse(session.status.canUndo)
    }

    @Test fun wrappedPageNavigationStaysInsideTheRealLineAndClampsAtDocumentEdges() = withEditor("abcd ".repeat(300)) { editor, canvas, input, session ->
        editor.setEditorSettings(EditorSettings(wordWrap = true))
        sixRowViewport(editor, canvas, width = 240)
        key(input, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.META_SHIFT_ON)
        assertEquals(0, session.status.selectionStart)
        assertTrue(session.status.selectionEnd > 0)
        assertTrue(session.status.selectionEnd < editor.getText().length)
        assertEquals(0, session.document.getLineForOffset(session.status.selectionEnd))
        input.setSelection(editor.getText().length, editor.getText().length)
        key(input, KeyEvent.KEYCODE_PAGE_DOWN)
        selection(session, editor.getText().length, editor.getText().length)
        input.setSelection(0, 0)
        key(input, KeyEvent.KEYCODE_PAGE_UP)
        selection(session, 0, 0)
    }

    @Test fun readOnlyKeepsNavigationWhileBlockingLineMovesWordDeletionAndCleanup() = withEditor("foo  bar  \nlast") { editor, _, input, session ->
        editor.setReadOnly(true)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON)
        selection(session, 5, 5)
        for (action in listOf(EditorAction.MOVE_LINES_UP, EditorAction.MOVE_LINES_DOWN, EditorAction.TRIM_TRAILING_WHITESPACE)) {
            editor.performEditorAction(action)
        }
        key(input, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.META_ALT_ON)
        key(input, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.META_CTRL_ON)
        key(input, KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON)
        assertEquals("foo  bar  \nlast", editor.getText())
        assertFalse(session.status.canUndo)
    }

    @Test fun ctrlArrowsAndWordDeletionStopBeforeCrossingEachNewline() = withEditor("first\n\nthird") { editor, _, input, session ->
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON)
        selection(session, 5, 5)
        key(input, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_CTRL_ON)
        selection(session, 0, 0)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        selection(session, 0, 5)
        input.setSelection(5, 5)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON)
        selection(session, 6, 6)
        key(input, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON)
        selection(session, 7, 7)
        key(input, KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON)
        assertEquals("first\nthird", editor.getText())
        editor.undo()
        input.setSelection(0, 0)
        key(input, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.META_CTRL_ON)
        assertEquals("\n\nthird", editor.getText())
        editor.undo()
        assertEquals("first\n\nthird", editor.getText())
    }

    private fun sixRowViewport(editor: NativeCodeEditor, canvas: CanvasCodeEditorView, width: Int = 800) {
        val padding = field(canvas, "verticalPaddingPx") as Float
        val lineHeight = (field(canvas, "metrics") as EditorMetrics).lineHeight
        val height = (padding * 2f + lineHeight * 6f + 1f).toInt()
        editor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        editor.layout(0, 0, width, height)
    }

    private fun key(input: InputConnection, code: Int, meta: Int = 0, action: Int = KeyEvent.ACTION_DOWN) {
        assertTrue(input.sendKeyEvent(KeyEvent(0L, 0L, action, code, 0, meta)))
    }

    private fun selection(session: EditorSession, start: Int, end: Int) {
        assertEquals(start, session.status.selectionStart)
        assertEquals(end, session.status.selectionEnd)
    }

    private fun field(view: CanvasCodeEditorView, name: String): Any? = CanvasCodeEditorView::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(view)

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
                action(editor, canvas, canvas.onCreateInputConnection(EditorInfo()), session)
            } finally { editor.release() }
        }
    }
}
