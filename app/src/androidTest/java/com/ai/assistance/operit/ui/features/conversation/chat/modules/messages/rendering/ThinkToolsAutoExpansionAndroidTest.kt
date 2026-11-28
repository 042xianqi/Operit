package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.preferences.ToolCollapseMode
import com.ai.assistance.operit.services.core.MessageProcessingDelegate
import com.ai.assistance.operit.ui.common.markdown.NoopMarkdownNodeGrouper
import com.ai.assistance.operit.ui.common.markdown.StreamMarkdownRendererState
import com.ai.assistance.operit.ui.common.markdown.XmlContentRenderer
import com.ai.assistance.operit.ui.common.markdown.isNativeA2uiNode
import com.ai.assistance.operit.ui.common.markdown.isOrdinaryBody
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.rememberChatTimelineEntries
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
class ThinkToolsAutoExpansionAndroidTest {
    @get:Rule val composeRule = createComposeRule()

    private val markerRenderer = object : XmlContentRenderer {
        @Composable
        override fun RenderXmlContent(
            xmlContent: String,
            modifier: Modifier,
            textColor: Color,
            xmlStream: Stream<String>?,
            renderInstanceKey: Any?,
        ) {
            Box(modifier.height(1.dp).semantics {
                contentDescription = "可见工具明细"
                if (xmlContent.startsWith("<tool ")) {
                    testTag = xmlContent.substringAfter("<param name=\"path\">").substringBefore("</param>")
                }
            })
        }
    }

    private fun toolPair(index: Int) =
        "\n<tool name=\"read_file\"><param name=\"path\">file-$index</param></tool>\n" +
            "\n<tool_result name=\"read_file\"><content>result-$index</content></tool_result>\n"

    private fun verifyBatchGaps(split: Boolean) {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val message = mutableStateOf(ChatMessage(sender = "ai", timestamp = 100L, contentStream = source))
        val renderer = AtomicReference<StreamMarkdownRendererState>()
        val content = StringBuilder()
        composeRule.setContent {
            MaterialTheme {
                Column {
                    val entries = rememberChatTimelineEntries(
                        listOf(message.value), "tool-batch-gap", true, true, ToolCollapseMode.ALL,
                    )
                    SideEffect { renderer.set(entries.firstOrNull()?.slice?.state) }
                    for (entry in entries) key(entry.key) {
                        entry.slice?.fragment?.Render(
                            modifier = Modifier,
                            textColor = Color.Black,
                            fontSize = 14.sp,
                            onLinkClick = null,
                            xmlRenderer = markerRenderer,
                            nodeGrouper = NoopMarkdownNodeGrouper,
                            enableDialogs = false,
                            fillMaxWidth = true,
                        )
                    }
                }
            }
        }
        try {
            composeRule.waitUntil(20_000) { source.subscriptionCount > 0 }
            var count = if (split) 12 else 2
            val prefix = (0 until count).joinToString("") { toolPair(it) }
            content.append(prefix)
            runBlocking { source.emit(prefix) }

            repeat(4) { batch ->
                composeRule.waitUntil(20_000) {
                    renderer.get()?.let { state ->
                        state.renderNodes.count { it.type == MarkdownProcessorType.XML_BLOCK } == count * 2 &&
                            state.xmlNodeStreams.isEmpty()
                    } == true
                }
                // 明确等到所有 XML 子流清空，再检查同一父回复中的明细仍在。
                composeRule.onAllNodesWithContentDescription("可见工具明细", useUnmergedTree = true)
                    .assertCountEquals(count * 2)
                assertTrue("等待下一批时父回复仍在收集", source.subscriptionCount > 0)
                if (batch < 3) {
                    val next = toolPair(count++)
                    content.append(next)
                    runBlocking { source.emit(next) }
                }
            }

            source.close()
            composeRule.waitUntil(20_000) { renderer.get()?.streamParsingCompletedSuccessfully == true }
            composeRule.runOnIdle {
                message.value = message.value.copy(content = content.toString(), contentStream = null)
            }
            composeRule.onAllNodesWithContentDescription("可见工具明细", useUnmergedTree = true)
                .assertCountEquals(0)
        } finally {
            source.close()
        }
    }

    @Test
    fun streamingQuoteSplitUsesParsedBodyInsteadOfTreatingQuotedCardsAsText() {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val message = ChatMessage(sender = "ai", timestamp = 150L, contentStream = source)
        val renderer = AtomicReference<StreamMarkdownRendererState>()
        val localKeys = AtomicReference<List<String>>(emptyList())
        val progress = "引用中的中途说明。"
        composeRule.setContent {
            val entries = rememberChatTimelineEntries(
                listOf(message), "streaming-quote-boundary", true, true, ToolCollapseMode.ALL,
            )
            SideEffect {
                renderer.set(entries.firstOrNull()?.slice?.state)
                localKeys.set(entries.map { it.key.substringAfterLast('/') }.filter { it.startsWith("header-") })
            }
        }
        try {
            composeRule.waitUntil(20_000) { source.subscriptionCount > 0 }
            val input = toolPair(0) + "\n> $progress\n\n" + toolPair(1) +
                "\n> ```a2ui\n> {}\n> ```\n\n" + toolPair(2)
            runBlocking { source.emit(input) }
            composeRule.waitUntil(20_000) {
                renderer.get()?.let { state ->
                    state.renderNodes.count { it.type == MarkdownProcessorType.XML_BLOCK } == 6 &&
                        state.xmlNodeStreams.isEmpty()
                } == true
            }
            composeRule.runOnIdle {
                val quotes = renderer.get().renderNodes.filter { it.type == MarkdownProcessorType.BLOCK_QUOTE }
                assertEquals(2, quotes.size)
                assertTrue(quotes[0].isOrdinaryBody(showThinkingProcess = true, showStatusTags = true, hasA2uiOwner = true))
                assertTrue(isNativeA2uiNode(quotes[1], hasA2uiOwner = true))
                assertFalse(quotes[1].isOrdinaryBody(showThinkingProcess = true, showStatusTags = true, hasA2uiOwner = true))
                assertEquals(listOf("header-tool-process-xml-tool-0", "header-tool-process-xml-tool-1"), localKeys.get())
                assertTrue("后续工具已到达，但整条回复仍在流式", source.subscriptionCount > 0)
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun cancelledReplyKeepsThreeIndependentLocalEntriesAroundProgressInLazyTimeline() {
        val firstBody = "第一段工具已结束，继续下一步。"
        val secondBody = "第二段工具已结束，开始核对。"
        val content = toolPair(0) + toolPair(1) + "\n$firstBody\n\n" +
            toolPair(2) + toolPair(3) + "\n$secondBody\n\n" + toolPair(4) + toolPair(5)
        val message = MessageProcessingDelegate.completeInterruptedMessage(
            streamingMessage = ChatMessage(sender = "ai", timestamp = 200L, contentStream = MutableSharedStreamImpl<String>()),
            finalContent = content,
            snapshot = null,
            completedAt = 201L,
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val headerTitle = context.getString(R.string.tool_timing_simple, context.getString(R.string.tool_timing_completed), 2)
        composeRule.setContent {
            MaterialTheme {
                val entries = rememberChatTimelineEntries(
                    listOf(message), "cancelled-three-tool-runs", true, true, ToolCollapseMode.ALL,
                )
                LazyColumn {
                    items(entries, key = { it.key }) { entry ->
                        entry.slice?.fragment?.Render(
                            modifier = Modifier,
                            textColor = Color.Black,
                            fontSize = 14.sp,
                            onLinkClick = null,
                            xmlRenderer = markerRenderer,
                            nodeGrouper = NoopMarkdownNodeGrouper,
                            enableDialogs = false,
                            fillMaxWidth = true,
                        )
                    }
                }
            }
        }
        val headers = composeRule.onAllNodesWithContentDescription(headerTitle)
        val first = composeRule.onNodeWithContentDescription(firstBody)
        val second = composeRule.onNodeWithContentDescription(secondBody)
        headers.assertCountEquals(3)
        first.assertIsDisplayed()
        second.assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("可见工具明细", useUnmergedTree = true).assertCountEquals(0)
        val ordered = listOf(headers[0], first, headers[1], second, headers[2])
        assertTrue(ordered.zipWithNext().all { (before, after) ->
            before.fetchSemanticsNode().boundsInRoot.top < after.fetchSemanticsNode().boundsInRoot.top
        })
        headers[1].performClick()
        headers.assertCountEquals(3)
        composeRule.onAllNodesWithContentDescription("可见工具明细", useUnmergedTree = true).assertCountEquals(4)
        for (index in 0 until 6) {
            val row = composeRule.onNodeWithTag("file-$index", useUnmergedTree = true)
            if (index in 2..3) {
                row.assertIsDisplayed()
                val top = row.fetchSemanticsNode().boundsInRoot.top
                assertTrue(first.fetchSemanticsNode().boundsInRoot.top < top)
                assertTrue(top < second.fetchSemanticsNode().boundsInRoot.top)
            } else {
                row.assertDoesNotExist()
            }
        }
    }

    @Test
    fun anOrdinaryGroupStaysExpandedBetweenCompletedXmlBlocks() {
        verifyBatchGaps(split = false)
    }

    @Test
    fun aSplitGroupStaysExpandedBetweenCompletedXmlBlocks() {
        verifyBatchGaps(split = true)
    }
}
