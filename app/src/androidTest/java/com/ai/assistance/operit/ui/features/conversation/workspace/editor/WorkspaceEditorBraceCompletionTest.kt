package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorBraceCompletionTest {
    private fun withEditor(
        source: String,
        settings: EditorSettings = EditorSettings(),
        block: (NativeCodeEditor, EditorSession, InputConnection) -> Unit,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val editor = NativeCodeEditor(instrumentation.targetContext)
            try {
                val session = EditorSession(source)
                editor.bindSession(session)
                editor.setHighlightFileName("main.js")
                editor.setLanguage("javascript")
                editor.setEditorSettings(settings)
                editor.setCompletionEnabled(false)
                editor.revealRange(source.length, source.length)
                val connection = requireNotNull(editor.getChildAt(0).onCreateInputConnection(EditorInfo()))
                block(editor, session, connection)
            } finally {
                editor.release()
            }
        }
    }

    private fun key(editor: NativeCodeEditor, code: Int, modifiers: Int = 0): Boolean =
        editor.getChildAt(0).onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, modifiers))

    @Test fun imeAndHardwareAsciiOpeningBracketsImmediatelyPairWithCenteredCaret() {
        for ((opening, closing) in listOf("(" to ")", "[" to "]", "{" to "}")) {
            withEditor("") { editor, session, connection ->
                assertTrue(connection.commitText(opening, 1))
                assertEquals(opening + closing, editor.getText())
                assertEquals(1, session.status.selectionStart)
                assertEquals(1, session.status.selectionEnd)
                assertTrue(connection.commitText(closing, 1))
                assertEquals(opening + closing, editor.getText())
                assertEquals(2, session.status.selectionEnd)
            }
        }
        for ((pair, code, modifiers) in listOf(
            Triple("()", KeyEvent.KEYCODE_9, KeyEvent.META_SHIFT_ON),
            Triple("[]", KeyEvent.KEYCODE_LEFT_BRACKET, 0),
            Triple("{}", KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.META_SHIFT_ON),
        )) {
            withEditor("") { editor, session, _ ->
                assertTrue(key(editor, code, modifiers))
                assertEquals(pair, editor.getText())
                assertEquals(1, session.status.selectionStart)
                assertEquals(1, session.status.selectionEnd)
            }
        }
    }
    @Test fun hardwareOpeningBraceAndBothEnterKeysCreateOneUndoableBlock() {
        val prefix = "if (ready) "
        for (enter in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            withEditor(prefix) { editor, session, _ ->
                assertTrue(key(editor, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.META_SHIFT_ON))
                assertEquals(prefix + "{}", editor.getText())
                assertTrue(key(editor, enter))
                assertEquals(prefix + "{\n    \n}", editor.getText())
                assertEquals(prefix.length + 6, session.status.selectionEnd)
                assertEquals(session.status.selectionStart, session.status.selectionEnd)
                editor.undo()
                assertEquals(prefix + "{}", editor.getText())
                editor.redo()
                assertEquals(prefix + "{\n    \n}", editor.getText())
                assertEquals(prefix.length + 6, session.status.selectionEnd)
            }
        }
    }

    @Test fun imeLfCrLfAndEditorActionsUseTheSameImmediateNewlinePath() {
        for (newline in listOf("\n", "\r\n")) {
            withEditor("if (ready) ") { editor, _, connection ->
                connection.commitText("{", 1)
                connection.commitText(newline, 1)
                assertEquals("if (ready) {\n    \n}", editor.getText())
            }
        }
        for (action in listOf(EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_DONE)) {
            withEditor("if (ready) ") { editor, _, connection ->
                connection.commitText("{", 1)
                assertTrue(connection.performEditorAction(action))
                assertEquals("if (ready) {\n    \n}", editor.getText())
            }
        }
    }

    @Test fun configuredSpaceAndTabIndentationKeepTheOuterClosingBrace() {
        val original = "function outer() {\n    if (ready) \n}"
        for ((unit, settings) in listOf("  " to EditorSettings(indentWidth = 2), "\t" to EditorSettings(useTabs = true))) {
            withEditor(original, settings) { editor, session, connection ->
                val cursor = original.indexOf("\n}")
                editor.revealRange(cursor, cursor)
                connection.commitText("{", 1)
                connection.commitText("\n", 1)
                assertEquals("function outer() {\n    if (ready) {\n    $unit\n    }\n}", editor.getText())
                assertEquals(cursor + 2 + 4 + unit.length, session.status.selectionEnd)
                editor.undo()
                assertEquals(original.replace("if (ready) ", "if (ready) {}"), editor.getText())
            }
        }
    }

    @Test fun imeSuppliedPairsAreNotDuplicatedAndExistingOuterClosersArePreserved() {
        withEditor("if (ready) ") { editor, _, connection ->
            connection.commitText("{}", 1)
            val cursor = editor.getText().length - 1
            connection.setSelection(cursor, cursor)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    \n}", editor.getText())
        }
        withEditor("if (ready) \n}") { editor, _, connection ->
            val cursor = editor.getText().indexOf('\n')
            editor.revealRange(cursor, cursor)
            connection.commitText("{", 1)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    \n}\n}", editor.getText())
        }
    }

    @Test fun stringAndCommentInputDoNotDependOnTheAsyncHighlighterFinishing() {
        for (prefix in listOf("const value = \"", "const value = '", "const value = `line\n", "// ", "/* comment\n")) {
            withEditor(prefix) { editor, _, connection ->
                connection.commitText("{", 1)
                connection.commitText("\n", 1)
                assertEquals(prefix + "{\n    ", editor.getText())
            }
        }
    }

    @Test fun bulkInputDoesNotPairWhileSelectionWrappingAndHistoryKeepGeneratedPairs() {
        withEditor("") { editor, _, connection ->
            connection.commitText("if (ready) {", 1)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    ", editor.getText())
        }
        withEditor("selected") { editor, _, connection ->
            editor.revealRange(0, 8)
            connection.commitText("{", 1)
            connection.commitText("\n", 1)
            assertEquals("{\n    \n}", editor.getText())
        }
        withEditor("") { editor, _, connection ->
            connection.commitText("{", 1)
            editor.undo()
            editor.redo()
            connection.commitText("\n", 1)
            assertEquals("{\n    \n}", editor.getText())
        }
    }

    @Test fun movingAndRepeatingTheCaretKeepExistingGeneratedPairs() {
        withEditor("if (ready) ") { editor, _, connection ->
            connection.commitText("{", 1)
            val end = editor.getText().length - 1
            connection.setSelection(0, 0)
            connection.setSelection(end, end)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    \n}", editor.getText())
        }
        withEditor("if (ready) ") { editor, _, connection ->
            editor.insertSymbol("{")
            val end = editor.getText().length - 1
            connection.setSelection(end, end)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    \n}", editor.getText())
        }
    }

    @Test fun indentSettingsReadOnlyAndCompositionRespectSeparatePairingBoundaries() {
        withEditor("if (ready) ", EditorSettings(autoIndent = false)) { editor, _, connection ->
            connection.commitText("{", 1)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n}", editor.getText())
        }
        withEditor("if (ready) ") { editor, _, connection ->
            connection.commitText("{", 1)
            editor.setReadOnly(true)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {}", editor.getText())
        }
        withEditor("if (ready) ") { editor, _, connection ->
            connection.setComposingText("{", 1)
            assertFalse(connection.performEditorAction(EditorInfo.IME_ACTION_DONE))
            assertEquals("if (ready) {", editor.getText())
            connection.finishComposingText()
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    ", editor.getText())
        }
    }
    @Test fun switchingFilesKeepsGeneratedPairsWithTheirOwningDocument() {
        withEditor("if (ready) ") { editor, session, connection ->
            connection.commitText("{", 1)
            editor.bindSession(EditorSession("other"))
            editor.bindSession(session)
            connection.commitText("\n", 1)
            assertEquals("if (ready) {\n    \n}", editor.getText())
        }
    }

    @Test fun explicitLegacyBraceInputStillCompletesOnNewlineButExistingTextDoesNotArmIt() {
        val document = EditorDocument("if (ready) ")
        document.insertTextAtCursor("{")
        document.insertNewlineWithIndent(braceSyntax = CommentSyntaxRegistry.forLanguage("javascript"))
        assertEquals("if (ready) {\n    \n}", document.textString())
        document.undo()
        assertEquals("if (ready) {", document.textString())
        val existing = EditorDocument("if (ready) {")
        existing.insertNewlineWithIndent(braceSyntax = CommentSyntaxRegistry.forLanguage("javascript"))
        assertEquals("if (ready) {\n    ", existing.textString())
    }

}