package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.CanvasCodeEditorView
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.CodeEditor
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorSession
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.NativeCodeEditor
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItem
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.JavaScriptCompletionProvider
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeStudioCompletionEditingTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var editor: NativeCodeEditor
    private lateinit var inputConnection: InputConnection
    private lateinit var session: EditorSession
    private lateinit var useTheme: MutableState<Boolean>
    private val provider = ThemeStudioCompletionProvider("main.js", emptyMap())
    private val canvas get() = editor.getChildAt(0) as CanvasCodeEditorView

    @Test fun placingCaretInsideConstDoesNotOfferTheSameWordOrUnrelatedCaseKeyword() {
        val source = "const count = 1;"
        show(source)
        compose.runOnIdle { assertTrue(input().setSelection(1, 1)) }
        awaitCompletion()
        compose.runOnIdle {
            val candidates = items()
            assertFalse(candidates.any { it.label == "const" })
            assertFalse(candidates.any { it.label == "case" })
            assertTrue(candidates.isEmpty())
            assertTrue(provider.getCompletionItems(source, 1).isEmpty())
            assertEquals(source, editor.getText())
            assertFalse(session.status.canUndo)
        }
        compose.onNodeWithText("const").assertDoesNotExist()
        compose.onNodeWithText("case").assertDoesNotExist()
    }

    @Test fun typingRetBeforeUrnKeepsTheCompleteReturnTokenAndDoesNotOfferADuplicate() {
        show("urn value;")
        compose.runOnIdle {
            assertTrue(input().commitText("ret", 1))
            assertEquals("return value;", editor.getText())
            assertEquals(3, session.status.selectionEnd)
        }
        awaitCompletion()
        compose.runOnIdle {
            assertFalse(items().any { it.label == "return" })
            assertTrue(provider.getCompletionItems(editor.getText(), 3).isEmpty())
            assertEquals("return value;", editor.getText())
            editor.undo()
            assertEquals("urn value;", editor.getText())
            assertFalse(session.status.canUndo)
        }
        compose.onNodeWithText("return").assertDoesNotExist()
    }

    @Test fun acceptingConstInsideConsReplacesTheEntireTokenIncludingItsSuffix() {
        show("cs value;")
        compose.runOnIdle {
            assertTrue(input().setSelection(1, 1))
            assertTrue(input().commitText("on", 1))
            assertEquals("cons value;", editor.getText())
            assertEquals(3, session.status.selectionEnd)
        }
        awaitCompletion()
        compose.runOnIdle {
            val candidate = items().single { it.label == "const" }
            val edit = requireNotNull(candidate.edit)
            assertEquals("cons value;", edit.source)
            assertEquals(0, edit.start)
            assertEquals(4, edit.end)
            assertEquals(5, edit.selectionStart)
            assertEquals(5, edit.selectionEnd)
        }
        compose.onNodeWithText("const").performClick()
        compose.runOnIdle {
            assertEquals("const value;", editor.getText())
            assertEquals(5, session.status.selectionStart)
            assertEquals(5, session.status.selectionEnd)
            editor.undo()
            assertEquals("cons value;", editor.getText())
            assertEquals(3, session.status.selectionEnd)
            editor.redo()
            assertEquals("const value;", editor.getText())
        }
    }

    @Test fun typingConAndRetInAnEmptyPositionShowsRealCandidatesAcceptedInOneUndoStep() {
        show("")
        for ((prefix, replacement) in listOf("con" to "const", "ret" to "return")) {
            compose.runOnIdle {
                if (editor.getText().isNotEmpty()) editor.replaceAllText("")
                editor.revealRange(0, 0)
                for (letter in prefix) assertTrue(input().commitText(letter.toString(), 1))
                assertEquals(prefix, editor.getText())
            }
            awaitCompletion()
            compose.runOnIdle {
                val candidate = items().single { it.label == replacement }
                val edit = requireNotNull(candidate.edit)
                assertEquals(prefix, edit.source)
                assertEquals(0, edit.start)
                assertEquals(prefix.length, edit.end)
                assertEquals(replacement.length, edit.selectionEnd)
            }
            compose.onNodeWithText(replacement).performClick()
            compose.runOnIdle {
                assertEquals(replacement, editor.getText())
                assertEquals(replacement.length, session.status.selectionEnd)
                editor.undo()
                assertEquals(prefix, editor.getText())
                assertEquals(prefix.length, session.status.selectionEnd)
                editor.redo()
                assertEquals(replacement, editor.getText())
            }
        }
    }

    @Test fun candidateFromAnOlderDocumentRevisionCannotBeAppliedToNewInput() {
        show("")
        compose.runOnIdle { assertTrue(input().commitText("con", 1)) }
        awaitCompletion()
        val stale = compose.runOnIdle { items().single { it.label == "const" } }
        compose.runOnIdle {
            assertTrue(input().commitText("x", 1))
            val version = session.document.version
            assertFalse(requireNotNull(stale.edit).matches(editor.getText()))
            assertFalse(canvas.applyCompletion(stale))
            assertEquals("conx", editor.getText())
            assertEquals(version, session.document.version)
            assertEquals(4, session.status.selectionEnd)
            editor.undo()
            assertEquals("con", editor.getText())
        }
    }

    @Test fun ordinaryWorkspaceKeepsItsSharedProviderUntilThemeCompletionIsExplicitlyAttached() {
        show("", theme = false)
        compose.runOnIdle { assertTrue(input().commitText("context.app", 1)) }
        awaitCompletion()
        compose.runOnIdle {
            assertNull(field("customCompletionProvider"))
            assertTrue(field("completionProvider") is JavaScriptCompletionProvider)
            assertFalse(items().any { it.label == "appearance" })
            assertEquals("context.app", editor.getText())
            useTheme.value = true
        }
        compose.waitUntil(10_000) { compose.runOnIdle { field("customCompletionProvider") === provider } }
        awaitCompletion()
        compose.runOnIdle {
            assertTrue(items().any { it.label == "appearance" && it.edit != null })
            assertEquals("context.app", editor.getText())
            useTheme.value = false
        }
        compose.waitUntil(10_000) { compose.runOnIdle { field("customCompletionProvider") == null } }
        awaitCompletion()
        compose.runOnIdle {
            assertTrue(field("completionProvider") is JavaScriptCompletionProvider)
            assertFalse(items().any { it.label == "appearance" })
            assertEquals("context.app", editor.getText())
        }
    }

    @Test fun shiftArrowExtendsTheTextSelectionInsteadOfCyclingCompletionCandidates() {
        show("con\nnext")
        compose.runOnIdle { assertTrue(input().setSelection(3, 3)) }
        awaitCompletion()
        compose.runOnIdle {
            assertTrue(items().any { it.label == "const" })
            val event = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0, KeyEvent.META_SHIFT_ON)
            assertTrue(input().sendKeyEvent(event))
            assertEquals(3, session.status.selectionStart)
            assertEquals(7, session.status.selectionEnd)
            assertTrue(items().isEmpty())
            assertEquals("con\nnext", editor.getText())
            assertFalse(session.status.canUndo)
        }
    }

    private fun show(source: String, theme: Boolean = true) {
        session = EditorSession(source)
        useTheme = mutableStateOf(theme)
        compose.setContent { MaterialTheme {
            CodeEditor(source, "javascript", "completion-main.js", "main.js", session = session,
                modifier = Modifier.fillMaxSize(), enableCompletion = true, onDocumentChange = {},
                completionProvider = if (useTheme.value) provider else null,
                editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.runOnIdle { editor.revealRange(0, 0) }
        compose.waitUntil(10_000) { compose.runOnIdle { canvas.hasFocus() && canvas.hasWindowFocus() } }
        compose.runOnIdle {
            inputConnection = requireNotNull(canvas.onCreateInputConnection(EditorInfo()))
            editor.revealRange(0, 0)
        }
    }

    private fun awaitCompletion() {
        compose.waitUntil(10_000) { compose.runOnIdle {
            val request = Triple(session.document.snapshot().owner, session.document.version, session.status.selectionEnd)
            field("completionRequest") == request && (field("completionJob") as Job?)?.isCompleted == true
        } }
    }

    private fun input(): InputConnection = inputConnection
    @Suppress("UNCHECKED_CAST")
    private fun items(): List<CompletionItem> = field("completionItems") as List<CompletionItem>
    private fun field(name: String): Any? = CanvasCodeEditorView::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(canvas)
}
