package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.preferences.UserPreferencesManager
import com.ai.assistance.operit.data.preferences.layout.ChatLayoutSettings
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.ui.components.ActionSheetItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorSession
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.NativeCodeEditor
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.ThemeEditorSession
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

@RunWith(AndroidJUnit4::class)
class ThemeStudioSourceInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var editor: NativeCodeEditor
    private fun studio(
        projectKey: String = "source-test-${UUID.randomUUID()}",
        onSaved: (ThemeStudioDraftSaveResult) -> Unit = {},
    ): ThemeStudioState {
        val role = ThemeEditorSession(UserPreferencesManager.getInstance(context), ThemePreferenceValues.defaultVisual().withString("input_style", "classic"), "", ChatLayoutSettings())
        val state = ThemeStudioState(context, role, projectKey, "测试")
        runBlocking { state.load() }
        state.enterWorkspace(StudioWorkspace.Source)
        val sessions = mutableMapOf<String, EditorSession>()
        compose.setContent { MaterialTheme {
            val scope = rememberCoroutineScope()
            StudioSource(state, ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f), sessions,
                onSave = { scope.launch { onSaved(state.saveProjectDraftWithFeedback()) } }, onClose = {},
                onEditor = { if (it != null) editor = it },
                projectOptions = { close -> ActionSheetItem(label = context.getString(R.string.studio_project_info), icon = Icons.Default.Info, onClick = close) })
        } }
        compose.waitUntil(10000) { ::editor.isInitialized }
        return state
    }
    private fun menu() = compose.onNodeWithContentDescription(context.getString(R.string.workspace_editor_edit)).performClick()
    private fun key(code: Int, modifiers: Int = 0) { editor.getChildAt(0).onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, modifiers)) }
    private fun input(): InputConnection = requireNotNull(editor.getChildAt(0).onCreateInputConnection(EditorInfo()))
    private fun startCompletion() {
        compose.runOnIdle {
            val text = "{\"apiVersion\":1,\"surfaces\":{\"composer\":{\"f\"}}}"
            editor.replaceAllText(text)
            editor.revealRange(text.indexOf("\"f\"") + 2, text.indexOf("\"f\"") + 2)
            editor.insertSymbol("i")
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("fillColor").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun startJavaScriptCompletion(state: ThemeStudioState): String {
        compose.runOnIdle { assertTrue(state.selectFile(state.bundle.manifest.entry)) }
        compose.waitForIdle()
        compose.runOnIdle {
            val source = "module.exports = {\n    apiVersion: 1,\n    render(context) {\n        context.a\n        return context.appearance;\n    }\n};"
            editor.replaceAllText(source)
            val cursor = source.indexOf("context.a") + "context.a".length
            editor.revealRange(cursor, cursor)
            input().commitText("p", 1)
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("appearance").fetchSemanticsNodes().isNotEmpty() }
        return state.sourceText
    }

    @Test fun switchingFromExternallyUpdatedThemeJsonKeepsTheScriptAndItsEditorIntact() {
        val state = studio()
        val entry = state.bundle.manifest.entry
        val script = state.bundle.source
        val updated = """{"apiVersion":1,"surfaces":{"composer":{"fillColor":"#123456"}}}"""
        try {
            // 将程序载入造成的文档版本留给编辑器销毁路径处理。
            compose.runOnIdle { state.setSource("theme.json", updated) }
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(updated, editor.getText()) }
            compose.onNodeWithText("theme.json *").performClick()
            compose.onNodeWithText(entry).performClick()
            compose.waitForIdle()

            compose.runOnIdle {
                assertEquals(entry, state.sourceFile)
                assertEquals(script, state.sourceText)
                assertEquals(script, editor.getText())
                assertEquals(script, state.bundle.source)
                assertFalse(state.sourceDirty)
                assertTrue(state.hasChanges)
                assertTrue(state.selectFile("theme.json"))
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(updated, state.sourceText)
                assertEquals(updated, editor.getText())
            }
        } finally {
            state.session.dispose()
        }
    }

    @Test fun diagnosticAppearsAtTheCursorAndInvalidDraftNeverCommitsAppearance() {
        val state = studio()
        val original = state.bundle
        val text = "{\n\"apiVersion\":1,\n\"surfaces\":{\"composer\":{\"strokeWidth\":30}}\n}"
        compose.runOnIdle { editor.replaceAllText(text); editor.revealRange(0, 0) }
        compose.waitUntil(10000) { state.sourceDiagnostic?.path == listOf("surfaces", "composer", "strokeWidth") }
        compose.onNodeWithTag("theme-source-diagnostic").assertDoesNotExist()
        compose.runOnIdle { editor.revealRange(text.indexOf("30"), text.indexOf("30")) }
        compose.waitUntil(10000) { compose.onAllNodes(hasText("0..16", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle {
            assertFalse(state.synchronizeSource())
            assertEquals(text, state.sourceText)
            assertTrue(state.sourceDirty)
            assertEquals(original, state.bundle)
            editor.revealRange(0, 0)
        }
        compose.onAllNodes(hasText("0..16", substring = true)).assertCountEquals(0)
    }

    @Test fun savingImmediatelyAfterAnEditReceivesTheAutomaticSourceCheck() {
        val projectKey = "source-feedback-${UUID.randomUUID()}"
        val results = ConcurrentLinkedQueue<ThemeStudioDraftSaveResult>()
        val state = studio(projectKey) { results.add(it) }
        val original = state.bundle
        try {
            fun saveAndExpect(text: String, expected: ThemeStudioDraftSaveResult) {
                // 同一主线程回合内编辑并按 Ctrl+S，覆盖自动检查的防抖窗口。
                compose.runOnIdle {
                    editor.replaceAllText(text)
                    key(KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON)
                }
                compose.waitUntil(15_000) { results.isNotEmpty() }
                assertEquals(expected, results.remove())
            }
            saveAndExpect("{", ThemeStudioDraftSaveResult.SavedWithSourceIssue)
            saveAndExpect("""{"apiVersion":1,"surfaces":{}}""", ThemeStudioDraftSaveResult.Saved)
            compose.runOnIdle {
                assertSame(original, state.bundle)
                assertTrue(state.sourceDirty)
                assertFalse(state.hasChanges)
            }
        } finally {
            val id = MessageDigest.getInstance("SHA-256").digest(projectKey.toByteArray()).joinToString("") { "%02x".format(it) }
            File(context.filesDir, "theme-studio/draft_$id.zip").delete()
            state.session.dispose()
        }
    }

    @Test fun editingAndUndoingBeforeRecompositionRestoresTheCleanSaveButton() {
        val state = studio()
        val original = state.sourceText
        try {
            compose.onNodeWithContentDescription(context.getString(R.string.studio_save_draft)).assertIsNotEnabled()
            compose.runOnIdle {
                editor.replaceAllText(original + " ")
                assertTrue(state.hasChanges)
                editor.undo()
                assertEquals(original, state.sourceText)
                assertFalse(state.sourceDirty)
                assertFalse(state.hasChanges)
            }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(context.getString(R.string.studio_save_draft)).assertIsNotEnabled()
            compose.runOnIdle { assertEquals(original, editor.getText()) }
        } finally { state.session.dispose() }
    }

    @Test fun typingShowsClickableCompletionsThatCanBeUndoneAndRedone() {
        val state = studio()
        startCompletion()
        val before = state.sourceText
        compose.onNodeWithText("fillColor").performClick()
        compose.runOnIdle { assertTrue(state.sourceText.contains("\"fillColor\": null")); assertTrue(state.sourceDirty) }
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_editor_undo)).performClick()
        compose.runOnIdle { assertEquals(before, state.sourceText) }
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_editor_redo)).performClick()
        compose.runOnIdle { assertTrue(state.sourceText.contains("\"fillColor\": null")) }
    }

    @Test fun keyboardArrowsSelectAndTabAcceptsWhileEscapeLeavesTabForIndentation() {
        val state = studio()
        startCompletion()
        compose.runOnIdle { key(KeyEvent.KEYCODE_DPAD_DOWN); key(KeyEvent.KEYCODE_TAB) }
        compose.runOnIdle { assertTrue(state.sourceText.contains("\"fillGradient\": null")) }
        startCompletion()
        val before = state.sourceText
        compose.runOnIdle { key(KeyEvent.KEYCODE_ESCAPE); key(KeyEvent.KEYCODE_TAB) }
        compose.runOnIdle {
            assertFalse(state.sourceText.contains("fillColor"))
            assertFalse(state.sourceText.contains("fillGradient"))
            assertTrue(state.sourceText.length > before.length)
        }
    }

    @Test fun openingTheEditMenuHidesCandidatesWithoutChangingTheDraft() {
        val state = studio()
        startCompletion()
        val before = state.sourceText
        menu()
        compose.onNodeWithText("fillColor").assertDoesNotExist()
        compose.runOnIdle { assertEquals(before, state.sourceText) }
    }

    @Test fun formatJsonUsesTheSharedMenuAndOneUndoStep() {
        val state = studio()
        val raw = "{\"apiVersion\":1,\"surfaces\":{}}"
        compose.runOnIdle { editor.replaceAllText(raw) }
        menu()
        compose.onNodeWithText(context.getString(R.string.workspace_editor_format_json)).performClick()
        compose.waitUntil(10000) { state.sourceText.contains('\n') }
        compose.onNodeWithContentDescription(context.getString(R.string.workspace_editor_undo)).performClick()
        compose.runOnIdle { assertEquals(raw, state.sourceText) }
    }

    @Test fun capabilitiesAndProjectOptionsLiveInsideTheEditMenu() {
        val state = studio()
        val original = state.sourceText
        menu()
        compose.onNodeWithText(context.getString(R.string.studio_capabilities)).performClick()
        compose.onNodeWithTag("theme-capability-search").performTextInput("strokeWidth")
        compose.onNodeWithTag("theme-capability-results").performScrollToNode(hasText("manifest.appearance.surfaces.*.strokeWidth"))
        compose.onNodeWithText("manifest.appearance.surfaces.*.strokeWidth").assertExists()
        compose.onNodeWithText(context.getString(R.string.studio_source_close)).performClick()
        menu()
        compose.onNodeWithText(context.getString(R.string.studio_project_options)).performClick()
        compose.onNodeWithText(context.getString(R.string.studio_project_info)).assertExists()
        compose.runOnIdle { assertEquals(original, state.sourceText); assertFalse(state.sourceDirty) }
    }

    @Test fun synchronizingAndSwitchingFilesKeepTheSourceBufferAndUndoHistory() {
        val state = studio()
        val raw = "{\"apiVersion\": 1, \"surfaces\": {}}"
        compose.runOnIdle {
            editor.replaceAllText(raw)
            assertTrue(state.synchronizeSource())
            assertEquals(raw, state.sourceText)
            assertTrue(state.selectFile("manifest.json"))
        }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(state.selectFile("theme.json")) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(raw, editor.getText())
            editor.undo()
            assertNotEquals(raw, state.sourceText)
        }
    }

    @Test fun loadingPresetFromSourceReplacesTheVisibleBuffer() {
        val state = studio()
        val raw = "{\"apiVersion\":1,\"surfaces\":{}}"
        compose.runOnIdle {
            editor.replaceAllText(raw)
            assertTrue(runBlocking { state.loadPreset("forest") })
            assertFalse(state.sourceDirty)
            assertNotEquals(raw, state.sourceText)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(state.sourceText, editor.getText())
            assertFalse(state.sourceDirty)
        }
    }

    @Test fun hardwareReturnAndNumpadReturnAcceptTheSelectedCompletionWithoutANewline() {
        val state = studio()
        for (code in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            startCompletion()
            val before = state.sourceText
            compose.runOnIdle {
                key(code)
                assertTrue(state.sourceText.contains("\"fillColor\": null"))
                assertFalse(state.sourceText.contains('\n'))
                editor.undo()
                assertEquals(before, state.sourceText)
            }
        }
    }

    @Test fun imeNewlineAndCrLfAcceptCompletionAsOneUndoableEdit() {
        val state = studio()
        for (newline in listOf("\n", "\r\n")) {
            startCompletion()
            val before = state.sourceText
            compose.runOnIdle {
                assertTrue(input().commitText(newline, 1))
                assertTrue(state.sourceText.contains("\"fillColor\": null"))
                assertFalse(state.sourceText.contains('\n'))
                editor.undo()
                assertEquals(before, state.sourceText)
            }
        }
    }

    @Test fun imeDoneAcceptsCompletionAndEscapeRestoresNormalNewlines() {
        val state = studio()
        startCompletion()
        compose.runOnIdle {
            assertTrue(input().performEditorAction(EditorInfo.IME_ACTION_DONE))
            assertTrue(state.sourceText.contains("\"fillColor\": null"))
            assertFalse(state.sourceText.contains('\n'))
        }
        startCompletion()
        compose.runOnIdle {
            key(KeyEvent.KEYCODE_ESCAPE)
            input().commitText("\n", 1)
            assertTrue(state.sourceText.contains('\n'))
            assertFalse(state.sourceText.contains("fillColor"))
        }
    }

    @Test fun shiftReturnAndMultilinePasteKeepTheirEditingMeaning() {
        val state = studio()
        startCompletion()
        compose.runOnIdle {
            key(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON)
            assertTrue(state.sourceText.contains('\n'))
            assertFalse(state.sourceText.contains("fillColor"))
        }
        startCompletion()
        compose.runOnIdle {
            input().commitText("alpha\nbeta", 1)
            assertTrue(state.sourceText.contains("alpha\nbeta"))
            assertFalse(state.sourceText.contains("fillColor"))
        }
    }

    @Test fun composingChineseDoesNotAcceptAnEditorCompletion() {
        val state = studio()
        startCompletion()
        compose.runOnIdle {
            val connection = input()
            connection.setComposingText("中", 1)
            assertFalse(connection.performEditorAction(EditorInfo.IME_ACTION_DONE))
            assertTrue(state.sourceText.contains("中"))
            val composingText = state.sourceText
            key(KeyEvent.KEYCODE_ENTER)
            assertEquals(composingText, state.sourceText)
            assertFalse(state.sourceText.contains("fillColor"))
            connection.finishComposingText()
        }
    }

    @Test fun preImeMainAndNumpadEnterAcceptJavaScriptCompletionAndConsumeTheWholeKey() {
        val state = studio()
        for (code in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            val before = startJavaScriptCompletion(state)
            compose.runOnIdle {
                assertTrue(editor.dispatchKeyEventPreIme(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0)))
                val accepted = state.sourceText
                assertEquals(before.replace("context.ap\n", "context.appearance\n"), accepted)
                assertTrue(editor.dispatchKeyEventPreIme(KeyEvent(0, 1, KeyEvent.ACTION_DOWN, code, 1)))
                assertTrue(editor.dispatchKeyEventPreIme(KeyEvent(0, 2, KeyEvent.ACTION_UP, code, 0)))
                assertEquals(accepted, state.sourceText)
                editor.undo()
                assertEquals(before, state.sourceText)
            }
        }
    }

    @Test fun redundantFinishCompositionThenImeNewlinePreservesJavaScriptCandidate() {
        val state = studio()
        for (newline in listOf("\n", "\r\n")) {
            val before = startJavaScriptCompletion(state)
            compose.runOnIdle {
                val connection = input()
                connection.finishComposingText()
                connection.finishComposingText()
                assertTrue(connection.commitText(newline, 1))
                assertEquals(before.replace("context.ap\n", "context.appearance\n"), state.sourceText)
                editor.undo()
                assertEquals(before, state.sourceText)
            }
        }
    }

    @Test fun redundantFinishCompositionThenImeDoneOrKeyEventAcceptsJavaScriptCandidate() {
        val state = studio()
        for (action in listOf(EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_DONE)) {
            val before = startJavaScriptCompletion(state)
            compose.runOnIdle {
                val connection = input()
                connection.finishComposingText()
                assertTrue(connection.performEditorAction(action))
                assertEquals(before.replace("context.ap\n", "context.appearance\n"), state.sourceText)
            }
        }
        for (code in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            val before = startJavaScriptCompletion(state)
            compose.runOnIdle {
                val connection = input()
                connection.finishComposingText()
                assertTrue(connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
                assertTrue(connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)))
                assertEquals(before.replace("context.ap\n", "context.appearance\n"), state.sourceText)
            }
        }
    }

    @Test fun redundantFinishCompositionKeepsTheSelectedJsonCandidate() {
        val state = studio()
        startCompletion()
        compose.runOnIdle {
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            val connection = input()
            connection.finishComposingText()
            assertTrue(connection.commitText("\n", 1))
            assertTrue(state.sourceText.contains("\"fillGradient\": null"))
            assertFalse(state.sourceText.contains("\"fillColor\": null"))
            assertFalse(state.sourceText.contains('\n'))
        }
    }

    @Test fun composingNewlineUsesTheSelectedCompletionWithoutCreatingAComposingRegion() {
        val state = studio()
        val before = startJavaScriptCompletion(state)
        compose.runOnIdle {
            val connection = input()
            connection.finishComposingText()
            assertTrue(connection.setComposingText("\n", 1))
            assertEquals(before.replace("context.ap\n", "context.appearance\n"), state.sourceText)
            assertFalse(editor.hasComposingText())
            editor.undo()
            assertEquals(before, state.sourceText)
        }
    }

    @Test fun preImeShiftEnterAndChineseCompositionDoNotAcceptEditorCandidates() {
        val state = studio()
        val before = startJavaScriptCompletion(state)
        compose.runOnIdle {
            val event = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0, KeyEvent.META_SHIFT_ON)
            assertFalse(editor.dispatchKeyEventPreIme(event))
            assertEquals(before, state.sourceText)
            assertTrue(editor.dispatchKeyEvent(event))
            assertTrue(state.sourceText.length > before.length)
            assertFalse(state.sourceText.contains("context.appearance\n"))
        }
        startJavaScriptCompletion(state)
        compose.runOnIdle {
            val connection = input()
            connection.setComposingText("中", 1)
            val composing = state.sourceText
            assertFalse(editor.dispatchKeyEventPreIme(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
            assertEquals(composing, state.sourceText)
            assertFalse(connection.performEditorAction(EditorInfo.IME_ACTION_DONE))
            assertEquals(composing, state.sourceText)
        }
    }

}
