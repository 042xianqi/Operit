package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.os.SystemClock
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorFoldingTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var editor: NativeCodeEditor
    private lateinit var active: MutableState<EditorSession>
    private var documentChanges = 0

    @Test fun editMenuFoldsReadOnlyBlocksAndExpandsAllWithoutEditingTheDocument() {
        val source = "$SOURCE\n{\nother\n}\nEND"
        val session = show(source, readOnly = true)
        val revision = compose.runOnIdle { session.document.version }
        openEditMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_expand_all_folds)).assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.workspace_editor_toggle_fold)).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(listOf(0, 3, 4, 5, 6, 7, 8), visibleLines())
            assertNavigationOnly(session, source, revision)
            val secondBlock = source.indexOf('{', 1)
            editor.revealRange(secondBlock, secondBlock)
        }
        awaitFold(session)
        openEditMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_toggle_fold)).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(2, session.status.collapsedFoldCount)
            assertEquals(listOf(0, 3, 4, 5, 7, 8), visibleLines())
            assertNavigationOnly(session, source, revision)
        }
        openEditMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_expand_all_folds)).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals((0..8).toList(), visibleLines())
            assertNavigationOnly(session, source, revision)
        }
        openEditMenu()
        compose.onNodeWithText(label(R.string.workspace_editor_expand_all_folds)).assertIsNotEnabled()
    }

    @Test fun revealingAHiddenUnicodeRangeExpandsBeforeSelectingItsOriginalOffsets() {
        val session = show()
        val revision = compose.runOnIdle { session.document.version }
        fold(session)
        compose.runOnIdle {
            val start = SOURCE.indexOf("中😀")
            val end = start + "中😀".length
            editor.revealRange(start, end)
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals(start, session.status.selectionStart)
            assertEquals(end, session.status.selectionEnd)
            assertEquals(1, visualLayout().rows[visualLayout().rowForOffset(start)].logicalLine)
            assertEquals((0..4).toList(), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    @Test fun searchNavigationAndOneBasedLineLinksExpandHiddenLines() {
        val session = show()
        val revision = compose.runOnIdle { session.document.version }
        fold(session)
        compose.runOnIdle {
            val start = SOURCE.indexOf("hidden")
            editor.setSearchMatches(listOf(start until start + "hidden".length), 0)
            editor.revealActiveSearchMatch()
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals(start, session.status.selectionEnd)
            assertEquals(1, visualLayout().rows[visualLayout().rowForOffset(start)].logicalLine)
            assertNavigationOnly(session, SOURCE, revision)
        }
        fold(session)
        compose.runOnIdle {
            editor.goToLine(3)
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals(session.document.getLineStart(2), session.status.selectionEnd)
            assertEquals(2, visualLayout().rows[visualLayout().rowForOffset(session.status.selectionEnd)].logicalLine)
            assertEquals((0..4).toList(), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    @Test fun editingInvalidatesCollapsedRangesImmediatelyAndUndoRestoresOnlySource() {
        val session = show()
        val revision = compose.runOnIdle { session.document.version }
        fold(session)
        compose.runOnIdle {
            val connection = requireNotNull(editor.getChildAt(0).onCreateInputConnection(EditorInfo()))
            assertTrue(connection.commitText("prefix", 1))
            assertEquals("prefix$SOURCE", editor.getText())
            assertTrue(session.document.version > revision)
            assertTrue(session.status.canUndo)
            assertFalse(session.status.canToggleFold)
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals((0..4).toList(), visibleLines())
            assertTrue(documentChanges > 0)
            editor.undo()
            assertEquals(SOURCE, editor.getText())
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals((0..4).toList(), visibleLines())
            assertFalse(session.status.canUndo)
            assertTrue(session.status.canRedo)
        }
        awaitFold(session)
        compose.runOnIdle {
            val restoredRevision = session.document.version
            val changes = documentChanges
            assertTrue(editor.toggleCurrentFold())
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(SOURCE, editor.getText())
            assertEquals(restoredRevision, session.document.version)
            assertEquals(changes, documentChanges)
            assertFalse(session.status.canUndo)
            assertTrue(session.status.canRedo)
        }
    }

    @Test fun switchingSessionsDoesNotCarryCollapsedRowsOrAStaleFoldAction() {
        val first = show()
        val revision = compose.runOnIdle { first.document.version }
        fold(first)
        val second = EditorSession("plain\nsecond")
        compose.runOnIdle { active.value = second }
        compose.waitUntil(10_000) { editor.getText() == "plain\nsecond" && second.status.lines == 2 }
        compose.runOnIdle {
            assertEquals(0, second.status.collapsedFoldCount)
            assertFalse(second.status.canToggleFold)
            assertFalse(editor.toggleCurrentFold())
            assertEquals(listOf(0, 1), visibleLines())
            assertEquals(0, second.document.version)
            assertFalse(second.status.canUndo)
            active.value = first
        }
        compose.waitUntil(10_000) { editor.getText() == SOURCE && first.status.collapsedFoldCount == 0 }
        awaitFold(first)
        compose.runOnIdle {
            assertEquals((0..4).toList(), visibleLines())
            assertNavigationOnly(first, SOURCE, revision)
            assertTrue(editor.toggleCurrentFold())
            assertEquals(listOf(0, 3, 4), visibleLines())
            assertEquals(1, first.status.collapsedFoldCount)
            assertEquals("plain\nsecond", second.document.textString())
        }
    }

    @Test fun foldControlsAndPlainLinesShareOneFortyDpGutter() {
        val session = show()
        val revision = compose.runOnIdle { session.document.version }
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            canvas.setEditorSettings(EditorSettings())
            editor.revealRange(0, 0)
            val textLeft = canvas.getCursorScreenPosition().x.toFloat()
            assertEquals(40f * canvas.resources.displayMetrics.density, textLeft, 1f)
            val plainStart = SOURCE.indexOf("TAIL")
            editor.revealRange(plainStart, plainStart)
            assertEquals(textLeft, canvas.getCursorScreenPosition().x.toFloat(), 1f)
            editor.revealRange(0, 0)
            assertTrue(editor.toggleCurrentFold())
            assertEquals(textLeft, canvas.getCursorScreenPosition().x.toFloat(), 1f)
            assertEquals(listOf(0, 3, 4), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    @Test fun theLineNumberSideOfTheSharedGutterCanToggleTheBlock() {
        val session = show(readOnly = true)
        val revision = compose.runOnIdle { session.document.version }
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            canvas.setEditorSettings(EditorSettings())
            val cursor = canvas.getCursorScreenPosition()
            val density = canvas.resources.displayMetrics.density
            // 点击侧栏右沿，证明触区没有缩成箭头图案的宽度。
            tap(canvas, cursor.x - density, cursor.y - canvas.getCursorLineHeight() / 2f)
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(listOf(0, 3, 4), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    @Test fun tapsInsideTheTextDoNotToggleNearbyFoldControls() {
        val session = show(readOnly = true)
        val revision = compose.runOnIdle { session.document.version }
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            canvas.setEditorSettings(EditorSettings())
            val cursor = canvas.getCursorScreenPosition()
            val density = canvas.resources.displayMetrics.density
            tap(canvas, cursor.x + density, cursor.y - canvas.getCursorLineHeight() / 2f)
            assertEquals(0, session.status.collapsedFoldCount)
            assertEquals((0..4).toList(), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    @Test fun fourDigitLineNumbersAndLargeTextKeepTheLeftArrowTappable() {
        val source = SOURCE + "\n" + List(1000) { "plain" }.joinToString("\n")
        val session = show(source, readOnly = true)
        val revision = compose.runOnIdle { session.document.version }
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            canvas.setEditorSettings(EditorSettings(fontSize = 40f, wordWrap = false))
            editor.revealRange(0, 0)
            val cursor = canvas.getCursorScreenPosition()
            val density = canvas.resources.displayMetrics.density
            assertTrue(cursor.x > 40f * density)
            tap(canvas, density * 6f, cursor.y - canvas.getCursorLineHeight() / 2f)
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(0, visualLayout().rows.first().logicalLine)
            assertEquals(3, visualLayout().rows[1].logicalLine)
            assertNavigationOnly(session, source, revision)
        }
    }

    @Test fun theSharedFortyDpGutterRemainsTappableWithLineNumbersHidden() {
        val session = show(showLineNumbers = false)
        val revision = compose.runOnIdle { session.document.version }
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            val layout = visualLayout()
            val row = layout.rowForOffset(session.status.selectionEnd)
            assertEquals(0, layout.rows[row].logicalLine)
            // 在共享侧栏的右侧点击；纵坐标取实际光标行底部和实际行高。
            val stripWidth = 40f * canvas.resources.displayMetrics.density
            val x = stripWidth - canvas.resources.displayMetrics.density
            val y = canvas.getCursorScreenPosition().y - canvas.getCursorLineHeight() / 2f
            assertTrue(canvas.getCursorScreenPosition().x >= stripWidth)
            tap(canvas, x, y)
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(listOf(0, 3, 4), visibleLines())
            assertNavigationOnly(session, SOURCE, revision)
        }
    }

    private fun tap(canvas: CanvasCodeEditorView, x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        for ((action, eventTime) in listOf(MotionEvent.ACTION_DOWN to time, MotionEvent.ACTION_UP to time + 20L)) {
            val event = MotionEvent.obtain(time, eventTime, action, x, y, 0)
            try { assertTrue(canvas.onTouchEvent(event)) } finally { event.recycle() }
        }
    }

    private fun show(source: String = SOURCE, readOnly: Boolean = false, showLineNumbers: Boolean = true): EditorSession {
        val first = EditorSession(source).apply { this.readOnly = readOnly }
        active = mutableStateOf(first)
        val native: MutableState<NativeCodeEditor?> = mutableStateOf(null)
        compose.setContent {
            MaterialTheme {
                val session = active.value
                Column(Modifier.fillMaxSize()) {
                    EditorToolbar(session = session, editor = native.value, settings = EditorSettings(),
                        change = {}, canSave = false, saving = false, onSave = {}, onFind = {}, onSaveAs = {},
                        onReload = {}, onClose = {}, onSettings = {}, path = "unknown.data", environment = "android", fileActions = false)
                    CodeEditor("", "text", if (session === first) "folds/first" else "folds/second", "unknown.data",
                        session = session, readOnly = session.readOnly, showLineNumbers = showLineNumbers,
                        modifier = Modifier.weight(1f), onDocumentChange = { documentChanges++ },
                        editorRef = { view -> native.value = view; if (view != null) editor = view })
                }
            }
        }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.runOnIdle { editor.revealRange(0, 0) }
        awaitFold(first)
        compose.runOnIdle { documentChanges = 0 }
        return first
    }

    private fun fold(session: EditorSession) {
        compose.runOnIdle { editor.revealRange(0, 0) }
        awaitFold(session)
        compose.runOnIdle {
            assertTrue(editor.toggleCurrentFold())
            assertEquals(1, session.status.collapsedFoldCount)
            assertEquals(listOf(0, 3, 4), visibleLines())
        }
    }

    private fun awaitFold(session: EditorSession) {
        // 折叠扫描异步完成，状态可用后才操作，避免把调度速度当成正确性。
        compose.waitUntil(10_000) { session.status.canToggleFold }
    }

    private fun assertNavigationOnly(session: EditorSession, source: String, revision: Int) {
        assertEquals(source, editor.getText())
        assertEquals(source, session.document.textString())
        assertEquals(revision, session.document.version)
        assertEquals(revision, session.status.revision)
        assertFalse(session.status.canUndo)
        assertFalse(session.status.canRedo)
        assertEquals(0, documentChanges)
    }

    private fun visualLayout(): EditorVisualLayout {
        // 使用绘制端自己的布局验证隐藏行与坐标，不从截图或固定像素猜测位置。
        val method = CanvasCodeEditorView::class.java.getDeclaredMethod("visualLayout")
        method.isAccessible = true
        return method.invoke(editor.getChildAt(0)) as EditorVisualLayout
    }

    private fun visibleLines(): List<Int> = visualLayout().rows.map { it.logicalLine }.distinct()
    private fun label(id: Int): String = context.getString(id)
    private fun openEditMenu() = compose.onNodeWithContentDescription(label(R.string.workspace_editor_edit)).performClick()

    private companion object {
        const val SOURCE = "{\n  hidden 中😀\n  second\n}\nTAIL"
    }
}
