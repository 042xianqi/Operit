package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorBracketTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var editor: NativeCodeEditor

    private fun show(source: String, language: String = "text"): EditorSession {
        val session = EditorSession(source)
        compose.setContent { MaterialTheme {
            CodeEditor(source, language, "brackets/unknown.data", if (language == "json") "sample.json" else "unknown.data", session = session,
                modifier = Modifier.fillMaxSize(), onDocumentChange = {}, editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.runOnIdle { editor.revealRange(0, 0) }
        return session
    }

    @Test fun plainTextSupportsMatchingAndTheKeyboardShortcutWithoutChangingTheDocument() {
        val source = "(😀" + "word ".repeat(100) + ")"
        val session = show(source)
        compose.waitUntil(10_000) { session.status.matchingBracket == source.lastIndex }
        compose.runOnIdle {
            editor.getChildAt(0).onKeyDown(KeyEvent.KEYCODE_BACKSLASH,
                KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACKSLASH, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON))
            assertEquals(source.lastIndex, session.status.selectionEnd)
            assertEquals(source, editor.getText())
            assertFalse(session.status.canUndo)
        }
        compose.waitUntil(10_000) { session.status.matchingBracket == 0 }
        compose.runOnIdle {
            assertTrue(editor.jumpToMatchingBracket())
            assertEquals(0, session.status.selectionEnd)
        }
    }

    @Test fun jsonStringDelimitersDoNotBecomeStructuralPartners() {
        val source = """{"text": "} ] (", "items": []}"""
        val session = show(source, "json")
        compose.waitUntil(10_000) { session.status.matchingBracket == source.lastIndex }
        compose.runOnIdle {
            assertTrue(editor.jumpToMatchingBracket())
            assertEquals(source.lastIndex, session.status.selectionEnd)
            editor.revealRange(source.indexOf("} ] ("), source.indexOf("} ] ("))
            assertNull(session.status.matchingBracket)
            assertFalse(editor.jumpToMatchingBracket())
        }
    }

    @Test fun backspaceInTheViewReusesTheCloserForKeyboardAndImeDeletes() {
        val prefix = "if (ready) {\n    "
        val suffix = "\n// }\n"
        val source = prefix + suffix
        val session = show(source, "javascript")
        compose.runOnIdle {
            val view = editor.getChildAt(0)
            val input = requireNotNull(view.onCreateInputConnection(EditorInfo()))
            val deletes: List<() -> Boolean> = listOf(
                { view.onKeyDown(KeyEvent.KEYCODE_DEL, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)) },
                { input.deleteSurroundingText(1, 0) },
                { input.deleteSurroundingTextInCodePoints(1, 0) },
            )
            for (delete in deletes) {
                editor.replaceAllText(source)
                editor.revealRange(prefix.length, prefix.length)
                assertTrue(input.commitText("{", 1))
                assertEquals("$prefix{}$suffix", editor.getText())
                assertEquals(prefix.length + 1, session.document.selectionEnd)
                assertTrue(delete())
                assertEquals("$prefix}$suffix", editor.getText())
                assertEquals(prefix.length, session.document.selectionEnd)
            }
        }
    }

    @Test fun selectionsAndComposingTextInvalidateTheOldBracketResultImmediately() {
        val session = show("(value)")
        compose.waitUntil(10_000) { session.status.matchingBracket == 6 }
        compose.runOnIdle {
            editor.revealRange(0, 7)
            assertNull(session.status.matchingBracket)
            assertFalse(editor.jumpToMatchingBracket())
            editor.revealRange(0, 0)
        }
        compose.waitUntil(10_000) { session.status.matchingBracket == 6 }
        compose.runOnIdle {
            editor.revealRange(1, 1)
            val connection = requireNotNull(editor.getChildAt(0).onCreateInputConnection(EditorInfo()))
            connection.setComposingText("中", 1)
            assertTrue(session.status.composing)
            assertNull(session.status.matchingBracket)
            assertFalse(editor.jumpToMatchingBracket())
            connection.finishComposingText()
            editor.revealRange(0, 0)
        }
        compose.waitUntil(10_000) { session.status.matchingBracket == 7 }
        compose.runOnIdle {
            editor.replaceAllText("([)]")
            assertNull(session.status.matchingBracket)
            assertFalse(editor.jumpToMatchingBracket())
        }
    }

    @Test fun switchingSessionsAndReadOnlyNavigationNeverReuseAnotherDocumentsPair() {
        val firstText = "(" + "x".repeat(20_000) + ")"
        val first = EditorSession(firstText)
        val second = EditorSession("[]")
        val active = mutableStateOf(first)
        compose.setContent { MaterialTheme {
            val session = active.value
            CodeEditor("", "text", if (session === first) "first" else "second", "unknown.data",
                session = session, readOnly = session.readOnly, onDocumentChange = {},
                modifier = Modifier.fillMaxSize(), editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized && first.status.matchingBracket == firstText.lastIndex }
        compose.runOnIdle { second.readOnly = true; active.value = second }
        compose.waitUntil(10_000) { second.status.matchingBracket == 1 }
        compose.runOnIdle {
            assertEquals("[]", editor.getText())
            assertTrue(editor.jumpToMatchingBracket())
            assertEquals(1, second.status.selectionEnd)
            assertFalse(second.status.canUndo)
            assertEquals(firstText, first.document.textString())
        }
    }

    @Test fun changingLexicalRulesAndReleasingTheViewClearTheOldPartner() {
        val source = """{"text": "}"}"""
        val session = EditorSession(source)
        val json = mutableStateOf(true)
        compose.setContent { MaterialTheme {
            CodeEditor(source, if (json.value) "json" else "text", "lexical",
                if (json.value) "sample.json" else "unknown.data", session = session,
                modifier = Modifier.fillMaxSize(), onDocumentChange = {},
                editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized && session.status.matchingBracket == source.lastIndex }
        compose.runOnIdle { json.value = false }
        compose.waitUntil(10_000) { session.status.matchingBracket == source.indexOf('}') }
        compose.runOnIdle {
            editor.release()
            assertNull(session.status.matchingBracket)
            assertFalse(editor.jumpToMatchingBracket())
        }
    }

}