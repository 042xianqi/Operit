package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.preferences.ToolCollapseMode
import com.ai.assistance.operit.ui.common.markdown.MarkdownGroupedItem
import com.ai.assistance.operit.ui.common.markdown.NoopMarkdownNodeGrouper
import com.ai.assistance.operit.ui.common.markdown.StreamMarkdownRendererState
import com.ai.assistance.operit.ui.common.markdown.XmlContentRenderer
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.Stream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StreamingTimelineReturnExpansionAndroidTest {
    @get:Rule val composeRule = createComposeRule()

    private data class RestoredFrame(val content: String, val expanded: List<Boolean>)

    private val markerRenderer = object : XmlContentRenderer {
        @Composable
        override fun RenderXmlContent(
            xmlContent: String,
            modifier: Modifier,
            textColor: Color,
            xmlStream: Stream<String>?,
            renderInstanceKey: Any?,
        ) {
            Box(modifier.height(1.dp).semantics { contentDescription = "工具明细" })
        }
    }

    private fun pair(index: Int) =
        "\n<tool name=\"read_file\"><param name=\"path\">file-$index</param></tool>\n" +
            "\n<tool_result name=\"read_file\"><content>结果-$index</content></tool_result>\n"

    private fun verifyReturn(split: Boolean, manualCollapse: Boolean) {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val visible = mutableStateOf(true)
        val recording = mutableStateOf(false)
        val renderer = AtomicReference<StreamMarkdownRendererState>()
        val frames = mutableListOf<RestoredFrame>()
        val groups = if (split) 8 else 1
        val chunks = buildList {
            repeat(groups) { group ->
                add(pair(group * 2))
                add(pair(group * 2 + 1))
                add("第 $group 组已经结束。\n\n")
            }
            add(pair(100))
            add(pair(101))
        }
        val message = ChatMessage(sender = "ai", timestamp = 100L, contentStream = source)
        composeRule.setContent {
            MaterialTheme {
                val holder = rememberSaveableStateHolder()
                if (visible.value) {
                    holder.SaveableStateProvider("chat") {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            val entries = rememberChatTimelineEntries(
                                listOf(message), "return-collapse", true, true, ToolCollapseMode.ALL,
                            )
                            val slice = entries.firstOrNull()?.slice
                            val nodes = slice?.state?.renderNodes?.toList().orEmpty()
                            val expansion = slice?.grouper?.let { grouper ->
                                grouper.group(nodes, "return-collapse")
                                    .filterIsInstance<MarkdownGroupedItem.Group>().map { group ->
                                        grouper.expansionOverrides[group.stableKey]
                                            ?: grouper.describeGroup(group, nodes, isMessageStreaming = true).autoExpand
                                    }
                            }.orEmpty()
                            SideEffect {
                                renderer.set(slice?.state)
                                if (recording.value && nodes.isNotEmpty()) {
                                    frames += RestoredFrame(nodes.joinToString("") { it.content }, expansion)
                                }
                            }
                            for (entry in entries) key(entry.key) {
                                entry.slice?.fragment?.Render(
                                    Modifier, Color.Black, 14.sp, null, markerRenderer,
                                    NoopMarkdownNodeGrouper, enableDialogs = false, fillMaxWidth = true,
                                )
                            }
                        }
                    }
                } else {
                    Text("其他页面")
                }
            }
        }
        fun awaitContent(text: String) {
            composeRule.waitUntil(20_000) {
                renderer.get()?.renderNodes?.any { it.content.contains(text) } == true
            }
        }
        try {
            composeRule.waitUntil(20_000) { source.subscriptionCount > 0 }
            runBlocking { chunks.forEach { source.emit(it) } }
            awaitContent("结果-101")
            composeRule.runOnIdle {
                assertEquals(split, shouldSplitChatMessage(requireNotNull(renderer.get()).renderNodes.toList()))
            }
            if (manualCollapse) {
                val collapse = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.common_collapse)
                val active = composeRule.onAllNodes(
                    (hasContentDescription("Collapse", substring = true) or
                        hasContentDescription(collapse, substring = true)) and hasClickAction(),
                    useUnmergedTree = true,
                )
                active.assertCountEquals(1)
                active[0].performScrollTo().performClick()
                composeRule.onAllNodesWithContentDescription("工具明细", useUnmergedTree = true).assertCountEquals(0)
            }
            repeat(3) {
                composeRule.runOnIdle {
                    visible.value = false
                    renderer.set(null)
                }
                composeRule.waitUntil(20_000) { source.subscriptionCount == 0 }
                composeRule.runOnIdle {
                    frames.clear()
                    recording.value = true
                    visible.value = true
                }
                awaitContent("结果-101")
                composeRule.runOnIdle {
                    assertTrue("返回后至少发布一帧完整历史", frames.isNotEmpty())
                    frames.forEach { frame ->
                        // 断言每次组合提交的中间状态，不能只检查最终又收起后的画面。
                        assertTrue("旧工具不能先于后续正文单独出现", frame.content.contains("结果-101"))
                        assertEquals(List(groups) { false } + !manualCollapse, frame.expanded)
                    }
                    recording.value = false
                    assertFalse(requireNotNull(renderer.get()).streamParsingCompletedSuccessfully)
                }
                composeRule.onAllNodesWithContentDescription("工具明细", useUnmergedTree = true)
                    .assertCountEquals(if (manualCollapse) 0 else 4)
            }
            runBlocking { source.emit(pair(102) + "返回后继续输出。\n") }
            awaitContent("返回后继续输出。")
            composeRule.runOnIdle {
                val nodes = requireNotNull(renderer.get()).renderNodes
                assertEquals(1, nodes.count { it.content.contains("结果-102") })
                assertTrue(source.subscriptionCount > 0)
            }
        } finally {
            source.close()
        }
    }

    private fun verifyIncompleteBlock(
        type: MarkdownProcessorType,
        prefix: String,
        whileAway: String,
        continuation: String,
        close: String,
        history: String? = null,
    ) {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val visible = mutableStateOf(true)
        val renderer = AtomicReference<StreamMarkdownRendererState>()
        val misplaced = AtomicReference<MarkdownProcessorType>()
        val message = ChatMessage(sender = "ai", timestamp = 102L, contentStream = source)
        val lead = "开始处理。\n" + history?.let { "$it\n" }.orEmpty()
        composeRule.setContent {
            MaterialTheme {
                if (visible.value) {
                    val entries = rememberChatTimelineEntries(
                        listOf(message), "incomplete-return", true, true, ToolCollapseMode.ALL,
                    )
                    val state = entries.firstOrNull()?.slice?.state
                    val nodes = state?.renderNodes?.toList().orEmpty()
                    SideEffect {
                        renderer.set(state)
                        // 记录每一帧的错误归属，收尾时重新生成卡片也掩盖不了中途外露。
                        nodes.firstOrNull { node ->
                            node.type != type && ("块内标记" in node.content || "</tool" in node.content)
                        }?.let { misplaced.compareAndSet(null, it.type) }
                    }
                } else {
                    Text("其他页面")
                }
            }
        }
        fun awaitBlock(block: String) {
            val expected = listOfNotNull(history, block)
            fun shown() = renderer.get()?.renderNodes?.filter { it.type == type }?.map { it.content }.orEmpty()
            composeRule.waitUntil(20_000) { misplaced.get() != null || shown() == expected }
            composeRule.runOnIdle {
                assertEquals("块内原文出现在其他类型的节点中", null, misplaced.get())
                assertEquals(expected, shown())
            }
        }
        try {
            composeRule.waitUntil(20_000) { source.subscriptionCount > 0 }
            runBlocking { source.emit(lead + prefix) }
            awaitBlock(prefix)
            composeRule.runOnIdle {
                visible.value = false
                renderer.set(null)
            }
            composeRule.waitUntil(20_000) { source.subscriptionCount == 0 }
            runBlocking { source.emit(whileAway) }
            composeRule.runOnIdle { visible.value = true }
            val restored = prefix + whileAway
            awaitBlock(restored)
            runBlocking { source.emit(continuation) }
            val growing = restored + continuation
            awaitBlock(growing)
            val answer = "\n恢复后正文"
            runBlocking { source.emit(close + answer) }
            awaitBlock(growing + close)
            composeRule.waitUntil(20_000) {
                renderer.get()?.renderNodes?.any { it.type == MarkdownProcessorType.PLAIN_TEXT && "恢复后正文" in it.content } == true
            }
            composeRule.runOnIdle { assertFalse(requireNotNull(renderer.get()).streamParsingCompletedSuccessfully) }
            source.close()
            composeRule.waitUntil(20_000) { renderer.get()?.streamParsingCompletedSuccessfully == true }
            composeRule.runOnIdle {
                assertEquals(lead + growing + close + answer, requireNotNull(renderer.get()).collectedContent.toString())
                assertEquals(null, misplaced.get())
            }
        } finally {
            source.close()
        }
    }

    @Test fun anOpenToolResultContinuesWithoutRepeatingItsRestoredPrefix() {
        verifyIncompleteBlock(
            type = MarkdownProcessorType.XML_BLOCK,
            history = "<tool_Q7a9 name=\"read_file\"><param name=\"path\">Sample.kt</param></tool_Q7a9>",
            prefix = "<tool_result_6nnP name=\"read_file\"><content>package example\n/**\n * 块内标记·源码\n */",
            whileAway = "\nprivate fun extractBody(raw: String) = raw.trim()",
            continuation = "\n// 块内标记·续写😀",
            close = "</content></tool_result_6nnP>",
        )
    }

    @Test fun aCompletedResultAndAnOpenToolCallKeepSeparateCardBodiesOnReturn() {
        verifyIncompleteBlock(
            type = MarkdownProcessorType.XML_BLOCK,
            history = "<tool_result_X1 name=\"read_file\"><content>/**\n * 块内标记·历史\n */\nval n = 1</content></tool_result_X1>",
            prefix = "<tool_sMwH name=\"create_file\"><param name=\"new\"># 块内标记·标题\n- 列表",
            whileAway = "\r\n> 块内标记·引用",
            continuation = "\n```kotlin\nval n = 1\n```",
            close = "</param></tool_sMwH>",
        )
    }

    @Test fun anOpenCodeFenceContinuesWithoutRepeatingItsRestoredPrefix() {
        verifyIncompleteBlock(
            type = MarkdownProcessorType.CODE_BLOCK,
            prefix = "```kotlin\nval prefix = \"前缀😀\"",
            whileAway = "\nval pending = 1",
            continuation = "\nval suffix = \"块内标记·后缀\"",
            close = "\n```\n",
        )
    }

    @Test fun ordinaryHistoryNeverReopensOldGroupsOnReturn() {
        verifyReturn(split = false, manualCollapse = false)
    }

    @Test fun splitHistoryNeverReopensOldGroupsOnReturn() {
        verifyReturn(split = true, manualCollapse = false)
    }

    @Test fun anOrdinaryActiveGroupKeepsItsManualCollapseAfterReturning() {
        verifyReturn(split = false, manualCollapse = true)
    }

    @Test fun aSplitActiveGroupKeepsItsManualCollapseAfterReturning() {
        verifyReturn(split = true, manualCollapse = true)
    }
}
