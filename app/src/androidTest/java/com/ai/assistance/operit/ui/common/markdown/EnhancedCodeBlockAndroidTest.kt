package com.ai.assistance.operit.ui.common.markdown

import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import kotlin.math.ceil
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnhancedCodeBlockAndroidTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emptyAndLongLanguageLabelsKeepActionsAtTheSameRightEdge() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(300.dp)) {
                    EnhancedCodeBlock(code = "plain")
                    EnhancedCodeBlock(code = "typed", language = "kotlin")
                    EnhancedCodeBlock(code = "long label", language = "very-long-language-name".repeat(12))
                }
            }
        }
        val copies = compose.onAllNodesWithContentDescription(context.getString(R.string.common_copy_code))
            .fetchSemanticsNodes()
        val wraps = compose.onAllNodesWithContentDescription(context.getString(R.string.common_disable_autowrap))
            .fetchSemanticsNodes()
        assertEquals(3, copies.size)
        assertEquals(3, wraps.size)
        for (index in 1..2) {
            assertEquals(copies[0].boundsInRoot.right, copies[index].boundsInRoot.right, .5f)
            assertEquals(wraps[0].boundsInRoot.right, wraps[index].boundsInRoot.right, .5f)
        }
    }

    @Test
    fun capturedCodeDragStaysInTheBlockAtBothEdges() {
        val chat = LazyListState(firstVisibleItemIndex = 1)
        compose.setContent {
            val context = LocalContext.current
            val density = LocalDensity.current
            val viewport = 240.dp
            // 溢出高度小于一次拖动，保证同一手势包含抵达边界及后续移动事件。
            val metrics = Paint().apply {
                typeface = getMarkdownCodeTypeface(context)
                textSize = with(density) { 12.sp.toPx() }
            }.fontMetrics
            val rows = with(density) {
                ceil((viewport + 80.dp).toPx() / ((metrics.descent - metrics.ascent) * 1.25f + 4.dp.toPx())).toInt()
            }
            val lines = List(rows) { index -> "line ${index + 1}" }
            LazyColumn(modifier = Modifier.height(360.dp).width(280.dp), state = chat) {
                item { Spacer(Modifier.height(520.dp)) }
                item {
                    CanvasMonospaceCodeBlockBody(
                        code = lines.joinToString("\n"), codeLines = lines, highlightedLines = null,
                        autoWrapEnabled = true, maxScrollableHeight = viewport,
                        modifier = Modifier.testTag("code-body"),
                    )
                }
                item { Spacer(Modifier.height(520.dp)) }
            }
        }
        val body = compose.onNodeWithTag("code-body")
        fun drag(towardsTop: Boolean) = body.performTouchInput {
            val upper = Offset(center.x, height * 0.12f)
            val lower = Offset(center.x, height * 0.88f)
            val (from, to) = if (towardsTop) upper to lower else lower to upper
            swipe(from, to, durationMillis = 650)
        }
        fun chatPosition() = compose.runOnIdle { chat.firstVisibleItemIndex to chat.firstVisibleItemScrollOffset }
        val original = chatPosition()
        // 代码块初始滚到最后一行。先连续拖到第一行，再拖回最后一行。
        drag(towardsTop = true)
        assertEquals(original, chatPosition())
        drag(towardsTop = false)
        assertEquals(original, chatPosition())
        // 在最后一行重新起手时，外层列表可以接管手势。
        drag(towardsTop = false)
        assertNotEquals(original, chatPosition())
    }

    @Test
    fun streamingMermaidOpensPreviewOnlyAfterFenceClosesAndCanReturnToCode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val closed = mutableStateOf(false)
        val renderDescription = context.getString(R.string.common_render_mermaid)
        val codeDescription = context.getString(R.string.common_show_code)
        val fullscreenDescription = context.getString(R.string.common_fullscreen_preview)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalMarkdownRenderMode provides MarkdownRenderMode.STREAMING) {
                    EnhancedCodeBlock(code = "flowchart LR\nA --> B", language = "mermaid", closed = closed.value)
                }
            }
        }
        compose.onNodeWithContentDescription(renderDescription).assertIsNotEnabled()
        compose.onNodeWithContentDescription(fullscreenDescription).assertDoesNotExist()
        compose.runOnIdle { closed.value = true }
        compose.onNodeWithContentDescription(codeDescription).assertIsEnabled()
        compose.onNodeWithContentDescription(fullscreenDescription).assertIsEnabled()
        compose.onNodeWithContentDescription(codeDescription).performClick()
        compose.onNodeWithContentDescription(renderDescription).assertIsEnabled()
        compose.onNodeWithContentDescription(fullscreenDescription).assertDoesNotExist()
    }
}
