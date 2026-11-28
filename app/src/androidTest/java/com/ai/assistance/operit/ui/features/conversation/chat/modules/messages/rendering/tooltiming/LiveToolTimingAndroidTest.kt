package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.chat.tools.timing.ToolCallExecution
import com.ai.assistance.operit.core.chat.tools.timing.ToolExecutionTiming
import com.ai.assistance.operit.core.chat.tools.timing.ToolTimingState
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.ui.common.markdown.LocalMarkdownRenderMode
import com.ai.assistance.operit.ui.common.markdown.MarkdownRenderMode
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuProcessHeader
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveToolTimingAndroidTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun ordinaryProcessAccumulatesBatchesAndTicksWithoutNewMarkdown() {
        verifyProcessTiming(waifu = false)
    }

    @Test
    fun waifuProcessAccumulatesBatchesAndTicksWithoutNewMarkdown() {
        verifyProcessTiming(waifu = true)
    }

    private fun verifyProcessTiming(waifu: Boolean) {
        val state = ToolTimingState()
        val message = ChatMessage(sender = "ai", toolTimingState = state, toolTimingStartIndex = 1)
        val firstStart = SystemClock.elapsedRealtime() - 20_000L
        // 上一分段的同名记录不能污染本段汇总。
        state.update(ToolCallExecution(0, ToolExecutionTiming.clockId, firstStart - 10_000L, 7_000L))
        state.update(ToolCallExecution(1, ToolExecutionTiming.clockId, firstStart, 420L, firstStart + 420L))
        val renderNodes = mutableStateOf(listOf(toolTimingCall("same-file"), toolTimingResult(0)))
        val streaming = mutableStateOf(true)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val editing = context.getString(R.string.tool_timing_editing)
        val waiting = context.getString(R.string.tool_timing_waiting)
        val running = context.getString(R.string.tool_timing_running)
        val completed = context.getString(R.string.tool_timing_completed)
        fun summary(status: String, count: Int) = context.getString(R.string.tool_timing_simple, status, count)
        fun titleMatcher(title: String, substring: Boolean = false): SemanticsMatcher =
            hasClickAction() and if (waifu) hasText(title, substring = substring)
            else hasContentDescription(title, substring = substring)
        fun assertTitle(title: String) {
            composeRule.onNode(titleMatcher(title)).assertHasClickAction().assertIsDisplayed()
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme {
                val mode = if (streaming.value) MarkdownRenderMode.STREAMING else MarkdownRenderMode.STATIC
                val nodes = renderNodes.value
                val records = rememberMessageToolExecutions(message)
                CompositionLocalProvider(LocalMarkdownRenderMode provides mode) {
                    if (waifu) {
                        val timing = remember(nodes, records) {
                            ToolTimingIndex.parse(nodes, records, live = true).group(0, nodes.lastIndex)
                        }
                        WaifuProcessHeader(
                            thoughtCount = 0,
                            toolCount = timing.calls.size,
                            timing = timing,
                            expanded = true,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onToggle = {},
                        )
                    } else {
                        ProcessTimingCanvas(nodes, records, timingLive = true)
                    }
                }
            }
        }

        composeRule.mainClock.advanceTimeByFrame()
        assertTitle("420ms · ${summary(completed, 1)}")
        composeRule.runOnIdle {
            renderNodes.value = renderNodes.value + plainTimingNode("接下来核对相同文件")
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertTitle("420ms · ${summary(completed, 1)}")

        composeRule.runOnIdle {
            renderNodes.value = renderNodes.value + xmlTimingNode("<tool name=\"read_file\"><param name=\"path\">same")
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertTitle("420ms · ${summary(editing, 2)}")
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertTitle("420ms · ${summary(editing, 2)}")
        composeRule.runOnIdle {
            renderNodes.value = renderNodes.value.dropLast(1) + toolTimingCall("same-file")
            state.update(ToolCallExecution(2, ToolExecutionTiming.clockId))
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertTitle("420ms · ${summary(waiting, 2)}")
        val activeSummary = summary(running, 2)

        val secondStart = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            state.update(ToolCallExecution(2, ToolExecutionTiming.clockId, startedMs = secondStart))
        }
        fun readLiveElapsed(): Long? {
            val node = composeRule.onAllNodes(titleMatcher(activeSummary, substring = true))
                .fetchSemanticsNodes().singleOrNull() ?: return null
            val title = if (waifu) node.config[SemanticsProperties.Text].single().text
            else node.config[SemanticsProperties.ContentDescription].single()
            val elapsed = title.substringBefore(" · ")
            return when {
                elapsed.endsWith("ms") -> elapsed.removeSuffix("ms").toLongOrNull()
                elapsed.endsWith("s") -> elapsed.removeSuffix("s").toDoubleOrNull()?.let { (it * 1_000).toLong() }
                else -> null
            }
        }
        // 只推进时钟和计时状态，不追加正文；Compose 的时钟不替代生产的系统单调时钟。
        var firstLiveElapsed = 0L
        composeRule.waitUntil(10_000L) {
            composeRule.mainClock.advanceTimeBy(120L)
            firstLiveElapsed = readLiveElapsed() ?: 0L
            firstLiveElapsed > 420L
        }
        composeRule.waitUntil(10_000L) {
            composeRule.mainClock.advanceTimeBy(120L)
            (readLiveElapsed() ?: 0L) >= firstLiveElapsed + 100L
        }

        val secondEnd = secondStart + 790L
        composeRule.runOnIdle {
            state.update(ToolCallExecution(2, ToolExecutionTiming.clockId, secondStart, 790L, secondEnd))
        }
        // 终态先于按顺序发布的结果；保持正文继续流式输出，标题也应立即完成。
        val finalTitle = "1.21s · ${summary(completed, 2)}"
        composeRule.waitUntil(10_000L) {
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.onAllNodes(titleMatcher(finalTitle)).fetchSemanticsNodes().size == 1
        }
        composeRule.runOnIdle {
            renderNodes.value = renderNodes.value + toolTimingResult(1) + plainTimingNode("继续生成最终答案")
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        assertTitle(finalTitle)
        composeRule.runOnIdle { streaming.value = false }
        composeRule.mainClock.advanceTimeByFrame()
        // 让真实单调时钟也跨过结束点；只快进 Compose 时钟不能证明耗时停止。
        composeRule.waitUntil(10_000L) {
            composeRule.mainClock.advanceTimeBy(120L)
            SystemClock.elapsedRealtime() >= secondEnd + 250L
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        assertTitle(finalTitle)
        composeRule.onAllNodes(titleMatcher(running, substring = true)).assertCountEquals(0)
    }
}
