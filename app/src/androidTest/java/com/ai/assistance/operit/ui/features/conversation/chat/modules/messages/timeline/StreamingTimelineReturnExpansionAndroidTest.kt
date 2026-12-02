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

    private fun verifyIncompleteBlock(prefix: String, tail: String, expected: String) {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        runBlocking { source.emit(prefix) }
        val visible = mutableStateOf(true)
        val renderer = AtomicReference<StreamMarkdownRendererState>()
        val message = ChatMessage(sender = "ai", timestamp = 102L, contentStream = source)
        composeRule.setContent {
            MaterialTheme {
                if (visible.value) {
                    val entries = rememberChatTimelineEntries(
                        listOf(message), "incomplete-return", true, true, ToolCollapseMode.ALL,
                    )
                    SideEffect { renderer.set(entries.firstOrNull()?.slice?.state) }
                } else {
                    Text("其他页面")
                }
            }
        }
        fun awaitPrefix() {
            composeRule.waitUntil(20_000) {
                renderer.get()?.collectedContent?.toString() == prefix
            }
        }
        try {
            awaitPrefix()
            composeRule.runOnIdle {
                visible.value = false
                renderer.set(null)
            }
            composeRule.waitUntil(20_000) { source.subscriptionCount == 0 }
            composeRule.runOnIdle { visible.value = true }
            awaitPrefix()
            runBlocking {
                source.emit(tail)
                source.close()
            }
            composeRule.waitUntil(20_000) { renderer.get()?.streamParsingCompletedSuccessfully == true }
            composeRule.runOnIdle {
                val state = requireNotNull(renderer.get())
                assertEquals(prefix + tail, state.collectedContent.toString())
                val content = state.renderNodes.joinToString("") { it.content }
                assertEquals(1, content.windowed(expected.length).count { it == expected })
                assertTrue(content.contains("恢复后正文"))
            }
        } finally {
            source.close()
        }
    }

    @Test fun anOpenToolResultContinuesWithoutRepeatingItsRestoredPrefix() {
        verifyIncompleteBlock(
            "<tool_result name=\"read_file\"><content>前缀😀",
            "后缀</content></tool_result>\n恢复后正文",
            "前缀😀后缀",
        )
    }

    @Test fun anOpenCodeFenceContinuesWithoutRepeatingItsRestoredPrefix() {
        verifyIncompleteBlock(
            "```kotlin\nval prefix = \"前缀😀\"\n",
            "val suffix = \"后缀\"\n```\n恢复后正文",
            "val prefix = \"前缀😀\"\nval suffix = \"后缀\"",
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
