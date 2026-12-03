package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorProductivityMenuTest {
    @get:Rule val compose = createComposeRule()
    private val editor = mutableStateOf<NativeCodeEditor?>(null)
    private lateinit var session: EditorSession
    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test fun phoneMenuCanMoveLinesAndTrimWhitespaceWithSeparateUndoSteps() {
        show()
        compose.runOnIdle { editor.value!!.goToLine(2) }
        openMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_move_lines_up)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("last  \nfirst", editor.value!!.getText()) }
        openMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_trim_trailing_whitespace)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("last\nfirst", editor.value!!.getText())
            editor.value!!.undo()
            assertEquals("last  \nfirst", editor.value!!.getText())
            editor.value!!.undo()
            assertEquals("first\nlast  ", editor.value!!.getText())
            assertFalse(session.status.canUndo)
        }
    }

    @Test fun readOnlyMenuDisablesAllThreeNewWritingActions() {
        show(readOnly = true)
        openMenu()
        for (id in listOf(R.string.workspace_editor_move_lines_up, R.string.workspace_editor_move_lines_down,
            R.string.workspace_editor_trim_trailing_whitespace)) {
            compose.onNodeWithText(label(id)).assertIsNotEnabled()
        }
    }

    @Test fun movingAboveTheFirstLineIsDisabledWhileMovingDownRemainsAvailable() {
        show()
        openMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_move_lines_up)).assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.workspace_editor_move_lines_down)).assertIsEnabled()
    }

    private fun openMenu() {
        compose.onNodeWithContentDescription(label(R.string.workspace_editor_edit)).performClick()
    }

    private fun show(readOnly: Boolean = false) {
        session = EditorSession("first\nlast  ").apply { this.readOnly = readOnly }
        compose.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    EditorToolbar(session = session, editor = editor.value, settings = EditorSettings(), change = {},
                        canSave = false, saving = false, onSave = {}, onFind = {}, onSaveAs = {}, onReload = {},
                        onClose = {}, onSettings = {}, path = "sample.txt", environment = "android")
                    CodeEditor("first\nlast  ", "text", "sample.txt", "sample.txt", session = session,
                        readOnly = session.readOnly, modifier = Modifier.weight(1f), onDocumentChange = {},
                        editorRef = { editor.value = it })
                }
            }
        }
        compose.waitUntil(10_000) { editor.value != null }
        compose.waitForIdle()
    }
}
