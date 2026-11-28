package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import com.ai.assistance.operit.ui.common.markdown.MarkdownGroupedItem
import com.ai.assistance.operit.ui.common.markdown.completedProcessEnd
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.shouldSplitChatMessage
import com.ai.assistance.operit.ui.common.markdown.lazy.markdownNodeIdentityKeys
import com.ai.assistance.operit.ui.common.markdown.lazy.splitPlainMarkdownNode

class ThinkToolsRowsTest {
    private fun node(content: String, xml: Boolean = true) = MarkdownNodeStable(
        type = if (xml) MarkdownProcessorType.XML_BLOCK else MarkdownProcessorType.PLAIN_TEXT,
        content = content,
        children = emptyList(),
    )

    private fun tools(count: Int): List<MarkdownNodeStable> = buildList {
        repeat(count) { index ->
            add(node("<tool name=\"read_file\"><param name=\"path\">sample-$index</param></tool>"))
            add(node("<tool_result name=\"read_file\" status=\"success\"><content>result-$index</content></tool_result>"))
        }
    }

    private fun grouper() = ThinkToolsXmlNodeGrouper(
        showThinkingProcess = true,
    )

    @Test
    fun oneLargeGroup_keepsEveryToolAndResultAsIndependentRows() {
        val nodes = tools(100)
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val group = groups.single() as MarkdownGroupedItem.Group
        val rows = buildThinkToolsRows(groups, nodes, mapOf(group.stableKey to true)) {
            grouper.describeGroup(it, nodes, isMessageStreaming = false)
        }
        assertEquals(201, rows.size)
        assertEquals(nodes.indices.toList(), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun streamingLocalHeaderKeepsInterleavedExplanationAndStaticUsesTotalControl() {
        val explanation = "中途说明。".repeat(1000)
        val nodes = listOf(node("前言", xml = false), node("<think>开始思考</think>")) + tools(1) +
            listOf(node(explanation, xml = false), node("<html>原生卡片</html>"), node("<thinking>再次思考</thinking>")) +
            tools(1) + listOf(node("最终标题", xml = false), node("最终正文", xml = false))
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val group = groups.filterIsInstance<MarkdownGroupedItem.Group>().single()
        assertEquals(1, group.startIndex)
        assertEquals(8, group.endIndexInclusive)
        assertEquals(8, completedProcessEnd(nodes))
        fun rows(expanded: Boolean) = buildThinkToolsRows(groups, nodes, mapOf(group.stableKey to expanded)) {
            grouper.describeGroup(it, nodes, isMessageStreaming = false)
        }
        val expanded = rows(true)
        val header = expanded[1] as ThinkToolsRow.Header
        assertEquals(2, header.info.toolCount)
        assertEquals(2, header.info.thoughtCount)
        val content = expanded.filterIsInstance<ThinkToolsRow.Content>()
        assertEquals(nodes.indices.toList(), content.map { it.index }.distinct())
        assertEquals(listOf(1, 2, 3, 6, 7, 8), content.filter { it.inGroup }.map { it.index })
        val pieces = content.filter { it.index == 4 }
        assertTrue(pieces.size > 1)
        assertEquals(explanation, pieces.joinToString("") { it.node!!.content })
        assertEquals(markdownNodeIdentityKeys(nodes)[5], content.single { it.index == 5 }.key)

        val collapsed = rows(false)
        val collapsedContent = collapsed.filterIsInstance<ThinkToolsRow.Content>()
        assertEquals(listOf(0, 4, 5, 9, 10), collapsedContent.map { it.index }.distinct())
        assertEquals(content.filterNot { it.inGroup }, collapsedContent)
        assertEquals(1, collapsed.filterIsInstance<ThinkToolsRow.Header>().size)
    }

    @Test
    fun nativeA2uiRetainsOriginalIndicesAndKeysInEveryProjection() {
        val card = node("```a2ui\n{}\n```", xml = false).copy(type = MarkdownProcessorType.CODE_BLOCK)
        val nodes = listOf(card, node("前言", xml = false)) + tools(1) +
            listOf(card, node("中途说明", xml = false)) + tools(1) +
            listOf(card, node("答案", xml = false))
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val group = groups.filterIsInstance<MarkdownGroupedItem.Group>().single()
        val end = completedProcessEnd(nodes, hasA2uiOwner = true)
        assertEquals(8, end)
        for (split in listOf(false, true)) {
            fun project(local: Boolean, folded: Boolean) = buildThinkToolsRows(
                groups, nodes, mapOf(group.stableKey to !folded), hasA2uiOwner = true,
                processEnd = if (local) -1 else end, processExpanded = !folded, splitPlainText = split,
            ) { grouper.describeGroup(it, nodes, isMessageStreaming = local) }
            val all = listOf(project(true, true), project(true, false), project(false, true), project(false, false))
            for (rows in all) {
                val cards = rows.filterIsInstance<ThinkToolsRow.Content>().filter { nodes[it.index] == card }
                assertEquals(listOf(0, 4, 8), cards.map { it.index })
                assertEquals(listOf("CODE_BLOCK-0", "CODE_BLOCK-1", "CODE_BLOCK-2"), cards.map { it.key })
                assertTrue(cards.none { it.inGroup || it.expandProcessContent })
            }
            assertEquals(listOf(0, 1, 4, 5, 8, 9), all[0].filterIsInstance<ThinkToolsRow.Content>().map { it.index })
            assertEquals(listOf(0, 4, 8, 9), all[2].filterIsInstance<ThinkToolsRow.Content>().map { it.index })
            assertTrue(all[2].none { it is ThinkToolsRow.Header })
            assertTrue(all[3].none { it is ThinkToolsRow.Header })
            assertEquals(listOf(2, 3, 6, 7), all[3].filterIsInstance<ThinkToolsRow.Content>()
                .filter { it.expandProcessContent }.map { it.index })
        }
    }

    @Test
    fun manyBatches_keepLateResultsReachableUnderOneExpandedHeader() {
        val nodes = buildList {
            repeat(50) { index ->
                add(node("<think>思考 $index</think>"))
                addAll(tools(2))
                add(node("正文分隔 $index", xml = false))
            }
        }
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val headers = groups.filterIsInstance<MarkdownGroupedItem.Group>()
        val overrides = headers.associate { it.stableKey to true }
        val rows = buildThinkToolsRows(groups, nodes, overrides) {
            grouper.describeGroup(it, nodes, isMessageStreaming = false)
        }
        val header = rows.filterIsInstance<ThinkToolsRow.Header>().single()
        assertEquals(50, header.info.thoughtCount)
        assertEquals(100, header.info.toolCount)
        val content = rows.filterIsInstance<ThinkToolsRow.Content>()
        assertEquals(nodes.indices.toList(), content.map { it.index })
        assertFalse(content.last().inGroup)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun manualCollapseAppliesToLaterProcessNodesButNotToInterleavedBody() {
        val grouper = grouper()
        val prefix = listOf(node("前言", xml = false)) + tools(1)
        val first = grouper.group(prefix, "test").filterIsInstance<MarkdownGroupedItem.Group>().single()
        val nodes = prefix + node("中途说明", xml = false) + tools(1) + node("最终正文", xml = false)
        for (streaming in listOf(true, false)) {
            val current = if (streaming) nodes else nodes.dropLast(1)
            val processEnd = completedProcessEnd(current, streaming = streaming)
            assertEquals(-1, processEnd)
            val groups = grouper.group(current, "test")
            val rows = buildThinkToolsRows(groups, current, mapOf(first.stableKey to false), processEnd = processEnd) {
                grouper.describeGroup(it, current, isMessageStreaming = streaming)
            }
            val header = rows.filterIsInstance<ThinkToolsRow.Header>().single()
            assertEquals(first.stableKey, header.info.group.stableKey)
            assertFalse(header.expanded)
            val body = rows.filterIsInstance<ThinkToolsRow.Content>()
            assertEquals(if (streaming) listOf(0, 3, nodes.lastIndex) else listOf(0, 3), body.map { it.index })
            assertTrue(body.none { it.inGroup })
        }
    }

    @Test
    fun appendToStreamingGroup_preservesExistingRowKeys() {
        val grouper = grouper()
        fun rows(nodes: List<MarkdownNodeStable>): List<ThinkToolsRow> {
            val groups = grouper.group(nodes, "test")
            return buildThinkToolsRows(groups, nodes, groups.filterIsInstance<MarkdownGroupedItem.Group>().associate {
                it.stableKey to true
            }) { grouper.describeGroup(it, nodes, isMessageStreaming = false) }
        }
        val before = rows(tools(12))
        val after = rows(tools(13))
        assertEquals(before.map { it.key }, after.take(before.size).map { it.key })
    }

    @Test
    fun messageSplitting_preservesShortMessagesAndIncludesLongPlainText() {
        assertFalse(shouldSplitChatMessage(tools(11)))
        assertTrue(shouldSplitChatMessage(tools(12)))
        assertTrue(shouldSplitChatMessage(listOf(node("正文".repeat(20_000), xml = false))))
    }

    @Test
    fun protocolMetadataRemoval_preservesGroupAndCardIdentities() {
        val markup = listOf(node("<think token=\"sample\">思考</think>")) + tools(2)
        val before = listOf(node("<meta>协议</meta>")) + markup
        assertEquals(markdownNodeIdentityKeys(markup), markdownNodeIdentityKeys(before).drop(1))
        val grouper = grouper()
        val keyBefore = grouper.group(before, "stream").filterIsInstance<MarkdownGroupedItem.Group>().single().stableKey
        val keyAfter = grouper.group(markup, "static").filterIsInstance<MarkdownGroupedItem.Group>().single().stableKey
        assertEquals(keyBefore, keyAfter)
    }

    @Test
    fun hiddenNodes_doNotReserveBubbleRowsAroundVisibleBody() {
        val nodes = listOf(
            node("\n\n", xml = false),
            node("<think>隐藏思考</think>"),
            node("<status type=\"completion\"/>"),
            node("Plan of Action\n完整正文", xml = false),
            node("<meta provider=\"openai:responses_reasoning\">协议</meta>"),
            node("\n", xml = false),
        )
        val groups = nodes.indices.map { MarkdownGroupedItem.Single(it) }
        val rows = buildThinkToolsRows(
            groups, nodes, emptyMap(), showThinkingProcess = false, showStatusTags = false,
        ) { error("正文没有工具分组") }

        val content = rows.single() as ThinkToolsRow.Content
        assertEquals(3, content.index)
        assertEquals("${markdownNodeIdentityKeys(nodes)[3]}/part-0", content.key)
        assertEquals(nodes[3], content.node)
    }

    @Test
    fun largeHiddenProtocol_doesNotSplitShortVisibleReply() {
        val nodes = listOf(
            node("Plan of Action\n正文", xml = false),
            node("<meta provider=\"openai:responses_reasoning\">${"x".repeat(40_000)}</meta>"),
        )
        val visibleNodes = nodes.filter {
            isVisibleChatMarkdownNode(it, showThinkingProcess = true, showStatusTags = true)
        }

        assertEquals(listOf(nodes.first()), visibleNodes)
        assertFalse(shouldSplitChatMessage(visibleNodes))
        val rows = buildThinkToolsRows(nodes.indices.map { MarkdownGroupedItem.Single(it) }, nodes, emptyMap()) {
            error("正文没有工具分组")
        }
        assertEquals(listOf(0), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
    }

    @Test
    fun literalMetaExamplesAndUnknownXml_remainVisible() {
        val example = "<meta provider=\"openai:responses_reasoning\">字面示例</meta>"
        val nodes = listOf(
            node(example, xml = false),
            node(example, xml = false).copy(type = MarkdownProcessorType.CODE_BLOCK),
            node("<meta provider=\"custom\">自定义内容</meta>"),
        )
        val rows = buildThinkToolsRows(nodes.indices.map { MarkdownGroupedItem.Single(it) }, nodes, emptyMap()) {
            error("正文没有工具分组")
        }

        assertEquals(listOf(0, 1, 2), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
    }

    @Test
    fun blankPlainTextChunks_doNotReserveTheFirstBubbleSlice() {
        val nodes = listOf(node(" ".repeat(4096) + "Plan of Action", xml = false))
        val rows = buildThinkToolsRows(listOf(MarkdownGroupedItem.Single(0)), nodes, emptyMap()) {
            error("正文没有工具分组")
        }

        val content = rows.single() as ThinkToolsRow.Content
        assertEquals(0, content.index)
        assertEquals("${markdownNodeIdentityKeys(nodes)[0]}/part-1", content.key)
        assertEquals("Plan of Action", content.node?.content)
    }

    @Test
    fun longPlainText_keepsAllContentWithoutSplittingEmojiSurrogates() {
        val text = "123" + "😀" + "abcdef"
        val chunks = splitPlainMarkdownNode(node(text, xml = false), maxChars = 4)
        assertEquals(text, chunks.joinToString("") { it.content })
        assertTrue(chunks.all { it.content.length <= 4 })
        assertTrue(chunks.dropLast(1).none { it.content.last().isHighSurrogate() })
    }
}
