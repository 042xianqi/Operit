package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.animation.ValueAnimator
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion.EditorEdgeBounceController
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorMotionTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var editor: NativeCodeEditor

    @Test fun reverseDragConsumesStretchBeforeScrollingAndTouchCoordinatesFollowTheContent() {
        val source = (1..200).joinToString("\n") { "line $it" }
        val session = show(source)
        assumeTrue(compose.runOnIdle { ValueAnimator.areAnimatorsEnabled() })
        compose.runOnIdle {
            val canvas = editor.getChildAt(0) as CanvasCodeEditorView
            val applyScroll = CanvasCodeEditorView::class.java.getDeclaredMethod("applyScroll", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                .apply { isAccessible = true }
            val screenToOffset = CanvasCodeEditorView::class.java.getDeclaredMethod("screenToOffset", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                .apply { isAccessible = true }
            val scrollY = CanvasCodeEditorView::class.java.getDeclaredField("scrollOffsetY").apply { isAccessible = true }
            val start = canvas.getCursorScreenPosition()
            applyScroll.invoke(canvas, 0f, -30f)
            val pulled = canvas.getCursorScreenPosition()
            assertTrue(pulled.y > start.y)
            assertEquals(0f, scrollY.getFloat(canvas), 0f)
            val hit = screenToOffset.invoke(canvas, pulled.x.toFloat(), pulled.y - canvas.getCursorLineHeight() / 2f) as Int
            assertEquals(0, hit)
            applyScroll.invoke(canvas, 0f, 10f)
            assertEquals(0f, scrollY.getFloat(canvas), 0f)
            assertTrue(canvas.getCursorScreenPosition().y <= pulled.y)
            applyScroll.invoke(canvas, 0f, 25f)
            assertEquals(5f, scrollY.getFloat(canvas), 0.01f)
            assertEquals(source, editor.getText())
            assertFalse(session.status.canUndo)
            // 程序定位回到真实光标，不能留下手势产生的弹性位移。
            editor.revealRange(0, 0)
            assertEquals(start, canvas.getCursorScreenPosition())
        }
    }

    @Test fun disablingAnimationsAndDisposingStopTheBounceWithoutChangingTheDocument() {
        val source = "alpha\nbeta"
        val session = show(source)
        compose.runOnIdle {
            val canvas = editor.getChildAt(0)
            var animationsEnabled = true
            var published = 0f
            val controller = EditorEdgeBounceController(canvas, 36f, { animationsEnabled }) { published = it }
            controller.pull(-20f)
            assertTrue(controller.displacementPx > 0f)
            assertEquals(controller.displacementPx, published, 0f)
            animationsEnabled = false
            controller.release()
            assertEquals(0f, controller.displacementPx, 0f)
            controller.pull(-20f)
            assertEquals(0f, published, 0f)
            animationsEnabled = true
            controller.pull(20f)
            assertTrue(controller.displacementPx < 0f)
            controller.dispose()
            controller.pull(-20f)
            assertEquals(0f, controller.displacementPx, 0f)
            assertEquals(0f, published, 0f)
            assertEquals(source, editor.getText())
            assertFalse(session.status.canUndo)
            assertFalse(session.status.canRedo)
        }
    }

    private fun show(source: String): EditorSession {
        val session = EditorSession(source)
        compose.setContent { MaterialTheme {
            CodeEditor(source, "text", "motion/unknown.data", "unknown.data", session = session,
                modifier = Modifier.fillMaxSize(), onDocumentChange = {}, editorRef = { if (it != null) editor = it })
        } }
        compose.waitUntil(10_000) { ::editor.isInitialized }
        compose.runOnIdle { editor.revealRange(0, 0) }
        return session
    }
}
