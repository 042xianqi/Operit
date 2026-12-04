package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.ui.features.conversation.workspace.hub.WorkspaceHubOverlay
import com.ai.assistance.operit.ui.main.components.LocalIsCurrentScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorPopupLifecycleTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var editor: NativeCodeEditor
    private lateinit var session: EditorSession
    private lateinit var overlayVisible: MutableState<Boolean>
    private lateinit var currentScreen: MutableState<Boolean>
    private lateinit var activeOwner: MutableState<EditorOwner>
    private val copyLabel get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(android.R.string.copy)

    private class EditorOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test fun closingAKeptAliveOverlayImmediatelyRemovesItsMenuBeforeTheSlideEnds() {
        show()
        openMenu()
        val retained = editor
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { overlayVisible.value = false }
        compose.mainClock.advanceTimeByFrame()
        assertMenuGone()
        compose.runOnIdle {
            assertSame(retained, editor)
            assertEquals("kept text", editor.getText())
            assertEquals(0, session.document.selectionStart)
            assertEquals(9, session.document.selectionEnd)
            // 隐藏期间的晚到事件不能重新打开独立 Popup。
            editor.performEditorAction(EditorAction.SELECT_ALL)
        }
        assertMenuGone()
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { overlayVisible.value = true }
        assertMenuGone()
        compose.runOnIdle { assertSame(retained, editor) }
    }

    @Test fun switchingAwayFromTheCurrentScreenClearsTheMenuAndDoesNotResurrectIt() {
        show()
        openMenu()
        compose.runOnIdle { currentScreen.value = false }
        assertMenuGone()
        compose.runOnIdle { currentScreen.value = true }
        assertMenuGone()
        compose.runOnIdle {
            assertTrue(session.document.hasSelection())
            assertEquals("kept text", editor.getText())
        }
    }

    @Test fun stoppingAndResumingTheHostPreservesSelectionWithoutReopeningTheMenu() {
        show()
        openMenu()
        compose.runOnIdle { activeOwner.value.registry.currentState = Lifecycle.State.CREATED }
        assertMenuGone()
        compose.runOnIdle { activeOwner.value.registry.currentState = Lifecycle.State.RESUMED }
        assertMenuGone()
        compose.runOnIdle {
            assertTrue(session.document.hasSelection())
            assertFalse((editor.getChildAt(0) as CanvasCodeEditorView).hasFocus())
            assertEquals("kept text", editor.getText())
        }
    }

    @Test fun replacingTheLifecycleOwnerUnregistersTheOldOwnersObserver() {
        show()
        val previous = activeOwner.value
        lateinit var replacement: EditorOwner
        compose.runOnIdle {
            replacement = EditorOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
            activeOwner.value = replacement
        }
        openMenu()
        compose.runOnIdle { previous.registry.currentState = Lifecycle.State.CREATED }
        compose.onNodeWithContentDescription(copyLabel).assertIsDisplayed()
        compose.runOnIdle { replacement.registry.currentState = Lifecycle.State.CREATED }
        assertMenuGone()
    }

    private fun show() {
        session = EditorSession("kept text")
        overlayVisible = mutableStateOf(true)
        currentScreen = mutableStateOf(true)
        compose.runOnUiThread {
            activeOwner = mutableStateOf(EditorOwner().apply { registry.currentState = Lifecycle.State.RESUMED })
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalIsCurrentScreen provides currentScreen.value, LocalLifecycleOwner provides activeOwner.value) {
                    WorkspaceHubOverlay(overlayVisible.value) { active ->
                        CodeEditor("kept text", "text", "kept.txt", "kept.txt", session = session,
                            isActive = active, onDocumentChange = {}, editorRef = { if (it != null) editor = it })
                    }
                }
            }
        }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.waitForIdle()
        compose.runOnIdle { editor.revealRange(0, 0) }
        compose.waitUntil(10_000) { compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            canvas.hasFocus() && canvas.hasWindowFocus() && canvas.holder.surface.isValid
        } }
    }

    private fun openMenu() {
        compose.runOnIdle { editor.performEditorAction(EditorAction.SELECT_ALL) }
        compose.onNodeWithContentDescription(copyLabel).assertIsDisplayed()
    }

    private fun assertMenuGone() {
        compose.onAllNodesWithContentDescription(copyLabel).assertCountEquals(0)
    }
}
