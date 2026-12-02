package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion.EditorCaretBlinkController
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorCaretLifecycleTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var editor: NativeCodeEditor
    private lateinit var inputConnection: InputConnection
    private lateinit var active: MutableState<Int>
    private val canvas get() = editor.getChildAt(0) as CanvasCodeEditorView

    private class FileFixture(val language: String, val name: String, val source: String) {
        val session = EditorSession(source)
    }

    @Test fun jsonJavaScriptAndPlainFilesBlinkAcrossSwitchesWithoutRebuildingBracketSnapshots() {
        val files = listOf(
            FileFixture("json", "sample.json", "{\"value\":1}"),
            FileFixture("javascript", "sample.js", "(value)"),
            FileFixture("text", "sample.txt", "[value]"),
        )
        show(files)
        var previousOwner: Any? = null
        for (index in listOf(0, 1, 2, 0)) {
            val file = files[index]
            compose.runOnIdle { active.value = index }
            compose.waitUntil(10_000) {
                compose.runOnIdle { editor.getText() == file.source && field("boundSession") === file.session }
            }
            compose.runOnIdle { editor.revealRange(0, 0) }
            awaitHighlight(file.session, file.source)
            compose.waitUntil(10_000) {
                compose.runOnIdle { file.session.status.matchingBracket == file.source.lastIndex && field("bracketSnapshot") != null }
            }
            val highlight = compose.runOnIdle { highlight() }
            val bracket = compose.runOnIdle { requireNotNull(field("bracketSnapshot")) }
            compose.runOnIdle {
                assertNotSame(previousOwner, highlight.text.owner)
                previousOwner = highlight.text.owner
            }
            awaitCaret(true, highlight, bracket)
            awaitCaret(false, highlight, bracket)
            awaitCaret(true, highlight, bracket)
            compose.runOnIdle {
                assertEquals(file.source, editor.getText())
                assertEquals(0, file.session.status.selectionEnd)
                assertFalse(file.session.status.canUndo)
            }
        }
    }

    @Test fun equivalentConfigurationReloadsKeepThePublishedPairAndJumpTarget() {
        val file = FileFixture("json", "stable.json", """{"text":"}","items":[]}""")
        show(listOf(file))
        awaitHighlight(file.session, file.source)
        compose.waitUntil(10_000) { compose.runOnIdle { file.session.status.matchingBracket == file.source.lastIndex } }
        val bracket = compose.runOnIdle { requireNotNull(field("bracketSnapshot")) }
        repeat(3) {
            val previous = compose.runOnIdle {
                highlight().also { (field("highlighter") as EditorSyntaxHighlighter).reloadConfiguration() }
            }
            // 观测从发起重载到新词法快照发布的整个过程，同一位置不应重新建框。
            compose.waitUntil(10_000) { compose.runOnIdle {
                assertSame(bracket, field("bracketSnapshot"))
                assertEquals(file.source.lastIndex, file.session.status.matchingBracket)
                highlight() !== previous
            } }
        }
        compose.runOnIdle {
            assertTrue(editor.jumpToMatchingBracket())
            assertEquals(file.source.lastIndex, file.session.status.selectionEnd)
            assertFalse(file.session.status.canUndo)
        }
    }

    @Test fun repeatedImeFinishAndIdenticalSelectionKeepTheHiddenPhaseAndSnapshotIdentities() {
        val file = FileFixture("javascript", "stable.js", "({value: 42})")
        show(listOf(file))
        val input = compose.runOnIdle { input().also { editor.revealRange(0, 0) } }
        awaitHighlight(file.session, file.source)
        compose.waitUntil(10_000) { compose.runOnIdle { field("bracketSnapshot") != null } }
        val highlight = compose.runOnIdle { highlight() }
        val bracket = compose.runOnIdle { requireNotNull(field("bracketSnapshot")) }
        awaitCaret(true, highlight, bracket)
        compose.waitUntil(5_000) { compose.runOnIdle {
            if (caret().visible) return@runOnIdle false
            val imeSelection = requireNotNull(field("lastImeSelection"))
            val version = file.session.document.version
            // 在同一主线程回合内发回输入法的冗余通知，重启闪烁会立即暴露为可见。
            repeat(30) {
                assertTrue(input.finishComposingText())
                assertTrue(input.setSelection(0, 0))
                assertFalse(caret().visible)
                assertSame(highlight, highlight())
                assertSame(bracket, field("bracketSnapshot"))
                assertSame(imeSelection, field("lastImeSelection"))
            }
            assertEquals(version, file.session.document.version)
            assertFalse(file.session.status.canUndo)
            true
        } }
        awaitCaret(true, highlight, bracket)
        awaitCaret(false, highlight, bracket)
    }

    @SdkSuppress(minSdkVersion = 28)
    @Test fun clipboardPasteAndMultilineImeCommitPublishTheLatestHighlightWithoutSwitchingFiles() {
        val file = FileFixture("javascript", "paste.js", "")
        show(listOf(file))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val originalClip = compose.runOnIdle { clipboard.primaryClip }
        val pasted = "const pasted = \"中文\";\nconst answer = 42;"
        try {
            compose.runOnIdle {
                clipboard.setPrimaryClip(ClipData.newPlainText("编辑器回归", pasted))
                assertTrue(input().performContextMenuAction(android.R.id.paste))
                assertEquals(pasted, editor.getText())
            }
            awaitHighlight(file.session, pasted)
            compose.runOnIdle {
                assertEquals(EditorTokenKind.KEYWORD, highlight().kindAt(0))
                assertEquals(EditorTokenKind.STRING, highlight().kindAt(pasted.indexOf("中文")))
                assertEquals(EditorTokenKind.NUMBER, highlight().kindAt(pasted.indexOf("42")))
                editor.undo()
                assertEquals("", editor.getText())
                assertFalse(file.session.status.canUndo)
            }
            val committed = "const committed = \"多行\";\nreturn 73;"
            compose.runOnIdle {
                assertTrue(input().commitText(committed.replace("\n", "\r\n"), 1))
                assertEquals(committed, editor.getText())
            }
            awaitHighlight(file.session, committed)
            compose.runOnIdle {
                assertEquals(EditorTokenKind.STRING, highlight().kindAt(committed.indexOf("多行")))
                assertEquals(EditorTokenKind.KEYWORD, highlight().kindAt(committed.indexOf("return")))
                assertEquals(EditorTokenKind.NUMBER, highlight().kindAt(committed.indexOf("73")))
                editor.undo()
                assertEquals("", editor.getText())
                assertFalse(file.session.status.canUndo)
            }
        } finally {
            compose.runOnIdle {
                if (originalClip != null) clipboard.setPrimaryClip(originalClip) else clipboard.clearPrimaryClip()
            }
        }
    }

    @Test fun composingUpdatesAndFinalCommitAutomaticallyHighlightTheirOwnLatestRevision() {
        val file = FileFixture("javascript", "composition.js", "")
        show(listOf(file))
        val composing = "const draft = \"拼音\";\nreturn 41;"
        compose.runOnIdle {
            assertTrue(input().setComposingText("const draft = 1;", 1))
            assertTrue(input().setComposingText(composing, 1))
            assertTrue(editor.hasComposingText())
        }
        awaitHighlight(file.session, composing)
        compose.runOnIdle {
            assertTrue(editor.hasComposingText())
            assertEquals(EditorTokenKind.STRING, highlight().kindAt(composing.indexOf("拼音")))
            assertEquals(EditorTokenKind.NUMBER, highlight().kindAt(composing.indexOf("41")))
        }
        val committed = "const finalValue = \"中文\";\nreturn 42;"
        compose.runOnIdle {
            assertTrue(input().commitText(committed, 1))
            assertFalse(editor.hasComposingText())
            assertEquals(committed, editor.getText())
        }
        awaitHighlight(file.session, committed)
        compose.runOnIdle {
            assertEquals(EditorTokenKind.KEYWORD, highlight().kindAt(0))
            assertEquals(EditorTokenKind.STRING, highlight().kindAt(committed.indexOf("中文")))
            assertEquals(EditorTokenKind.NUMBER, highlight().kindAt(committed.indexOf("42")))
            editor.undo()
            assertEquals("", editor.getText())
            assertFalse(file.session.status.canUndo)
        }
    }

    private fun show(files: List<FileFixture>) {
        active = mutableStateOf(0)
        compose.setContent { MaterialTheme {
            val file = files[active.value]
            CodeEditor(file.source, file.language, file.name, file.name, session = file.session,
                modifier = Modifier.fillMaxSize(), onDocumentChange = {},
                editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.runOnIdle { editor.revealRange(0, 0) }
        compose.waitUntil(10_000) { compose.runOnIdle { canvas.hasFocus() && canvas.hasWindowFocus() && canvas.holder.surface.isValid } }
        compose.runOnIdle {
            inputConnection = requireNotNull(canvas.onCreateInputConnection(EditorInfo()))
            editor.revealRange(0, 0)
        }
        // 等完整闪烁事件跨过窗口首次获焦的配置重载，再开始记录稳态快照身份。
        for (visible in listOf(true, false, true)) {
            compose.waitUntil(5_000) { compose.runOnIdle { caret().visible == visible } }
        }
    }

    private fun awaitHighlight(session: EditorSession, source: String) {
        compose.waitUntil(30_000) { compose.runOnIdle {
            val current = highlight()
            current.version == session.document.version && current.text.owner === session.document.snapshot().owner &&
                current.text.toString() == source && field("bracketHighlight") === current
        } }
    }

    private fun awaitCaret(visible: Boolean, expectedHighlight: HighlightSnapshot, bracket: Any) {
        compose.waitUntil(5_000) { compose.runOnIdle {
            assertSame(expectedHighlight, highlight())
            assertSame(bracket, field("bracketSnapshot"))
            caret().visible == visible
        } }
    }

    private fun input(): InputConnection = inputConnection
    private fun highlight() = field("highlightSnapshot") as HighlightSnapshot
    private fun caret() = field("caretBlink") as EditorCaretBlinkController
    private fun field(name: String): Any? = CanvasCodeEditorView::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(canvas)
}
